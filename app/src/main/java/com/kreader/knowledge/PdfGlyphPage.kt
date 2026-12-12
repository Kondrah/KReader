package com.kreader.knowledge

/**
 * The text of one PDF page with the position of every character, in PDF points with the origin at
 * the top-left corner of the page (same space as `PageGeometry.clip`).
 *
 * The page content can't change, so [boxes] results stay valid forever and can be stored.
 */
class PdfGlyphPage(
    override val scope: Int,
    override val text: String,
    private val lefts: FloatArray,
    private val rights: FloatArray,
    override val lines: List<TextLine>,
) : PageTextModel {

    override fun offsetAt(lineIndex: Int, x: Float): Int {
        val line = lines[lineIndex]
        if (x <= line.left) return line.start
        if (x >= line.right) return line.end
        for (i in line.start until line.end) {
            if (x < (lefts[i] + rights[i]) / 2f) return i
        }
        return line.end
    }

    override fun boxes(start: Int, end: Int): List<TextBox> {
        val out = ArrayList<TextBox>()
        for (line in lines) {
            val s = maxOf(start, line.start)
            val e = minOf(end, line.end)
            if (s >= e) continue
            var first = s
            var last = e - 1
            while (first < last && text[first].isWhitespace()) first++
            while (last > first && text[last].isWhitespace()) last--
            if (text[first].isWhitespace()) continue
            out += TextBox(lefts[first], line.top, rights[last], line.bottom)
        }
        return out
    }

    /** Builds a page glyph by glyph, in the order the text extractor reads them. */
    class Builder(private val scope: Int) {
        private val text = StringBuilder()
        private var lefts = FloatArray(1024)
        private var rights = FloatArray(1024)
        private val lines = ArrayList<TextLine>()
        private var lineStart = 0
        private var lineTop = Float.MAX_VALUE
        private var lineBottom = -Float.MAX_VALUE
        private var hasInk = false

        private fun add(c: Char, left: Float, right: Float) {
            val i = text.length
            if (i == lefts.size) {
                lefts = lefts.copyOf(i * 2)
                rights = rights.copyOf(i * 2)
            }
            text.append(c)
            lefts[i] = left
            rights[i] = right
        }

        /** [unicode] may hold several characters (ligatures): they share the glyph's width evenly. */
        fun glyph(unicode: String, left: Float, right: Float, top: Float, bottom: Float) {
            if (unicode.isEmpty()) return
            // A pending word gap ends where this glyph starts.
            if (text.isNotEmpty() && text[text.length - 1] == ' ' && rights[text.length - 1] == lefts[text.length - 1]) {
                rights[text.length - 1] = maxOf(rights[text.length - 1], left)
            }
            val step = (right - left) / unicode.length
            unicode.forEachIndexed { i, c -> add(c, left + step * i, left + step * (i + 1)) }
            if (!unicode.isBlank()) {
                hasInk = true
                lineTop = minOf(lineTop, top)
                lineBottom = maxOf(lineBottom, bottom)
            }
        }

        fun wordGap() {
            if (text.isEmpty() || text[text.length - 1].isWhitespace()) return
            val x = rights[text.length - 1]
            add(' ', x, x)
        }

        fun endLine() {
            if (text.length == lineStart) return
            var end = text.length
            while (end > lineStart && text[end - 1].isWhitespace()) end--
            if (hasInk && end > lineStart) {
                var left = Float.MAX_VALUE
                var right = -Float.MAX_VALUE
                for (i in lineStart until end) {
                    if (!text[i].isWhitespace()) {
                        left = minOf(left, lefts[i])
                        right = maxOf(right, rights[i])
                    }
                }
                lines += TextLine(lineStart, end, lineTop, lineBottom, left, right)
            }
            val x = rights[text.length - 1]
            add('\n', x, x)
            lineStart = text.length
            lineTop = Float.MAX_VALUE
            lineBottom = -Float.MAX_VALUE
            hasInk = false
        }

        fun build(): PdfGlyphPage {
            endLine()
            return PdfGlyphPage(scope, text.toString(), lefts.copyOf(text.length), rights.copyOf(text.length), lines)
        }
    }
}
