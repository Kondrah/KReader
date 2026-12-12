package com.kreader.search

import java.text.Normalizer

/** A search hit. For PDFs [chapter] is the page index; for EPUBs it is the spine index. */
data class SearchHit(
    val chapter: Int,
    val offset: Int,
    val snippet: String,
    /** Range of the match inside [snippet], for highlighting. */
    val matchStart: Int,
    val matchEnd: Int,
)

/**
 * Accent- and case-insensitive substring search ("democracia" finds "Democracia" and
 * "acao" finds "ação"). Folding is done character by character so offsets in the folded
 * string map 1:1 to the original text.
 */
object TextSearch {

    const val MAX_HITS = 500

    fun fold(text: String): String {
        val out = CharArray(text.length)
        for (i in text.indices) out[i] = foldChar(text[i])
        return String(out)
    }

    private fun foldChar(c: Char): Char {
        if (c.code < 128) return c.lowercaseChar()
        val decomposed = Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
        return decomposed[0].lowercaseChar()
    }

    /** Finds [query] in each text of [texts] (indexed by chapter/page). */
    fun search(texts: Sequence<Pair<Int, String>>, query: String, maxHits: Int = MAX_HITS): List<SearchHit> {
        val q = fold(query.trim())
        if (q.isEmpty()) return emptyList()
        val hits = ArrayList<SearchHit>()
        for ((index, text) in texts) {
            val folded = fold(text)
            var from = 0
            while (hits.size < maxHits) {
                val at = folded.indexOf(q, from)
                if (at < 0) break
                hits += makeHit(index, text, at, q.length)
                from = at + q.length
            }
            if (hits.size >= maxHits) break
        }
        return hits
    }

    private fun makeHit(index: Int, text: String, at: Int, len: Int): SearchHit {
        val ctx = 48
        var s = (at - ctx).coerceAtLeast(0)
        var e = (at + len + ctx).coerceAtMost(text.length)
        // Extend to word boundaries for a cleaner snippet.
        while (s > 0 && !text[s - 1].isWhitespace() && at - s < ctx + 12) s--
        while (e < text.length && !text[e].isWhitespace() && e - at < ctx + len + 12) e++
        val raw = text.substring(s, e)
        val prefix = if (s > 0) "…" else ""
        val suffix = if (e < text.length) "…" else ""
        // Normalize whitespace while keeping the match position.
        val before = raw.substring(0, at - s).replace(Regex("\\s+"), " ")
        val match = raw.substring(at - s, at - s + len).replace(Regex("\\s+"), " ")
        val after = raw.substring(at - s + len).replace(Regex("\\s+"), " ")
        val snippet = prefix + before.trimStart() + match + after.trimEnd() + suffix
        val mStart = prefix.length + before.trimStart().length
        return SearchHit(index, at, snippet, mStart, mStart + match.length)
    }
}
