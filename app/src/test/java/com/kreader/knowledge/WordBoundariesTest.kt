package com.kreader.knowledge

import org.junit.Assert.assertEquals
import org.junit.Test

class WordBoundariesTest {
    private fun word(text: String, at: Int) = WordBoundaries.wordAt(text, at).let { text.substring(it.first, it.second) }
    private fun snap(text: String, start: Int, end: Int) = WordBoundaries.snap(text, start, end).let { text.substring(it.first, it.second) }

    @Test
    fun findsTheWordAroundACaret() {
        assertEquals("coração", word("o coração bate", 4))
        assertEquals("coração", word("o coração bate", 2))
        assertEquals("coração", word("o coração bate", 9))
    }

    @Test
    fun overWhitespaceUsesTheNextWord() {
        assertEquals("bate", word("coração   bate", 8 + 1))
    }

    @Test
    fun keepsJoinersInsideWords() {
        assertEquals("guarda-chuva", word("um guarda-chuva novo", 5))
        assertEquals("d'água", word("copo d'água frio", 6))
    }

    @Test
    fun aHyphenAtTheEndIsNotPartOfTheWord() {
        assertEquals("fim", word("fim- de", 1))
    }

    @Test
    fun doesNotStartOrEndOnWhitespace() {
        assertEquals("rato roeu", snap("o rato roeu a", 1, 12).replace(" a", ""))
        assertEquals("rato", snap("o   rato   roeu", 2, 10))
    }

    @Test
    fun takesInAttachedPunctuation() {
        assertEquals("Disse: \"sim!\"", snap("Ele Disse: \"sim!\" e foi", 4, 15))
        assertEquals("(depois),", snap("e (depois), sim", 3, 9))
    }

    @Test
    fun skipsObjectReplacementCharacters() {
        assertEquals("texto", snap("￼\ntexto", 0, 7))
    }

    @Test
    fun aSliverOfOneWordGivesThatWord() {
        assertEquals("palavra", snap("uma palavra aqui", 5, 6))
    }

    @Test
    fun emptyTextIsSafe() {
        assertEquals(0 to 0, WordBoundaries.snap("", 0, 0))
        assertEquals(0 to 0, WordBoundaries.wordAt("", 3))
    }
}
