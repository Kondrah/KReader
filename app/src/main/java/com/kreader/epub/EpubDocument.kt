package com.kreader.epub

import android.graphics.Typeface
import android.text.Layout
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import java.io.Closeable
import java.io.File
import java.util.Locale

/** A table-of-contents entry resolved to a position in the book. */
data class TocEntry(val title: String, val chapter: Int, val offset: Int, val depth: Int)

/** One screen of text: lines [firstLine]..[lastLine] of chapter [chapter]. */
data class EpubPage(
    val chapter: Int,
    val firstLine: Int,
    val lastLine: Int,
    val startOffset: Int,
    val endOffset: Int,
)

/** Typography and viewport used to paginate. All sizes in pixels. */
data class EpubLayoutSpec(
    val pageWidth: Int,
    val pageHeight: Int,
    val textSizePx: Float,
    val lineSpacing: Float,
    val serif: Boolean,
    val density: Float,
)

/** Result of paginating the whole book with a given [EpubLayoutSpec]. */
class EpubPagination(
    val spec: EpubLayoutSpec,
    val layouts: List<StaticLayout>,
    val pages: List<EpubPage>,
    val paint: TextPaint,
) {
    /** Page index containing ([chapter], [offset]); falls forward to the next non-empty chapter. */
    fun pageFor(chapter: Int, offset: Int): Int {
        if (pages.isEmpty()) return 0
        var lo = 0
        var hi = pages.size - 1
        var ans = 0
        // Last page whose start <= (chapter, offset).
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val p = pages[mid]
            val before = p.chapter < chapter || (p.chapter == chapter && p.startOffset <= offset)
            if (before) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        // If the target chapter has no pages of its own (empty chapter), move to the next one.
        if (pages[ans].chapter < chapter && ans + 1 < pages.size) return ans + 1
        return ans
    }
}

/**
 * A fully parsed EPUB: chapters as styled text, ready to be paginated for any screen size or
 * typography. The archive stays open so images can be decoded lazily.
 */
class EpubDocument private constructor(
    private val archive: EpubArchive,
    val title: String?,
    val language: String?,
    val chapters: List<Spanned>,
    /** Spine path of each chapter; identifies a chapter independently of its index. */
    val chapterPaths: List<String>,
    val toc: List<TocEntry>,
    val images: EpubImageProvider,
) : Closeable {

    /** Plain text per chapter (same offsets as [chapters]) for searching. */
    val plainText: List<String> by lazy { chapters.map { it.toString() } }

    private val locale: Locale = language?.let { Locale.forLanguageTag(it) } ?: Locale.getDefault()

    /** Breaks every chapter into pages. CPU-bound; call from a background dispatcher. */
    fun paginate(spec: EpubLayoutSpec, isCancelled: () -> Boolean = { false }): EpubPagination {
        images.maxWidth = spec.pageWidth
        images.maxHeight = spec.pageHeight
        images.lineSpacing = spec.lineSpacing
        images.density = spec.density

        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG or TextPaint.SUBPIXEL_TEXT_FLAG).apply {
            textSize = spec.textSizePx
            typeface = if (spec.serif) Typeface.SERIF else Typeface.SANS_SERIF
            textLocale = locale
            isLinearText = true
        }

        val layouts = ArrayList<StaticLayout>(chapters.size)
        val pages = ArrayList<EpubPage>()
        chapters.forEachIndexed { index, text ->
            if (isCancelled()) return@forEachIndexed
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, spec.pageWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, spec.lineSpacing)
                .setIncludePad(false)
                .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL)
                .setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                .build()
            layouts += layout
            if (text.isBlank()) return@forEachIndexed

            var line = 0
            val count = layout.lineCount
            while (line < count) {
                // Don't start a page with empty lines.
                while (line < count - 1 && layout.getLineStart(line) == layout.getLineEnd(line) - 1 &&
                    text[layout.getLineStart(line)] == '\n'
                ) {
                    line++
                }
                val top = layout.getLineTop(line)
                var last = line
                while (last + 1 < count && layout.getLineBottom(last + 1) - top <= spec.pageHeight) last++
                pages += EpubPage(index, line, last, layout.getLineStart(line), layout.getLineEnd(last))
                line = last + 1
            }
        }
        return EpubPagination(spec, layouts, pages, paint)
    }

    /** Readable text of a page (for screen readers and bookmark snippets). */
    fun pageText(pagination: EpubPagination, page: Int): String {
        val p = pagination.pages.getOrNull(page) ?: return ""
        return plainText[p.chapter].substring(p.startOffset, p.endOffset.coerceAtMost(plainText[p.chapter].length))
            .replace('￼', ' ')
            .trim()
    }

    override fun close() {
        images.clear()
        archive.close()
    }

    companion object {

        /** Parses an EPUB file. IO + CPU heavy: call from a background dispatcher. */
        fun open(file: File, indentPx: Int): EpubDocument {
            val archive = EpubArchive(file)
            try {
                val pkg = EpubPackage.read(archive)
                val images = EpubImageProvider(archive)
                val chapters = ArrayList<Spanned>(pkg.spine.size)
                val anchors = ArrayList<Map<String, Int>>(pkg.spine.size)
                for (path in pkg.spine) {
                    val html = archive.readText(path)
                    val built = if (html == null) {
                        BuiltChapter(android.text.SpannableString(""), emptyMap())
                    } else {
                        runCatching { ChapterBuilder(path, images, indentPx).build(html) }
                            .getOrElse { BuiltChapter(android.text.SpannableString(""), emptyMap()) }
                    }
                    chapters += built.text
                    anchors += built.anchors
                }
                if (chapters.all { it.isBlank() }) error("Este EPUB não contém texto legível.")

                val chapterIndex = pkg.spine.withIndex().associate { it.value to it.index }
                val toc = pkg.toc.mapNotNull { e ->
                    val ch = chapterIndex[e.path] ?: return@mapNotNull null
                    val off = e.fragment?.let { anchors[ch][it] } ?: 0
                    TocEntry(e.title, ch, off, e.depth)
                }
                return EpubDocument(archive, pkg.title, pkg.language, chapters, pkg.spine, toc, images)
            } catch (t: Throwable) {
                archive.close()
                throw t
            }
        }
    }
}
