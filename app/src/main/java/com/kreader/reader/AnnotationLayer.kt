package com.kreader.reader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.kreader.data.db.MarkKind
import com.kreader.knowledge.TextBox
import com.kreader.ui.theme.HighlightColor
import com.kreader.ui.theme.LocalReaderColors

/**
 * What's painted around the text of a page, in its own layer *under* the ink: highlights (saved and
 * in progress), points of interest, note indicators and the favorite ribbon.
 *
 * A stroke in progress only invalidates this layer. The text above it is a separate layer that
 * isn't redrawn, and nothing about the layout changes, so the marker can't disturb the page.
 */
@Composable
fun AnnotationLayer(
    annotations: PageAnnotations,
    controller: MarkerController,
    page: Int,
    transform: () -> PageTransform,
    liveBoxes: () -> List<TextBox>,
) {
    val colors = LocalReaderColors.current
    val ribbon by animateFloatAsState(if (annotations.favorite) 1f else 0f, tween(220), label = "ribbon")
    Canvas(Modifier.fillMaxSize()) {
        val t = transform()
        val density = this.density
        annotations.marks.forEach { mark ->
            if (mark.kind == MarkKind.POINT) {
                mark.boxes.forEach { drawPointUnderline(t.toScreen(it), colors.secondaryInk, density) }
            } else {
                val c = HighlightColor.fromKey(mark.color)
                val fill = c.fill(colors.isDark)
                val edge = c.edge(colors.isDark)
                mark.boxes.forEach { drawMarker(t.toScreen(it), fill, edge, density) }
            }
        }

        val selection = controller.selection
        if (selection != null) {
            val fill: Color
            val edge: Color
            if (selection.mode == SelectionMode.MARKING) {
                fill = controller.color.fill(colors.isDark)
                edge = controller.color.edge(colors.isDark)
            } else {
                fill = colors.ink.copy(alpha = 0.14f)
                edge = colors.ink.copy(alpha = 0.22f)
            }
            liveBoxes().forEach { drawMarker(t.toScreen(it), fill, edge, density) }
        }

        if (controller.flashPage == page) {
            val alpha = controller.flashOpacity
            if (alpha > 0f) {
                controller.flashBoxes.forEach { box ->
                    val r = t.toScreen(box).inflate(1.5f * density)
                    drawRoundRect(
                        color = colors.ink.copy(alpha = 0.75f * alpha),
                        topLeft = r.topLeft,
                        size = r.size,
                        cornerRadius = CornerRadius(4f * density),
                        style = Stroke(width = 1.5f * density),
                    )
                }
            }
        }

        val width = size.width
        annotations.noteIcons.forEach { icon ->
            drawNoteIcon(controller.noteIconCenter(icon, t, density, width), colors.secondaryInk, density)
        }
        if (ribbon > 0f) drawRibbon(colors.ink.copy(alpha = 0.72f), ribbon, density)
    }
}

/**
 * A marker stroke over one line of text: translucent, with soft corners and a barely visible edge,
 * reaching just past the first and last letters as a real marker does.
 */
private fun DrawScope.drawMarker(r: Rect, fill: Color, edge: Color, density: Float) {
    val overhang = 1f * density
    val topLeft = Offset(r.left - overhang, r.top)
    val size = Size(r.width + 2 * overhang, r.height)
    val radius = CornerRadius(3.5f * density)
    drawRoundRect(fill, topLeft, size, radius)
    drawRoundRect(edge, topLeft, size, radius, style = Stroke(width = 0.5f * density))
}

private fun DrawScope.drawPointUnderline(r: Rect, color: Color, density: Float) {
    val y = r.bottom + 0.5f * density
    drawLine(
        color = color,
        start = Offset(r.left, y),
        end = Offset(r.right, y),
        strokeWidth = 1.2f * density,
        cap = StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.2f * density, 3f * density)),
    )
}

/** A tiny note in the margin: a page corner with two lines of writing. */
private fun DrawScope.drawNoteIcon(center: Offset, color: Color, density: Float) {
    val w = 9f * density
    val h = 10f * density
    val left = center.x - w / 2
    val top = center.y - h / 2
    drawRoundRect(
        color = color,
        topLeft = Offset(left, top),
        size = Size(w, h),
        cornerRadius = CornerRadius(1.5f * density),
        style = Stroke(width = 1f * density),
    )
    val pad = 2.2f * density
    for (i in 1..2) {
        val y = top + h * i / 3f
        drawLine(color, Offset(left + pad, y), Offset(left + w - pad, y), strokeWidth = 0.8f * density)
    }
}

/** The favorite marker: a small ribbon hanging from the top edge of the page. */
private fun DrawScope.drawRibbon(color: Color, progress: Float, density: Float) {
    val w = 12f * density
    val h = 20f * density * progress
    val right = size.width - 18f * density
    val left = right - w
    val notch = 5f * density * progress
    val path = Path().apply {
        moveTo(left, 0f)
        lineTo(right, 0f)
        lineTo(right, h)
        lineTo(left + w / 2, h - notch)
        lineTo(left, h)
        close()
    }
    drawPath(path, color)
}
