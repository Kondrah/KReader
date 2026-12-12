package com.kreader.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfGlyphPageTest {
    /** Two lines of 5-point wide glyphs, the second one indented. */
    private fun page(): PdfGlyphPage {
        val b = PdfGlyphPage.Builder(scope = 7)
        var x = 100f
        for (word in listOf("Ola", "mundo")) {
            word.forEach { c ->
                b.glyph(c.toString(), x, x + 5f, 10f, 20f)
                x += 5f
            }
            b.wordGap()
            x += 3f
        }
        b.endLine()
        x = 120f
        "segunda".forEach { c ->
            b.glyph(c.toString(), x, x + 5f, 30f, 40f)
            x += 5f
        }
        return b.build()
    }

    @Test
    fun textAndLinesAreRecovered() {
        val p = page()
        assertEquals(7, p.scope)
        assertEquals("Ola mundo", p.text.substring(p.lines[0].start, p.lines[0].end))
        assertEquals("segunda", p.text.substring(p.lines[1].start, p.lines[1].end))
        assertEquals(100f, p.lines[0].left)
        assertEquals(120f, p.lines[1].left)
    }

    @Test
    fun aCaretLandsOnTheClosestCharacter() {
        val p = page()
        assertEquals(0, p.offsetAt(0, 90f))
        assertEquals(1, p.offsetAt(0, 104f))
        assertEquals(p.lines[0].end, p.offsetAt(0, 999f))
    }

    @Test
    fun boxesUseRealGlyphPositionsOnEachLine() {
        val p = page()
        val boxes = p.boxes(p.lines[0].start, p.lines[1].start + 3)
        assertEquals(2, boxes.size)
        assertEquals(100f, boxes[0].left)
        assertEquals(p.lines[0].right, boxes[0].right)
        assertEquals(120f, boxes[1].left)
        assertEquals(135f, boxes[1].right)
        assertEquals(30f, boxes[1].top)
    }

    @Test
    fun theGapBetweenWordsSpansToTheNextGlyph() {
        val p = page()
        val box = p.boxes(0, 5).single() // "Ola m"
        assertEquals(100f, box.left)
        assertEquals(123f, box.right) // 3 glyphs + gap of 3 + 1 glyph
    }

    @Test
    fun edgesOfARangeDontCoverSpaces() {
        val p = page()
        val box = p.boxes(3, 9).single() // " mundo"
        assertEquals(118f, box.left)
    }

    @Test
    fun ligaturesShareTheirWidth() {
        val b = PdfGlyphPage.Builder(0)
        b.glyph("fi", 0f, 10f, 0f, 10f)
        val p = b.build()
        assertEquals("fi", p.text.substring(p.lines[0].start, p.lines[0].end))
        assertEquals(5f, p.boxes(0, 1).single().right)
    }

    @Test
    fun aScannedPageHasNoLines() {
        assertTrue(PdfGlyphPage.Builder(0).build().lines.isEmpty())
    }
}
