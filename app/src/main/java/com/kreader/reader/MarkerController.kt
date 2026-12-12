package com.kreader.reader

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import com.kreader.knowledge.PageTextModel
import com.kreader.knowledge.SelectionTracker
import com.kreader.knowledge.TextBox
import com.kreader.knowledge.isNearText
import com.kreader.ui.theme.HighlightColor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Maps a page's content coordinates to the screen: `screen = content * scale + (dx, dy)`. */
data class PageTransform(val scale: Float, val dx: Float, val dy: Float) {
    fun toContent(p: Offset): Offset = Offset((p.x - dx) / scale, (p.y - dy) / scale)
    fun toScreen(b: TextBox): Rect = Rect(b.left * scale + dx, b.top * scale + dy, b.right * scale + dx, b.bottom * scale + dy)
}

enum class SelectionMode {
    /** A marker stroke in progress: painted with the marker color, saved on release. */
    MARKING,

    /** A plain selection with handles and a toolbar: nothing is saved until an action is chosen. */
    SELECTED,
}

/** The passage being worked on, before it becomes a highlight. */
data class LiveSelection(val scope: Int, val start: Int, val end: Int, val mode: SelectionMode)

/**
 * Everything between the finger and the text: decides what each touch means, and holds the state
 * of the selection in progress. What each touch means:
 *
 *  - tap: as before (turn page / menu), or open the highlight or note under the finger;
 *  - quick swipe: as before (turn page). It moves before the hold time, so it's never mistaken;
 *  - press and hold on text, then drag: marker stroke, saved on release;
 *  - press and hold on text, then release: selects the word, with handles and a toolbar;
 *  - mouse, stylus or marker mode: dragging over text is a marker stroke right away. Tapping
 *    still works, and swiping from outside the text still turns pages.
 *
 * Pointer events are taken in the Initial pass and consumed once a stroke starts, so the page
 * turner beneath never sees them.
 */
