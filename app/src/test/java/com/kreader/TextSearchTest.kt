package com.kreader

import com.kreader.epub.EpubArchive
import com.kreader.search.TextSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSearchTest {

    @Test
    fun foldKeepsLengthAndRemovesAccents() {
        val s = "Ação, CORAÇÃO e Démocratie"
        val f = TextSearch.fold(s)
        assertEquals(s.length, f.length)
        assertEquals("acao, coracao e democratie", f)
    }

    @Test
    fun findsAccentAndCaseInsensitiveMatchesWithCorrectSnippet() {
        val pages = listOf("Nada aqui.", "A Democracia ateniense e a democracia moderna.", "democrácia")
        val hits = TextSearch.search(pages.asSequence().mapIndexed { i, t -> i to t }, "democracia")
        assertEquals(3, hits.size)
        assertEquals(listOf(1, 1, 2), hits.map { it.chapter })
        val first = hits[0]
        assertEquals("Democracia", first.snippet.substring(first.matchStart, first.matchEnd))
        assertEquals(2, hits[0].offset)
    }

    @Test
    fun emptyQueryReturnsNothing() {
        assertTrue(TextSearch.search(sequenceOf(0 to "abc"), "   ").isEmpty())
    }

    @Test
    fun resolvesRelativeEpubPaths() {
        assertEquals("OEBPS/Images/a b.jpg", EpubArchive.resolve("OEBPS/Text/", "../Images/a%20b.jpg"))
        assertEquals("OEBPS/ch1.xhtml", EpubArchive.resolve("OEBPS/", "ch1.xhtml#sec2"))
        assertEquals("cover.jpg", EpubArchive.resolve("OEBPS/", "/cover.jpg"))
        assertEquals("sec2", EpubArchive.fragmentOf("ch1.xhtml#sec2"))
        assertEquals("OEBPS/", EpubArchive.dirOf("OEBPS/content.opf"))
        assertEquals("", EpubArchive.dirOf("content.opf"))
    }
}
