package com.kreader.knowledge

/** Word logic shared by the marker and the selection handles. Pure text; no Android types. */
object WordBoundaries {

    private const val OBJECT_CHAR = '￼'
    private const val SOFT_HYPHEN = '­'
    private const val CLOSING_PUNCTUATION = ".,;:!?…)]}»”’\"'%"
    private const val OPENING_PUNCTUATION = "([{«“‘\"'¿¡"
    private const val WORD_JOINERS = "'’-‐"

    /** A word that was traversed for at least this fraction stays in the highlight. */
    private const val KEEP_FRACTION = 0.4f

    fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == SOFT_HYPHEN

    private fun isBlank(c: Char): Boolean = c.isWhitespace() || c == OBJECT_CHAR

    private fun partOfWord(text: CharSequence, i: Int): Boolean {
        val c = text[i]
        if (isWordChar(c)) return true
        // "d'água", "guarda-chuva": a joiner belongs to the word only between two word characters.
        return c in WORD_JOINERS && i > 0 && i < text.length - 1 && isWordChar(text[i - 1]) && isWordChar(text[i + 1])
    }

    /**
     * The word around caret [offset] as start until end. Over whitespace or punctuation, the closest
     * word on the same side of the text is used; returns an empty range if there's no text at all.
     */
    fun wordAt(text: CharSequence, offset: Int): Pair<Int, Int> {
        if (text.isEmpty()) return 0 to 0
        var i = offset.coerceIn(0, text.length - 1)
        if (!partOfWord(text, i) && i > 0 && partOfWord(text, i - 1)) i--
        if (!partOfWord(text, i)) {
            if (!isBlank(text[i])) return i to i + 1 // lone punctuation
            var forward = i
            while (forward < text.length && isBlank(text[forward])) forward++
            if (forward < text.length) {
                i = forward
            } else {
                var back = i
                while (back >= 0 && isBlank(text[back])) back--
                if (back < 0) return offset.coerceIn(0, text.length) to offset.coerceIn(0, text.length)
                i = back
            }
            if (!partOfWord(text, i)) return i to i + 1
        }
        var start = i
        var end = i + 1
        while (start > 0 && partOfWord(text, start - 1)) start--
        while (end < text.length && partOfWord(text, end)) end++
        return start to end
    }

    /**
     * Turns a raw range into what will be saved: edges on word boundaries, never starting or ending
     * on whitespace, with the punctuation attached to the first/last word.
     *
     * A word cut by an edge of the range is kept when at least [KEEP_FRACTION] of it was traversed,
     * so a finger that just touches the next word doesn't highlight it, and one that stops close
     * to the end of a word doesn't leave its last letters behind. The result is never empty when
     * the range contains any text.
     */
    fun snap(text: CharSequence, start: Int, end: Int): Pair<Int, Int> {
        if (text.isEmpty()) return 0 to 0
        var s = start.coerceIn(0, text.length)
        var e = end.coerceIn(s, text.length)
        while (s < e && isBlank(text[s])) s++
        while (e > s && isBlank(text[e - 1])) e--
        if (s == e) return wordAt(text, start).let { (a, b) -> trimBlank(text, a, b) }

        val fallback = s to e
        val (firstStart, firstEnd) = wordAt(text, s)
        if (s > firstStart && s < firstEnd) {
            val traversed = (firstEnd - s).toFloat() / (firstEnd - firstStart)
            s = if (traversed >= KEEP_FRACTION) firstStart else nextWordStart(text, firstEnd, e)
        }
        val (lastStart, lastEnd) = wordAt(text, (e - 1).coerceAtLeast(0))
        if (e > lastStart && e < lastEnd) {
            val traversed = (e - lastStart).toFloat() / (lastEnd - lastStart)
            e = if (traversed >= KEEP_FRACTION) lastEnd else previousWordEnd(text, lastStart, s)
        }
        if (s >= e) {
            // Everything was a sliver of a single word: that word is what was meant.
            return trimBlank(text, firstStart, firstEnd).takeIf { it.first < it.second } ?: fallback
        }
        while (e < text.length && text[e] in CLOSING_PUNCTUATION) e++
        while (s > 0 && text[s - 1] in OPENING_PUNCTUATION) s--
        return s to e
    }

    private fun nextWordStart(text: CharSequence, from: Int, limit: Int): Int {
        var i = from
        while (i < limit && !partOfWord(text, i)) i++
        return i
    }

    private fun previousWordEnd(text: CharSequence, from: Int, limit: Int): Int {
        var i = from
        while (i > limit && !partOfWord(text, i - 1)) i--
        return i
    }

    private fun trimBlank(text: CharSequence, start: Int, end: Int): Pair<Int, Int> {
        var s = start
        var e = end
        while (s < e && isBlank(text[s])) s++
        while (e > s && isBlank(text[e - 1])) e--
        return s to e
    }
}
