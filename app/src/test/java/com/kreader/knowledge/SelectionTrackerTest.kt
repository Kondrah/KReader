package com.kreader.knowledge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A monospaced page: every character is 10 wide and every line 20 tall, so positions in these
 * tests can be read directly as "column * 10, row * 20".
 */
private class GridPage(rows: List<String>, override val scope: Int = 0) : PageTextModel {
    override val text: String = rows.joinToString("\n")
    override val lines: List<TextLine> = buildList {
        var at = 0
        rows.forEachIndexed { row, s ->
            add(TextLine(at, at + s.trimEnd().length, row * 20f, (row + 1) * 20f, 0f, s.trimEnd().length * 10f))
            at += s.length + 1
        }
    }

    override fun offsetAt(lineIndex: Int, x: Float): Int {
        val l = lines[lineIndex]
        return (l.start + Math.round(x / 10f)).coerceIn(l.start, l.end)
    }

    override fun boxes(start: Int, end: Int): List<TextBox> = lines.mapNotNull { l ->
        val s = maxOf(start, l.start)
        val e = minOf(end, l.end)
        if (s >= e) null else TextBox((s - l.start) * 10f, l.top, (e - l.start) * 10f, l.bottom)
    }
}

private fun x(column: Int) = column * 10f + 1f
private fun y(row: Int) = row * 20f + 10f

class SelectionTrackerTest {
    private val page = GridPage(
        listOf(
            "O rato roeu a roupa do rei",
            "de Roma e fugiu pelo",
            "telhado.",
            "Depois voltou.",
        ),
    )

    private fun selected(t: SelectionTracker): String {
        val (s, e) = t.finish()
        return page.text.substring(s, e)
    }

    @Test
    fun oneWord() {
        val t = SelectionTracker.startAt(page, x(4), y(0))!!
        assertEquals("rato", selected(t))
    }

    @Test
    fun shortPhraseOnOneLine() {
        val t = SelectionTracker.startAt(page, x(3), y(0))!!
        t.moveTo(x(12), y(0))
        assertEquals("rato roeu", selected(t))
    }

    @Test
    fun followsAcrossLinesFromMiddleToMiddle() {
        val t = SelectionTracker.startAt(page, x(15), y(0))!!
        t.moveTo(x(25), y(0))
        t.moveTo(x(1), y(1))
        t.moveTo(x(6), y(1))
        assertEquals("roupa do rei\nde Roma", selected(t))
    }

    @Test
    fun boxesFollowEachLineAndSkipLineEnds() {
        val t = SelectionTracker.startAt(page, x(15), y(0))!!
        t.moveTo(x(6), y(1))
        val boxes = page.boxes(t.start, t.end)
        assertEquals(2, boxes.size)
        // Up to the real end of the first line, then from the very start of the second.
        assertEquals(260f, boxes[0].right)
        assertEquals(0f, boxes[1].left)
        assertEquals(20f, boxes[1].top)
    }

    @Test
    fun linesOfDifferentLengthsDontExtendPastTheirText() {
        val t = SelectionTracker.startAt(page, x(3), y(1))!!
        t.moveTo(x(5), y(3))
        val boxes = page.boxes(t.start, t.end)
        assertEquals(3, boxes.size)
        assertEquals(200f, boxes[0].right) // "de Roma e fugiu pelo"
        assertEquals(80f, boxes[1].right) // "telhado."
    }

    @Test
    fun aFastJumpLosesNoWords() {
        // A single event from the first line to the last: everything between must be included.
        val t = SelectionTracker.startAt(page, x(2), y(0))!!
        t.moveTo(x(5), y(3))
        val text = selected(t)
        assertTrue(text, text.startsWith("rato roeu a roupa do rei"))
        assertTrue(text, text.contains("telhado."))
        assertTrue(text, text.endsWith("Depois"))
    }

