package com.kreader.knowledge

import kotlin.math.abs
import kotlin.math.max

/** A rectangle in the coordinates of a page's content (pixels for EPUB, PDF points for PDF). */
data class TextBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun contains(x: Float, y: Float, slop: Float = 0f): Boolean =
        x >= left - slop && x <= right + slop && y >= top - slop && y <= bottom + slop
}

/**
 * One visual line of text on a page: characters [start] until [end] (trailing whitespace excluded).
 * [top]/[bottom] delimit the slot used for hit testing; [left]/[right] the real extent of the ink.
 */
data class TextLine(
    val start: Int,
    val end: Int,
    val top: Float,
    val bottom: Float,
    val left: Float,
    val right: Float,
)

/**
 * The text geometry of one page, whatever the format underneath. The marker works only through
 * this interface; EPUB implements it over `StaticLayout` and PDF over the glyphs from PDFBox.
 *
 * Offsets index [text], which spans the whole *scope*: a chapter in an EPUB and a page in a PDF.
 * That's why a selection can continue across pages of the same EPUB chapter.
 */
interface PageTextModel {
    /** Chapter (EPUB) or page (PDF) this page belongs to. */
    val scope: Int
    val text: CharSequence

    /** Selectable lines of this page, in reading order. Never contains image-only or blank lines. */
    val lines: List<TextLine>

    /** Caret offset within [lineIndex] closest to horizontal position [x]. */
    fun offsetAt(lineIndex: Int, x: Float): Int

    /**
     * Boxes covering the part of [start]..[end] that lies on this page, one per line, following
     * the real extent of the characters. Whitespace at the end of a line is not covered.
     */
    fun boxes(start: Int, end: Int): List<TextBox>
}

/**
 * Index of the line under ([x], [y]), or the closest one. Vertical distance decides; horizontal
 * distance only separates lines at about the same height, which happens in multi-column PDFs.
 *
 * While [current] is still within reach it is kept, so a finger resting on the boundary between
 * two lines doesn't make the selection flicker between them.
 */
fun PageTextModel.lineAt(x: Float, y: Float, current: Int = -1): Int {
    val all = lines
    if (all.isEmpty()) return -1
    all.getOrNull(current)?.let { line ->
        val tolerance = (line.bottom - line.top) * LINE_STICKINESS
        val fitsVertically = y >= line.top - tolerance && y <= line.bottom + tolerance
        val reach = (line.bottom - line.top) * COLUMN_REACH
        // Being right of a short line is fine (it's the end of a paragraph), unless another
        // line sits at that height, which means the finger went over to another column.
        if (fitsVertically && (x in line.left - reach..line.right + reach || !hasLineAtHeight(x, y, line))) return current
    }
    var best = -1
    var bestDy = Float.MAX_VALUE
    var bestDx = Float.MAX_VALUE
    for (i in all.indices) {
        val line = all[i]
        val dy = distanceOutside(y, line.top, line.bottom)
        val dx = distanceOutside(x, line.left, line.right)
        val clearlyCloser = dy < bestDy - SAME_HEIGHT_EPSILON
        val sameHeight = abs(dy - bestDy) <= SAME_HEIGHT_EPSILON
        if (clearlyCloser || (sameHeight && dx < bestDx)) {
            best = i
            bestDy = dy
            bestDx = dx
        }
    }
    return best
}

private fun PageTextModel.hasLineAtHeight(x: Float, y: Float, except: TextLine): Boolean =
    lines.any { it !== except && y >= it.top && y <= it.bottom && x >= it.left && x <= it.right }

/** Whether ([x], [y]) is close enough to real text to start marking there. */
fun PageTextModel.isNearText(x: Float, y: Float, slop: Float): Boolean =
    lines.any { y >= it.top - slop && y <= it.bottom + slop && x >= it.left - slop && x <= it.right + slop }

private fun distanceOutside(v: Float, from: Float, to: Float): Float = max(0f, max(from - v, v - to))

private const val LINE_STICKINESS = 0.3f
private const val COLUMN_REACH = 2f
private const val SAME_HEIGHT_EPSILON = 0.5f
