package com.kreader.library

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.kreader.data.db.BookDao
import com.kreader.data.db.BookEntity
import com.kreader.data.db.BookFormat
import com.kreader.data.settings.SettingsRepository
import com.kreader.epub.EpubArchive
import com.kreader.epub.EpubPackage
import com.kreader.render.Grayscale
import com.kreader.render.PdfDocumentRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ImportException(message: String) : Exception(message)

/**
 * Imports a document chosen with the system file picker (or shared via "Abrir com"):
 * copies it into private storage, extracts metadata, renders a grayscale cover and
 * registers it in the database.
 */
class BookImporter(
    private val context: Context,
    private val bookDao: BookDao,
    private val settings: SettingsRepository,
    private val storage: BookStorage,
) {

    suspend fun import(uri: Uri): BookEntity = withContext(Dispatchers.IO) {
        val (displayName, size) = queryNameAndSize(uri)
        val mime = context.contentResolver.getType(uri)
        val format = detectFormat(displayName, mime)
            ?: throw ImportException("Formato não suportado: ${displayName}. Use PDF ou EPUB.")

        if (size > 0) bookDao.findDuplicate(displayName, size)?.let { return@withContext it }

        val id = UUID.randomUUID().toString()
        val target = storage.bookFile(id, format)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output, 64 * 1024) }
            } ?: throw ImportException("Não foi possível ler o arquivo.")

            val actualSize = target.length()
            if (actualSize == 0L) throw ImportException("O arquivo está vazio.")
            if (size <= 0) bookDao.findDuplicate(displayName, actualSize)?.let {
                target.delete()
                return@withContext it
            }

            val defaults = settings.current()
            val baseTitle = displayName.substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { "Sem título" }
            val coverFile = storage.coverFile(id)

            var title = baseTitle
            var author: String? = null
            var pageCount = 0
            var hasCover = false

            when (format) {
                BookFormat.PDF -> {
                    val pdf = try {
                        PdfDocumentRenderer.open(target)
                    } catch (e: SecurityException) {
                        throw ImportException("PDF protegido por senha não é suportado.")
                    } catch (e: Exception) {
                        throw ImportException("PDF inválido ou corrompido.")
                    }
                    pdf.use {
                        pageCount = it.pageCount
                        if (pageCount == 0) throw ImportException("O PDF não tem páginas.")
                        runCatching {
                            val thumb = it.thumbnail(0, COVER_WIDTH)
                            saveCover(thumb, coverFile)
                            thumb.recycle()
                            hasCover = true
                        }
                    }
                }
                BookFormat.EPUB -> {
                    val archive = try {
                        EpubArchive(target)
                    } catch (e: Exception) {
                        throw ImportException("EPUB inválido ou corrompido.")
                    }
                    archive.use { a ->
                        val pkg = try {
                            EpubPackage.read(a)
                        } catch (e: Exception) {
                            throw ImportException(e.message ?: "EPUB inválido.")
                        }
                        if (pkg.spine.isEmpty()) throw ImportException("EPUB sem conteúdo legível.")
                        pkg.title?.let { title = it }
                        author = pkg.author
                        pkg.coverImagePath?.let { path ->
                            runCatching {
                                val bytes = a.read(path) ?: return@runCatching
                                val bmp = decodeScaled(bytes, COVER_WIDTH) ?: return@runCatching
                                val h = (bmp.height * (COVER_WIDTH.toFloat() / bmp.width)).toInt().coerceAtLeast(1)
                                val gray = Grayscale.toGrayscale(bmp, COVER_WIDTH, h)
                                bmp.recycle()
                                saveCover(gray, coverFile)
                                gray.recycle()
                                hasCover = true
                            }
                        }
                    }
                }
            }

            val book = BookEntity(
                id = id,
                title = title,
                author = author,
                format = format,
                filePath = target.absolutePath,
                fileName = displayName,
                fileSize = actualSize,
                coverPath = if (hasCover) coverFile.absolutePath else null,
                pageCount = pageCount,
                addedAt = System.currentTimeMillis(),
                fontScale = defaults.defaultFontScale,
                lineSpacing = defaults.defaultLineSpacing,
                marginLevel = defaults.defaultMarginLevel,
                serifFont = defaults.defaultSerif,
                cropMargins = defaults.defaultCropMargins,
            )
            bookDao.insert(book)
            book
        } catch (t: Throwable) {
            storage.deleteAll(id)
            throw if (t is ImportException) t else ImportException("Falha ao importar: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var name: String? = null
        var size = -1L
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { c ->
                        if (c.moveToFirst()) {
                            val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val si = c.getColumnIndex(OpenableColumns.SIZE)
                            if (ni >= 0) name = c.getString(ni)
                            if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                        }
                    }
            }
        } else if (uri.scheme == "file") {
            uri.path?.let { File(it) }?.let {
                name = it.name
                size = it.length()
            }
        }
        return (name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "documento") to size
    }

    private fun detectFormat(name: String, mime: String?): BookFormat? {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            mime == "application/pdf" || ext == "pdf" -> BookFormat.PDF
            mime == "application/epub+zip" || ext == "epub" -> BookFormat.EPUB
            else -> null
        }
    }

    private fun decodeScaled(bytes: ByteArray, targetWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun saveCover(bitmap: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    companion object {
        private const val COVER_WIDTH = 360
    }
}