@Stable
class MarkerController(
    private val vm: ReaderViewModel,
    private val turnState: PageTurnState,
    private val scope: CoroutineScope,
) {
    var selection by mutableStateOf<LiveSelection?>(null)
        private set

    /** The saved highlight whose options are showing. */
    var activeMarkId by mutableStateOf<Long?>(null)
        private set

    /** Where the finger is during a stroke, for the magnifier. */
    var fingerPosition by mutableStateOf(Offset.Unspecified)
        private set

    var color by mutableStateOf(HighlightColor.Default)
    var markerMode = false
    var enabled = true
    var haptic: () -> Unit = {}
    var onHint: (String) -> Unit = {}
    var onOpenNote: (Long) -> Unit = {}
    var onColorUsed: (HighlightColor) -> Unit = {}

    /** Set by the page on screen. */
    var currentTransform: () -> PageTransform = { PageTransform(1f, 0f, 0f) }
    var currentAnnotations: PageAnnotations = PageAnnotations.Empty

    /** Width of the page area in pixels. */
    var pageWidth = 0f
        private set

    /** True while the finger is driving a selection; the PDF view stops panning meanwhile. */
    var tracking by mutableStateOf(false)
        private set

    // A jump to a place in the book briefly outlines the passage.
    var flashBoxes by mutableStateOf<List<TextBox>>(emptyList())
        private set
    var flashPage by mutableIntStateOf(-1)
        private set
    private val flashAlpha = Animatable(0f)
    val flashOpacity: Float get() = flashAlpha.value

    private var pendingSavedId: Long? = null
    private var flashJob: Job? = null

    /** Latest known position of the pointer in the current gesture. */
    private var pointer = Offset.Zero

    val hasTransientUi: Boolean get() = selection != null || activeMarkId != null

    fun dismiss() {
        selection = null
        activeMarkId = null
        pendingSavedId = null
    }

    fun onPageChanged() {
        if (!tracking) dismiss()
    }

    /** The live selection stays on screen until its highlight is really there, so nothing blinks. */
    fun onMarksChanged(marks: List<LocatedMark>) {
        val id = pendingSavedId ?: return
        if (marks.any { it.entity.id == id }) {
            pendingSavedId = null
            selection = null
            activeMarkId = id
        }
    }

    fun flash(page: Int, boxes: List<TextBox>) {
        if (boxes.isEmpty()) return
        flashJob?.cancel()
        flashPage = page
        flashBoxes = boxes
        flashJob = scope.launch {
            flashAlpha.snapTo(1f)
            delay(FLASH_HOLD_MS)
            flashAlpha.animateTo(0f, tween(FLASH_FADE_MS))
            flashBoxes = emptyList()
        }
    }

    // ---------------------------------------------------------------- What the toolbar acts on

    /** Saves the current selection as a highlight of [newColor]. */
    fun commitSelection(newColor: HighlightColor, onSaved: (Long) -> Unit = {}) {
        val s = selection ?: return
        color = newColor
        onColorUsed(newColor)
        selection = s.copy(mode = SelectionMode.MARKING)
        vm.saveHighlight(s.scope, s.start, s.end, newColor.key) {
            pendingSavedId = it
            onSaved(it)
        }
    }

    /** Saves the current selection as a point of interest. */
    fun commitPoint() {
        val s = selection ?: return
        vm.savePoint(s.scope, s.start, s.end) { pendingSavedId = it }
    }

    /** Boxes on the current page of whatever the toolbar is showing, in screen coordinates. */
    fun targetRects(): List<Rect> {
        val transform = currentTransform()
        val boxes = selection?.let { s ->
            vm.pageModel(turnState.page)?.takeIf { it.scope == s.scope }?.boxes(s.start, s.end)
        } ?: activeMarkId?.let { id -> currentAnnotations.marks.firstOrNull { it.id == id }?.boxes }
        return boxes.orEmpty().map(transform::toScreen)
    }

    /** Text of the current selection. */
    fun selectedText(): String? {
        val s = selection ?: return null
        val text = vm.pageModel(turnState.page)?.takeIf { it.scope == s.scope }?.text ?: return null
        return text.substring(s.start.coerceAtMost(text.length), s.end.coerceAtMost(text.length))
    }

    // ---------------------------------------------------------------- Taps

    /** Opens what's under a tap. Returns false if the tap should do its usual thing. */
    fun handleTap(position: Offset, density: Float): Boolean {
        val annotations = currentAnnotations
        val transform = currentTransform()
        val iconReach = NOTE_ICON_REACH_DP * density
        annotations.noteIcons.forEach { icon ->
            if ((position - noteIconCenter(icon, transform, density, pageWidth)).getDistance() <= iconReach) {
                onOpenNote(icon.noteId)
                return true
            }
        }
        val c = transform.toContent(position)
        val slop = MARK_TAP_SLOP_DP * density / transform.scale
        val mark = annotations.marks.lastOrNull { m -> m.boxes.any { it.contains(c.x, c.y, slop) } } ?: return false
        activeMarkId = mark.id
        return true
    }

    // ---------------------------------------------------------------- Gesture

    fun gestureModifier(): Modifier = Modifier.pointerInput(this) {
        val nearTextSlop = NEAR_TEXT_SLOP_DP * density
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            pointer = down.position
            pageWidth = size.width.toFloat()
            if (!enabled || turnState.isAnimating) return@awaitEachGesture

            // A selection is showing: grabbing a handle adjusts it, and anything else dismisses it.
            val current = selection
            if (current != null) {
                val grabbed = handleNear(down.position, density)
                val model = vm.pageModel(turnState.page)
                if (grabbed != null && model != null) {
                    down.consume()
                    val tracker = when (grabbed) {
                        Handle.START -> SelectionTracker.fromHandle(model, current.end, current.start)
                        Handle.END -> SelectionTracker.fromHandle(model, current.start, current.end)
                    }
                    trackUntilRelease(tracker, down, SelectionMode.SELECTED)
                } else {
                    dismissOnTap(down, touchSlop)
                }
                return@awaitEachGesture
            }
            if (activeMarkId != null) {
                dismissOnTap(down, touchSlop)
                return@awaitEachGesture
            }

            val model = vm.pageModel(turnState.page)
            if (model == null) {
                // PDF text is still being extracted: say so only if the finger really stays there.
                vm.loadPageText(turnState.page)
                if (awaitHold(down, touchSlop)) onHint("Preparando o texto da página…")
                return@awaitEachGesture
            }
            if (model.lines.isEmpty()) {
                if (vm.needsTextExtraction && awaitHold(down, touchSlop)) onHint("Esta página não tem texto selecionável.")
                return@awaitEachGesture
            }
            val transform = currentTransform()
            val start = transform.toContent(down.position)
            // Margins, images, the end of a paragraph: those stay free for swiping and tapping.
            if (!model.isNearText(start.x, start.y, nearTextSlop / transform.scale)) return@awaitEachGesture

            val direct = markerMode || down.type == PointerType.Mouse || down.type == PointerType.Stylus
            val ready = if (direct) awaitDragStart(down, touchSlop) else awaitHold(down, touchSlop)
            if (!ready) return@awaitEachGesture

            val tracker = SelectionTracker.startAt(model, start.x, start.y) ?: return@awaitEachGesture
            haptic()
            if (direct) {
                trackUntilRelease(tracker, down, SelectionMode.MARKING)
            } else {
                // Held still: it's a selection until the finger moves, and then a marker stroke.
                selection = LiveSelection(tracker.scope, tracker.start, tracker.end, SelectionMode.SELECTED)
                tracking = true
                activeMarkId = null
                if (down.type == PointerType.Touch) fingerPosition = down.position
                val moved = awaitMoveAfterHold(down, touchSlop)
                tracking = false
                fingerPosition = Offset.Unspecified
                if (moved) trackUntilRelease(tracker, down, SelectionMode.MARKING)
            }
        }
    }

    /** True once the finger has rested for the hold time; moving or lifting it first gives false. */
    private suspend fun AwaitPointerEventScope.awaitHold(down: PointerInputChange, touchSlop: Float): Boolean {
        var interrupted = false
        withTimeoutOrNull(HOLD_MS) {
            while (!interrupted) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id }
                interrupted = change == null || !change.pressed || event.changes.size > 1 ||
                    (change.position - down.position).getDistance() > touchSlop
            }
        }
        return !interrupted
    }

    /** Direct mode: true when the pointer starts moving. Lifting it first remains a tap. */
    private suspend fun AwaitPointerEventScope.awaitDragStart(down: PointerInputChange, touchSlop: Float): Boolean {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: return false
            if (!change.pressed || event.changes.size > 1) return false
            if ((change.position - down.position).getDistance() > touchSlop) {
                change.consume()
                pointer = change.position
                return true
            }
        }
    }

    /** After a hold: true when the finger starts moving; false when it lifts (the selection stays). */
    private suspend fun AwaitPointerEventScope.awaitMoveAfterHold(down: PointerInputChange, touchSlop: Float): Boolean {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
            val change = event.changes.firstOrNull { it.id == down.id } ?: return false
            if (!change.pressed) return false
            if ((change.position - down.position).getDistance() > touchSlop) {
                pointer = change.position
                return true
            }
        }
    }

    /**
     * Follows the pointer until it lifts. Waiting past the first or last line of the page continues
     * on the neighboring page, if it holds more of the same chapter. The timeout is there because a
     * resting finger sends no events.
     */
    private suspend fun AwaitPointerEventScope.trackUntilRelease(
        tracker: SelectionTracker,
        down: PointerInputChange,
        mode: SelectionMode,
    ) {
        tracking = true
        activeMarkId = null
        val magnify = down.type == PointerType.Touch
        // A quick flick may have already covered a long way by the time this starts.
        var position = pointer
        currentTransform().toContent(position).let { tracker.moveTo(it.x, it.y) }
        publish(tracker, mode)
        var edge = 0
        var edgeSince = 0L
        while (true) {
            val event = withTimeoutOrNull(EDGE_POLL_MS) { awaitPointerEvent(PointerEventPass.Initial) }
            if (event != null) {
                event.changes.forEach { it.consume() }
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                // The event that lifts the finger counts too: it can carry a last stretch of movement.
                position = change.position
                if (magnify) fingerPosition = position
                val p = currentTransform().toContent(position)
                if (tracker.moveTo(p.x, p.y)) publish(tracker, mode)
                if (!change.pressed) break
            }
            val now = SystemClock.uptimeMillis()
            val atEdge = edgeDirection(position)
            if (atEdge != edge) {
                edge = atEdge
                edgeSince = now
            } else if (edge != 0 && now - edgeSince >= EDGE_DWELL_MS) {
                edgeSince = now
                if (continueOnNeighbor(tracker, edge)) {
                    val p = currentTransform().toContent(position)
                    tracker.moveTo(p.x, p.y)
                    publish(tracker, mode)
                }
            }
        }
        tracking = false
        fingerPosition = Offset.Unspecified
        finish(tracker, mode)
    }

    /** +1 below the page's last line, -1 above its first line, 0 anywhere else. */
    private fun edgeDirection(position: Offset): Int {
        val lines = vm.pageModel(turnState.page)?.lines?.takeIf { it.isNotEmpty() } ?: return 0
        val y = currentTransform().toContent(position).y
        return when {
            y > lines.last().bottom -> 1
            y < lines.first().top -> -1
            else -> 0
        }
    }

    private fun continueOnNeighbor(tracker: SelectionTracker, direction: Int): Boolean {
        if (!turnState.canGo(direction)) return false
        val target = turnState.page + direction
        val next: PageTextModel = vm.pageModel(target)?.takeIf { it.scope == tracker.scope } ?: return false
        turnState.jumpTo(target)
        tracker.continueOn(next)
        haptic()
        return true
    }

    private fun publish(tracker: SelectionTracker, mode: SelectionMode) {
        selection = LiveSelection(tracker.scope, tracker.start, tracker.end, mode)
    }

    private fun finish(tracker: SelectionTracker, mode: SelectionMode) {
        val (start, end) = tracker.finish()
        if (start >= end) {
            selection = null
            return
        }
        selection = LiveSelection(tracker.scope, start, end, mode)
        if (mode == SelectionMode.MARKING) {
            vm.saveHighlight(tracker.scope, start, end, color.key) { pendingSavedId = it }
        }
    }

    /** Touching elsewhere closes the options. A tap stops there; a swipe still turns the page. */
    private suspend fun AwaitPointerEventScope.dismissOnTap(down: PointerInputChange, touchSlop: Float) {
        val previousMark = activeMarkId
        dismiss()
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: return
            if ((change.position - down.position).getDistance() > touchSlop) return
            if (!change.pressed) {
                change.consume()
                // A tap right on another highlight goes straight to its options.
                handleTap(change.position, density)
                if (activeMarkId == previousMark) activeMarkId = null
                return
            }
        }
    }

    // ---------------------------------------------------------------- Handles

    private enum class Handle { START, END }

    /** Bottom ends of the selection, in screen coordinates; null for an end that's on another page. */
    fun handlePositions(): Pair<Offset?, Offset?> {
        val s = selection ?: return null to null
        if (s.mode != SelectionMode.SELECTED) return null to null
        val model = vm.pageModel(turnState.page)?.takeIf { it.scope == s.scope } ?: return null to null
        val boxes = model.boxes(s.start, s.end)
        if (boxes.isEmpty()) return null to null
        val transform = currentTransform()
        val first = transform.toScreen(boxes.first())
        val last = transform.toScreen(boxes.last())
        val startOnPage = s.start >= model.lines.first().start
        val endOnPage = s.end <= model.lines.last().end
        return (if (startOnPage) Offset(first.left, first.bottom) else null) to
            (if (endOnPage) Offset(last.right, last.bottom) else null)
    }

    private fun handleNear(p: Offset, density: Float): Handle? {
        val (start, end) = handlePositions()
        val reach = HANDLE_REACH_DP * density
        val toStart = start?.let { (p - it).getDistance() } ?: Float.MAX_VALUE
        val toEnd = end?.let { (p - it).getDistance() } ?: Float.MAX_VALUE
        return when {
            toStart > reach && toEnd > reach -> null
            toStart < toEnd -> Handle.START
            else -> Handle.END
        }
    }

    /** Screen position of a note indicator: beside its line, or at the top for a page note. */
    fun noteIconCenter(icon: PageNoteIcon, transform: PageTransform, density: Float, width: Float): Offset =
        if (icon.y != null) {
            Offset(width - NOTE_ICON_MARGIN_DP * density, icon.y * transform.scale + transform.dy + NOTE_ICON_DROP_DP * density)
        } else {
            Offset(width - PAGE_NOTE_ICON_X_DP * density, PAGE_NOTE_ICON_Y_DP * density)
        }

    private companion object {
        /** Long enough that a swipe starting slowly isn't taken for it; short enough to feel direct. */
        const val HOLD_MS = 280L
        const val EDGE_DWELL_MS = 650L
        const val EDGE_POLL_MS = 100L
        const val FLASH_HOLD_MS = 700L
        const val FLASH_FADE_MS = 500
        const val NEAR_TEXT_SLOP_DP = 8f
        const val MARK_TAP_SLOP_DP = 2f
        const val HANDLE_REACH_DP = 26f
        const val NOTE_ICON_REACH_DP = 20f
        const val NOTE_ICON_MARGIN_DP = 9f
        const val NOTE_ICON_DROP_DP = 8f
        const val PAGE_NOTE_ICON_X_DP = 46f
        const val PAGE_NOTE_ICON_Y_DP = 13f
    }
}
