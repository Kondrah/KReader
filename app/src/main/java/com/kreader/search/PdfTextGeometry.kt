package com.kreader.search

import com.kreader.knowledge.PdfGlyphPage
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.Writer

/**
 * Character positions of PDF pages, extracted on demand with PDFBox.
 *
 * The page on screen comes from `PdfRenderer` and is just a bitmap; this is the only source of
 * where the characters really are. Both use the same space (points, top-left origin of the crop
 * box, page rotation applied), so a box from here lands exactly over the rendered glyph.
 *
 * Parsing a PDF is slow, so the document stays open while the book is, and pages are kept in a
 * small LRU cache.
 */
class PdfTextGeometry(private val pdf: File) : Closeable {
    private val mutex = Mutex()
    private var document: PDDocument? = null

    @Volatile
    private var closed = false

    private val cache = object : LinkedHashMap<Int, PdfGlyphPage>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, PdfGlyphPage>?) = size > MAX_CACHED_PAGES
    }

    /** The page if it's already extracted; never blocks (safe from the gesture loop). */
    fun peek(page: Int): PdfGlyphPage? = synchronized(cache) { cache[page] }

    /** Extracts the page in the background. A page without a text layer yields no lines. */
    suspend fun load(page: Int): PdfGlyphPage = withContext(Dispatchers.IO) {
        peek(page)?.let { return@withContext it }
        mutex.withLock {
            peek(page)?.let { return@withLock it }
            check(!closed) { "Document closed" }
            val doc = document ?: PDDocument.load(pdf, MemoryUsageSetting.setupTempFileOnly()).also { document = it }
            val result = runCatching { GlyphCollector(page).collect(doc) }.getOrElse { PdfGlyphPage.Builder(page).build() }
            synchronized(cache) { cache[page] = result }
            result
        }
    }

    override fun close() {
        closed = true
        kotlinx.coroutines.runBlocking {
            mutex.withLock {
                runCatching { document?.close() }
                document = null
            }
        }
    }

    /**
     * Keeps the content stream's order rather than sorting by position, so the columns of a
     * two-column page are read one at a time instead of line by line across the page.
     */
    private class GlyphCollector(private val page: Int) : PDFTextStripper() {
        private val builder = PdfGlyphPage.Builder(page)

        fun collect(doc: PDDocument): PdfGlyphPage {
            sortByPosition = false
            startPage = page + 1
            endPage = page + 1
            writeText(doc, NullWriter)
            return builder.build()
        }

        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            for (p in textPositions) {
                val size = if (p.fontSizeInPt > 0f) p.fontSizeInPt else p.height
                builder.glyph(
                    unicode = p.unicode ?: continue,
                    left = p.x,
                    right = p.x + p.width,
                    top = p.y - size * ASCENT,
                    bottom = p.y + size * DESCENT,
                )
            }
        }

        override fun writeWordSeparator() = builder.wordGap()

        override fun writeLineSeparator() = builder.endLine()
    }

    private object NullWriter : Writer() {
        override fun write(cbuf: CharArray, off: Int, len: Int) = Unit
        override fun flush() = Unit
        override fun close() = Unit
    }

    private companion object {
        const val MAX_CACHED_PAGES = 12
        const val ASCENT = 0.82f
        const val DESCENT = 0.24f
    }
}
