package com.kreader.epub

import android.text.Layout
import android.text.Spanned
import android.text.StaticLayout
import android.text.style.RelativeSizeSpan
import com.kreader.knowledge.PageTextModel
import com.kreader.knowledge.TextBox
import com.kreader.knowledge.TextLine
import kotlin.math.abs

/**
 * Text geometry of an EPUB page, read straight from the [StaticLayout] that draws it. Coordinates
 * are relative to the top-left of the page's text box, so they include justification, indents and
 * hyphenation exactly as they appear on screen.
 */
class EpubPageTextModel(
    private val layout: StaticLayout,
    private val page: EpubPage,
) : PageTextModel {

    override val scope: Int get() = page.chapter
    override val text: CharSequence get() = layout.text

    private val pageTop = layout.getLineTop(page.firstLine).toFloat()
    private val ascentFactor: Float
    private val descentFactor: Float

    init {
        val metrics = layout.paint.fontMetrics
        val size = layout.paint.textSize.coerceAtLeast(1f)
        ascentFactor = -metrics.ascent / size
        descentFactor = metrics.descent / size
    }

    /** Layout line behind each entry of [lines]. */
    private val layoutLines = IntArray(page.lastLine - page.firstLine + 1)

    override val lines: List<TextLine> = buildList {
        for (l in page.firstLine..page.lastLine) {
            val start = layout.getLineStart(l)
            val end = layout.getLineVisibleEnd(l)
            if (end <= start || !hasReadableText(start, end)) continue
            layoutLines[size] = l
            add(
                TextLine(
                    start = start,
                    end = end,
                    top = layout.getLineTop(l) - pageTop,
                    bottom = layout.getLineBottom(l) - pageTop,
                    left = xAt(l, start),
                    right = xAt(l, end),
                ),
            )
        }
    }

    private fun hasReadableText(start: Int, end: Int): Boolean {
        for (i in start until end) {
            val c = text[i]
            if (c != OBJECT_CHAR && !c.isWhitespace()) return true
        }
        return false
    }

    override fun offsetAt(lineIndex: Int, x: Float): Int {
        val line = lines[lineIndex]
        val l = layoutLines[lineIndex]
        // Right-to-left and mixed-direction lines aren't monotonic: leave those to the framework.
        if (layout.getParagraphDirection(l) != Layout.DIR_LEFT_TO_RIGHT || layout.isRtlCharAt(line.start)) {
            return layout.getOffsetForHorizontal(l, x).coerceIn(line.start, line.end)
        }
        var lo = line.start
        var hi = line.end
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (xAt(l, mid + 1) <= x) lo = mid + 1 else hi = mid
        }
        // lo is the character under x: the caret goes on whichever of its sides is closer.
        if (lo >= line.end) return line.end
        return if (x - xAt(l, lo) <= xAt(l, lo + 1) - x) lo else lo + 1
    }

    override fun boxes(start: Int, end: Int): List<TextBox> {
        if (start >= end) return emptyList()
        val out = ArrayList<TextBox>()
        for (i in lines.indices) {
            val line = lines[i]
            val s = maxOf(start, line.start)
            val e = minOf(end, line.end)
            if (s >= e) continue
            val l = layoutLines[i]
            val baseline = layout.getLineBaseline(l) - pageTop
            val scale = sizeScaleAt(s)
            val size = layout.paint.textSize * scale
            out += TextBox(
                left = xAt(l, s),
                top = baseline - size * ascentFactor,
                right = xAt(l, e),
                bottom = baseline + size * descentFactor,
            )
        }
        return out
    }

    /**
     * Horizontal position of [offset] on layout line [line], where it's really drawn.
     *
     * `getPrimaryHorizontal` measures a line as if it weren't justified, while `draw` stretches its
     * spaces to fill the width (or squeezes them, as the line breaker sometimes lets a line run
     * slightly over), so the two drift apart a little more at every space. That's undone here: the
     * difference is shared equally among the line's spaces. On a platform that already accounts
     * for it there is no difference, and this changes nothing.
     */
    private fun xAt(line: Int, offset: Int): Float {
        val lineEnd = layout.getLineEnd(line)
        // The framework places the offset right after a line's last character on the next line.
        val atLineBreak = offset >= lineEnd && line < layout.lineCount - 1
        if (!isJustified(line)) {
            return if (atLineBreak) layout.getLineRight(line) else layout.getPrimaryHorizontal(offset)
        }
        if (atLineBreak) return justifiedRight(line)
        val start = layout.getLineStart(line)
        val visibleEnd = layout.getLineVisibleEnd(line)
        val spaces = countSpaces(start, visibleEnd)
        val missing = justifiedRight(line) - naturalEnd(visibleEnd, lineEnd)
        val shift = if (spaces > 0 && abs(missing) > MIN_STRETCH) missing * countSpaces(start, offset.coerceAtMost(visibleEnd)) / spaces else 0f
        return layout.getPrimaryHorizontal(offset) + shift
    }

    /**
     * Same rule as `Layout.draw`: every line but the last of a paragraph is stretched. All layouts
     * come from `EpubDocument.paginate`, which always asks for justified text.
     */
    private fun isJustified(line: Int): Boolean {
        val lineEnd = layout.getLineEnd(line)
        return lineEnd < text.length && text[lineEnd - 1] != '\n' &&
            layout.getParagraphDirection(line) == Layout.DIR_LEFT_TO_RIGHT &&
            layout.getParagraphAlignment(line) == Layout.Alignment.ALIGN_NORMAL
    }

    private fun justifiedRight(line: Int): Float = layout.getParagraphRight(line).toFloat()

    /** Where the line would end without the stretch, counting the hyphen of a word cut in two. */
    private fun naturalEnd(visibleEnd: Int, lineEnd: Int): Float {
        if (visibleEnd < lineEnd) return layout.getPrimaryHorizontal(visibleEnd)
        val last = visibleEnd - 1
        val paint = layout.paint
        val scale = sizeScaleAt(last)
        val base = layout.getPrimaryHorizontal(last) + paint.measureText(text, last, visibleEnd) * scale
        return if (text[last].isLetterOrDigit()) base + paint.measureText("-") * scale else base
    }

    private fun countSpaces(start: Int, end: Int): Int {
        var n = 0
        for (i in start until end) if (text[i] == ' ' || text[i] == ' ') n++
        return n
    }

    /** Font size multiplier at [offset]: headings are larger, so their highlight must be too. */
    private fun sizeScaleAt(offset: Int): Float {
        val spanned = text as? Spanned ?: return 1f
        var scale = 1f
        for (span in spanned.getSpans(offset, offset + 1, RelativeSizeSpan::class.java)) {
            // Sub/superscripts only shift a few characters; they shouldn't shrink the whole marker.
            if (span.sizeChange > SUBSCRIPT_SIZE) scale *= span.sizeChange
        }
        return scale
    }

    private companion object {
        const val OBJECT_CHAR = '￼'
        const val SUBSCRIPT_SIZE = 0.75f
        const val MIN_STRETCH = 0.5f
    }
}
