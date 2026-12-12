package com.kreader.knowledge

import kotlin.math.abs

/** Captured text of a passage: what it says and what surrounds it. */
data class QuoteSelector(val exact: String, val prefix: String, val suffix: String)

/** Result of finding an anchor in the current text; [exact] is false if it had to be searched for. */
data class ResolvedRange(val start: Int, val end: Int, val exact: Boolean)

/**
 * Captures and re-locates passages. Offsets are the fast path; if the text at those offsets isn't
 * what was saved (say, a new app version parses chapters differently), the quote is searched for
 * and the occurrence with the best context, then the closest one, wins.
 */
object TextAnchors {
    private const val CONTEXT = 48

    fun capture(text: CharSequence, start: Int, end: Int): QuoteSelector {
        val s = start.coerceIn(0, text.length)
        val e = end.coerceIn(s, text.length)
        return QuoteSelector(
            exact = text.substring(s, e),
            prefix = text.substring((s - CONTEXT).coerceAtLeast(0), s),
            suffix = text.substring(e, (e + CONTEXT).coerceAtMost(text.length)),
        )
    }

    /** Finds the passage in [text]; null when it no longer exists there. */
    fun resolve(text: String, start: Int, end: Int, quote: QuoteSelector): ResolvedRange? {
        if (quote.exact.isEmpty()) return null
        if (start in 0..end && end <= text.length && text.regionMatches(start, quote.exact, 0, quote.exact.length) &&
            end - start == quote.exact.length
        ) {
            return ResolvedRange(start, end, exact = true)
        }
        var best: ResolvedRange? = null
        var bestScore = -1
        var bestDistance = Int.MAX_VALUE
        var at = text.indexOf(quote.exact)
        while (at >= 0) {
            val score = contextScore(text, at, at + quote.exact.length, quote)
            val distance = abs(at - start)
            if (score > bestScore || (score == bestScore && distance < bestDistance)) {
                best = ResolvedRange(at, at + quote.exact.length, exact = false)
                bestScore = score
                bestDistance = distance
            }
            at = text.indexOf(quote.exact, at + 1)
        }
        return best ?: resolveIgnoringWhitespace(text, start, quote)
    }

    /** Last resort: the same words with different spacing or line breaks. */
    private fun resolveIgnoringWhitespace(text: String, start: Int, quote: QuoteSelector): ResolvedRange? {
        val words = quote.exact.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val pattern = words.joinToString("\\s+") { Regex.escape(it) }
        val match = Regex(pattern).findAll(text).minByOrNull { abs(it.range.first - start) } ?: return null
        return ResolvedRange(match.range.first, match.range.last + 1, exact = false)
    }

    private fun contextScore(text: String, start: Int, end: Int, quote: QuoteSelector): Int {
        var score = 0
        var i = 1
        while (i <= quote.prefix.length && start - i >= 0 && text[start - i] == quote.prefix[quote.prefix.length - i]) {
            score++
            i++
        }
        i = 0
        while (i < quote.suffix.length && end + i < text.length && text[end + i] == quote.suffix[i]) {
            score++
            i++
        }
        return score
    }

    /** Text as shown in lists: single spaces, no image placeholders. */
    fun displayText(raw: String): String = raw.replace('￼', ' ').replace(Regex("\\s+"), " ").trim()

    // -- PDF boxes are stored as text: "left,top,right,bottom;left,top,right,bottom".

    fun encodeBoxes(boxes: List<TextBox>): String =
        boxes.joinToString(";") { "${it.left},${it.top},${it.right},${it.bottom}" }

    fun decodeBoxes(encoded: String): List<TextBox> {
        if (encoded.isEmpty()) return emptyList()
        return encoded.split(';').mapNotNull { part ->
            val v = part.split(',')
            if (v.size != 4) return@mapNotNull null
            val n = v.map { it.toFloatOrNull() ?: return@mapNotNull null }
            TextBox(n[0], n[1], n[2], n[3])
        }
    }
}
