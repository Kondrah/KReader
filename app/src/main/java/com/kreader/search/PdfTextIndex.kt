package com.kreader.search

import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/** PDF outline (bookmarks embedded in the document) entry. */
data class PdfOutlineEntry(val title: String, val page: Int, val depth: Int)

/**
 * Extracts the text layer of a PDF page by page (via pdfbox-android, offline) and caches it on
 * disk so a document is only processed once. Scanned PDFs without a text layer produce empty
 * pages; an OCR engine could be plugged in here by implementing the same per-page output.
 */
class PdfTextIndex(
    private val pdf: File,
    private val cacheFile: File,
) {
    @Volatile
    private var pages: List<String>? = null

    val isReady: Boolean get() = pages != null

    /** Returns the text of every page, building (and caching) the index if needed. */
    suspend fun load(onProgress: (done: Int, total: Int) -> Unit): List<String> = withContext(Dispatchers.IO) {
        pages?.let { return@withContext it }
        if (cacheFile.exists()) {
            val cached = runCatching { cacheFile.readText().split(PAGE_SEPARATOR) }.getOrNull()
            if (cached != null) {
                pages = cached
                return@withContext cached
            }
        }
        val result = ArrayList<String>()
        PDDocument.load(pdf, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val total = doc.numberOfPages
            val stripper = PDFTextStripper().apply { sortByPosition = true }
            for (i in 1..total) {
                ensureActive()
                stripper.startPage = i
                stripper.endPage = i
                val text = runCatching { stripper.getText(doc) }.getOrDefault("")
                result += text.replace(PAGE_SEPARATOR, ' ')
                onProgress(i, total)
            }
        }
        cacheFile.parentFile?.mkdirs()
        runCatching { cacheFile.writeText(result.joinToString(PAGE_SEPARATOR.toString())) }
        pages = result
        result
    }

    /** Reads the document outline (table of contents), if the PDF has one. */
    suspend fun outline(): List<PdfOutlineEntry> = withContext(Dispatchers.IO) {
        runCatching {
            PDDocument.load(pdf, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val out = ArrayList<PdfOutlineEntry>()
                val root = doc.documentCatalog.documentOutline ?: return@use out
                fun walk(node: PDOutlineNode, depth: Int) {
                    var item: PDOutlineItem? = node.firstChild
                    while (item != null && out.size < 2000) {
                        val page = runCatching { item.findDestinationPage(doc) }.getOrNull()
                        val index = page?.let { doc.pages.indexOf(it) } ?: -1
                        val title = item.title?.trim().orEmpty()
                        if (index >= 0 && title.isNotEmpty()) out += PdfOutlineEntry(title, index, depth)
                        walk(item, depth + 1)
                        item = item.nextSibling
                    }
                }
                walk(root, 0)
                out
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private const val PAGE_SEPARATOR = '\u000C'
    }
}
