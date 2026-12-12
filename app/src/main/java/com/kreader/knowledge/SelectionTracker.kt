package com.kreader.knowledge

import kotlin.math.max
import kotlin.math.min

/**
 * Converts the path of a finger into a range of text.
 *
 * The range always runs from a fixed anchor to the character under the finger, so it is continuous
 * by construction: however fast the finger moves, no word in between can be skipped. The finger's
 * path picks the characters, and the geometry that gets drawn comes from the text itself.
 *
 * The word first touched is always inside the range. While tracking, the other end follows the
 * finger character by character; [finish] then settles it on word boundaries.
 */
class SelectionTracker private constructor(
    private var model: PageTextModel,
    private val anchorStart: Int,
    private val anchorEnd: Int,
    private var head: Int,
) {
    private var lineIndex = -1

    val scope: Int get() = model.scope
    val start: Int get() = min(anchorStart, head)
    val end: Int get() = max(anchorEnd, head)

    /** Follows the finger. Returns true if the range changed. */
    fun moveTo(x: Float, y: Float): Boolean {
        val line = model.lineAt(x, y, lineIndex)
        if (line < 0) return false
        lineIndex = line
        val offset = model.offsetAt(line, x)
        if (offset == head) return false
        head = offset
        return true
    }

    /** Continues on another page of the same scope (the finger waited at the edge of the page). */
    fun continueOn(next: PageTextModel) {
        require(next.scope == model.scope) { "A selection can't leave its chapter" }
        model = next
        lineIndex = -1
    }

    /** The range to keep: on word boundaries and without surrounding whitespace. */
    fun finish(): Pair<Int, Int> = WordBoundaries.snap(model.text, start, end)

    companion object {
        /** Starts marking at the word under ([x], [y]); null when the page has no text. */
        fun startAt(model: PageTextModel, x: Float, y: Float): SelectionTracker? {
            val line = model.lineAt(x, y)
            if (line < 0) return null
            val caret = model.offsetAt(line, x)
            val (wordStart, wordEnd) = WordBoundaries.wordAt(model.text, caret)
            if (wordStart >= wordEnd) return null
            return SelectionTracker(model, wordStart, wordEnd, wordEnd).also { it.lineIndex = line }
        }

        /** Moves one edge of an existing selection, keeping the offset [fixed] at the other edge. */
        fun fromHandle(model: PageTextModel, fixed: Int, moving: Int): SelectionTracker =
            SelectionTracker(model, fixed, fixed, moving)
    }
}
