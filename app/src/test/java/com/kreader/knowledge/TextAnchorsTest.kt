package com.kreader.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextAnchorsTest {
    private val chapter = "A justiça é a virtude. Dizem que a justiça é útil aos fortes. Mas a justiça é outra coisa."

    @Test
    fun offsetsAreUsedWhileTheyMatch() {
        val start = chapter.indexOf("virtude")
        val quote = TextAnchors.capture(chapter, start, start + 7)
        val r = TextAnchors.resolve(chapter, start, start + 7, quote)!!
        assertTrue(r.exact)
        assertEquals(start, r.start)
    }

    @Test
    fun aPassageIsFoundAgainAfterTheTextShifts() {
        val start = chapter.indexOf("virtude")
        val quote = TextAnchors.capture(chapter, start, start + 7)
        val edited = "Livro I.\n\n$chapter"
        val r = TextAnchors.resolve(edited, start, start + 7, quote)!!
        assertFalse(r.exact)
        assertEquals("virtude", edited.substring(r.start, r.end))
    }

    @Test
    fun contextPicksTheRightOccurrence() {
        // "a justiça é" appears three times; the middle one is the saved one.
        val start = chapter.indexOf("a justiça é", chapter.indexOf("Dizem"))
        val end = start + "a justiça é".length
        val quote = TextAnchors.capture(chapter, start, end)
        // Offsets are off by much more than the distance to the other occurrences.
        val edited = "Prefácio longo que empurra tudo para a frente, bem para a frente.\n$chapter"
        val r = TextAnchors.resolve(edited, 0, end - start, quote)!!
        assertEquals("Dizem que ", edited.substring(r.start - 10, r.start))
    }

    @Test
    fun theClosestOccurrenceWinsWithoutContext() {
        val text = "fim ... fim ... fim"
        val r = TextAnchors.resolve(text, 9, 12, QuoteSelector("fim", "", ""))!!
        assertEquals(8, r.start)
    }

    @Test
    fun whitespaceDifferencesAreTolerated() {
        val quote = QuoteSelector("roupa do\nrei", "", "")
        val text = "O rato roeu a roupa do rei de Roma"
        val r = TextAnchors.resolve(text, 0, 12, quote)!!
        assertEquals("roupa do rei", text.substring(r.start, r.end))
    }

    @Test
    fun aPassageThatNoLongerExistsIsReported() {
        assertNull(TextAnchors.resolve(chapter, 3, 9, QuoteSelector("inexistente", "", "")))
        assertNull(TextAnchors.resolve(chapter, 3, 9, QuoteSelector("", "", "")))
    }

    @Test
    fun outOfRangeOffsetsDontThrow() {
        assertNotNull(TextAnchors.resolve(chapter, 9000, 9007, QuoteSelector("virtude", "", "")))
    }

    @Test
    fun boxesSurviveStorage() {
        val boxes = listOf(TextBox(10.5f, 20.25f, 110f, 34f), TextBox(0f, 34f, 42.75f, 48f))
        assertEquals(boxes, TextAnchors.decodeBoxes(TextAnchors.encodeBoxes(boxes)))
        assertEquals(emptyList<TextBox>(), TextAnchors.decodeBoxes(""))
        assertEquals(emptyList<TextBox>(), TextAnchors.decodeBoxes("lixo;1,2"))
    }

    @Test
    fun displayTextIsCleanedUp() {
        assertEquals("uma linha só", TextAnchors.displayText(" uma\nlinha ￼ só "))
    }
}