    @Test
    fun diagonalMovementStaysContinuous() {
        val t = SelectionTracker.startAt(page, x(2), y(0))!!
        for (i in 1..30) t.moveTo(x(2) + i * 5f, y(0) + i * 1.5f)
        val (s, e) = t.finish()
        assertEquals(page.text.indexOf("rato"), s)
        assertTrue(e > page.text.indexOf("rei"))
    }

    @Test
    fun draggingBackwardsSelectsBackwards() {
        val t = SelectionTracker.startAt(page, x(15), y(1))!!
        t.moveTo(x(5), y(1))
        assertEquals("Roma e fugiu", selected(t))
    }

    @Test
    fun theFirstWordStaysWhenTheFingerCrossesBackOverIt() {
        val t = SelectionTracker.startAt(page, x(9), y(0))!!
        t.moveTo(x(20), y(0))
        t.moveTo(x(9), y(0))
        assertEquals("roeu", selected(t))
    }

    @Test
    fun aFingerRestingBetweenLinesDoesNotFlicker() {
        val t = SelectionTracker.startAt(page, x(2), y(0))!!
        t.moveTo(x(6), 19f)
        val end = t.end
        // Just past the boundary: still within reach of the first line.
        assertFalse(t.moveTo(x(6), 22f))
        assertEquals(end, t.end)
        assertFalse(t.moveTo(x(6), 19f))
        // Clearly on the next line: moves.
        assertTrue(t.moveTo(x(6), y(1)))
    }

    @Test
    fun aWordBarelyTouchedStaysOut() {
        val t = SelectionTracker.startAt(page, x(2), y(0))!!
        t.moveTo(x(15), y(0)) // first letter of "roupa"
        assertEquals("rato roeu a", selected(t))
    }

    @Test
    fun aWordAlmostFinishedIsCompleted() {
        val t = SelectionTracker.startAt(page, x(2), y(0))!!
        t.moveTo(x(17), y(0)) // "rou|pa"
        assertEquals("rato roeu a roupa", selected(t))
    }

    @Test
    fun continuesOnAnotherPageOfTheSameScope() {
        val first = GridPage(listOf("Um dois tres"))
        val t = SelectionTracker.startAt(first, x(3), y(0))!!
        t.moveTo(x(12), y(0))
        val second = GridPage(listOf("Um dois tres"))
        t.continueOn(second)
        t.moveTo(x(7), y(0))
        assertEquals(3, t.start)
        assertEquals(7, t.end)
    }

    @Test
    fun pageWithoutTextGivesNoSelection() {
        assertNull(SelectionTracker.startAt(GridPage(emptyList()), 10f, 10f))
    }

    @Test
    fun handleMovesOneEdgeAndKeepsTheOther() {
        val start = page.text.indexOf("roeu")
        val end = start + 4
        val t = SelectionTracker.fromHandle(page, start, end)
        t.moveTo(x(21), y(0))
        assertEquals(start, t.start)
        assertEquals("roeu a roupa do", selected(t))
    }

    @Test
    fun columnsAreToldApartByHorizontalPosition() {
        val columns = object : PageTextModel {
            override val scope = 0
            override val text = "esquerda\ndireita"
            override val lines = listOf(
                TextLine(0, 8, 0f, 20f, 0f, 80f),
                TextLine(9, 16, 0f, 20f, 200f, 270f),
            )
            override fun offsetAt(lineIndex: Int, x: Float) = lines[lineIndex].start
            override fun boxes(start: Int, end: Int) = emptyList<TextBox>()
        }
        assertEquals(0, columns.lineAt(30f, 10f))
        assertEquals(1, columns.lineAt(230f, 10f))
        assertNotNull(columns.lines)
    }

    @Test
    fun marginsAreNotNearText() {
        assertTrue(page.isNearText(x(3), y(0), 8f))
        assertFalse(page.isNearText(600f, y(0), 8f))
        assertFalse(page.isNearText(x(3), 500f, 8f))
        // Past the end of a short line: free for swipes.
        assertFalse(page.isNearText(x(20), y(2), 8f))
    }
}
