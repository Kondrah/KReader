package com.kreader.reader

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kreader.data.settings.PageAnimation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * State of the page turner: the current page and the in-flight drag/animation offset
 * (pixels; negative = moving towards the next page, positive = towards the previous one).
 *
 * Only three pages are ever composed (previous, current, next), so memory use is constant
 * regardless of the document length.
 */
@Stable
class PageTurnState(initialPage: Int, pageCount: Int, private val scope: CoroutineScope) {
    var page by mutableIntStateOf(initialPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
        private set
    var pageCount by mutableIntStateOf(pageCount)
        internal set
    internal var offset by mutableFloatStateOf(0f)
    internal var width = 1f

    internal var animation: PageAnimation = PageAnimation.COVER
    internal var durationMs: Int = 300

    /** Vertical position (0 = top, 1 = bottom) where the page is held; tilts the paper fold. */
    internal var anchorY by mutableFloatStateOf(0.85f)

    /**
     * Called exactly once per page change, at the moment the turn is decided (tap, key, or a
     * swipe released past the threshold). Never called for cancelled swipes or at the ends.
     */
    var onTurn: ((delta: Int) -> Unit)? = null

    private var job: Job? = null
    private var pendingDelta = 0

    val isAnimating: Boolean get() = offset != 0f

    fun canGo(delta: Int): Boolean = (page + delta) in 0 until pageCount

    /** Turns one page forward (+1) or back (−1) with the configured animation. */
    fun turn(delta: Int, anchor: Float = 0.85f) {
        finishRunning()
        if (!canGo(delta)) return
        onTurn?.invoke(delta)
        if (animation == PageAnimation.NONE || durationMs <= 0) {
            page += delta
            return
        }
        anchorY = anchor
        settle(target = -delta * width, delta = delta, duration = durationMs)
    }

    /** Jumps straight to [target] (slider, search, bookmarks): no animation. */
    fun jumpTo(target: Int) {
        job?.cancel()
        job = null
        pendingDelta = 0
        offset = 0f
        page = target.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    }

    internal fun dragBy(dx: Float) {
        finishRunning()
        var next = offset + dx
        val blocked = (next > 0 && !canGo(-1)) || (next < 0 && !canGo(+1))
        // Paper fold: nothing to reveal at the first/last page, so the sheet stays put.
        if (blocked && animation == PageAnimation.COVER) next = 0f
        // Other modes: rubber-band at the first/last page.
        else if (blocked) next = offset + dx * 0.25f
        offset = next.coerceIn(-width, width)
    }

    internal fun release(velocityX: Float) {
        val threshold = width * 0.22f
        val fling = 900f
        val delta = when {
            (offset < -threshold || velocityX < -fling) && offset < 0 && canGo(+1) -> +1
            (offset > threshold || velocityX > fling) && offset > 0 && canGo(-1) -> -1
            else -> 0
        }
        if (delta != 0) onTurn?.invoke(delta)
        if (animation == PageAnimation.NONE) {
            offset = 0f
            if (delta != 0) page += delta
            return
        }
        val remaining = abs((if (delta == 0) 0f else -delta * width) - offset) / width
        settle(target = -delta * width, delta = delta, duration = (durationMs * remaining.coerceIn(0.35f, 1f)).toInt())
    }

    private fun settle(target: Float, delta: Int, duration: Int) {
        pendingDelta = delta
        job = scope.launch {
            try {
                animate(offset, target, animationSpec = tween(duration, easing = FastOutSlowInEasing)) { v, _ ->
                    offset = v
                }
            } finally {
                commit()
            }
        }
    }

    /** Completes an in-flight animation instantly (used when the user taps again quickly). */
    private fun finishRunning() {
        val j = job ?: return
        job = null
        j.cancel()
        commit()
    }

    private fun commit() {
        if (pendingDelta != 0) page = (page + pendingDelta).coerceIn(0, pageCount - 1)
        pendingDelta = 0
        offset = 0f
    }
}

@Composable
fun rememberPageTurnState(initialPage: Int, pageCount: Int): PageTurnState {
    val scope = rememberCoroutineScope()
    val state = remember { PageTurnState(initialPage, pageCount, scope) }
    state.pageCount = pageCount
    return state
}

/**
 * Renders the previous/current/next page and handles page-turn gestures:
 *  - horizontal swipe (left → next, right → previous) with the selected animation; with
 *    [PageAnimation.COVER] ("Folha") the page is folded under the finger by [PageCurl];
 *  - taps reported through [onTap] (the screen decides what side/center taps do).
 *
 * [swipeEnabled] is turned off while a PDF page is zoomed so panning doesn't turn pages.
 */
@Composable
fun PageTurner(
    state: PageTurnState,
    animation: PageAnimation,
    durationMs: Int,
    swipeEnabled: Boolean,
    paperColor: Color,
    darkPaper: Boolean,
    onTap: (Offset, IntSize) -> Unit,
    modifier: Modifier = Modifier,
    pageContent: @Composable (page: Int, isCurrent: Boolean) -> Unit,
) {
    state.animation = animation
    state.durationMs = durationMs
    val currentOnTap by rememberUpdatedState(onTap)
    val swipe by rememberUpdatedState(swipeEnabled)
    val dp = LocalDensity.current.density

    Box(
        modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { state.width = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { pos -> currentOnTap(pos, size) })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!swipe) return@awaitEachGesture
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var overSlop = 0f
                    val grabY = (down.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                        change.consume()
                        overSlop = over
                    } ?: return@awaitEachGesture
                    if (!swipe) return@awaitEachGesture
                    state.dragBy(overSlop)
                    state.anchorY = grabY
                    tracker.addPosition(drag.uptimeMillis, drag.position)
                    val completed = horizontalDrag(drag.id) { change ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        val dx = change.position.x - change.previousPosition.x
                        // In NONE mode the offset is tracked (to decide the turn) but never drawn.
                        state.dragBy(dx)
                        change.consume()
                    }
                    val velocity = if (completed) tracker.calculateVelocity().x else 0f
                    state.release(velocity)
                }
            },
    ) {
        val current = state.page
        val pages = listOf(current - 1, current, current + 1).filter { it in 0 until state.pageCount }
        for (p in pages) {
            key(p) {
                val rel = p - current // -1, 0, +1
                val layer = rememberGraphicsLayer()
                Box(
                    Modifier
                        .fillMaxSize()
                        .zIndex(zFor(rel, animation))
                        .then(
                            if (animation == PageAnimation.COVER) {
                                // Paper fold: each page is recorded once and redrawn by role.
                                Modifier.drawWithContent {
                                    val offset = state.offset
                                    val sheetRel = if (offset < 0f) 0 else if (offset > 0f) -1 else null
                                    val underRel = if (offset < 0f) 1 else if (offset > 0f) 0 else null
                                    when (rel) {
                                        sheetRel -> {
                                            layer.record {
                                                drawRect(paperColor)
                                                this@drawWithContent.drawContent()
                                            }
                                            val g = PageCurl.geometry(offset, state.anchorY, size.width, size.height)
                                            with(PageCurl) { drawTurningSheet(layer, g, paperColor, darkPaper, dp) }
                                        }
                                        underRel -> {
                                            drawRect(paperColor)
                                            drawContent()
                                        }
                                        0 -> if (sheetRel == null) {
                                            drawRect(paperColor)
                                            drawContent()
                                        }
                                        // Otherwise: not involved in this turn, stays hidden.
                                    }
                                }
                            } else {
                                Modifier
                                    .graphicsLayer {
                                        translationX = translationFor(rel, state.offset, state.width, animation)
                                        // Pages not involved in the current movement stay invisible.
                                        alpha = if (rel == 0 || involved(rel, state.offset, animation)) 1f else 0f
                                    }
                                    .drawWithContent {
                                        drawRect(paperColor)
                                        drawContent()
                                    }
                            },
                        ),
                ) {
                    pageContent(p, rel == 0)
                }
            }
        }
    }
}

private fun involved(rel: Int, offset: Float, animation: PageAnimation): Boolean = when {
    animation == PageAnimation.NONE -> false
    offset < 0f -> rel == 1
    offset > 0f -> rel == -1
    else -> false
}

private fun zFor(rel: Int, animation: PageAnimation): Float = when (animation) {
    // Paper fold: the turning sheet (current going forward, previous going back) is on top.
    PageAnimation.COVER -> when (rel) { -1 -> 2f; 0 -> 1f; else -> 0f }
    else -> 0f
}

private fun translationFor(rel: Int, offset: Float, width: Float, animation: PageAnimation): Float = when (animation) {
    PageAnimation.SLIDE -> offset + rel * width
    PageAnimation.COVER -> 0f // drawn by PageCurl, never translated
    PageAnimation.NONE -> if (rel == 0) 0f else rel * width
}
