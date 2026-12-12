package com.kreader.library

import android.net.Uri
import com.kreader.data.db.BookDao
import com.kreader.data.db.BookEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Single entry point for library data: books and reading positions. */
class LibraryRepository(
    private val bookDao: BookDao,
    private val importer: BookImporter,
    private val storage: BookStorage,
) {
    val books: Flow<List<BookEntity>> = bookDao.observeAll()

    fun observeBook(id: String): Flow<BookEntity?> = bookDao.observe(id)

    suspend fun getBook(id: String): BookEntity? = bookDao.get(id)

    suspend fun import(uri: Uri): BookEntity = importer.import(uri)

    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        bookDao.delete(id) // favorites, highlights and notes are removed by the foreign-key cascade
        storage.deleteAll(id)
    }

    suspend fun markOpened(id: String) = bookDao.markOpened(id, System.currentTimeMillis())

    suspend fun savePosition(id: String, page: Int, pageCount: Int, chapter: Int = 0, offset: Int = 0) {
        val progress = if (pageCount <= 1) {
            if (pageCount == 1) 1f else 0f
        } else {
            (page + 1).toFloat() / pageCount
        }
        bookDao.updatePosition(id, page, pageCount, progress.coerceIn(0f, 1f), chapter, offset, System.currentTimeMillis())
    }

    suspend fun saveReadingSettings(book: BookEntity) = bookDao.updateReadingSettings(
        book.id, book.fontScale, book.lineSpacing, book.marginLevel, book.serifFont, book.cropMargins,
    )

    fun textIndexFile(id: String) = storage.textIndexFile(id)
}
