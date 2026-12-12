package com.kreader.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Paper page-turn ("Folha") drawn as a physical fold.
 *
 * The turning sheet is folded along a line (the crease). Everything beyond the crease is
 * reflected back over the sheet, showing the back of the paper; the page underneath is
 * revealed where the sheet has been lifted. Geometry, for a page of width W:
 *
 *   ┌───────────────┬─────────┬──────────┐
 *   │ flat sheet    │  flap   │ revealed │
 *   │ (front)       │ (back)  │ page     │
 *   └───────────────┴────▲────┴──────────┘
 *                     crease (follows the finger)
 *
 * - Forward: the current page is the sheet, the crease moves from the right edge to the left.
 * - Backward: the previous page is the sheet, starting fully turned and unfolding to the right.
 * - The crease tilts toward the touched corner and straightens as the turn completes.
 *
 * Page content is recorded once into a [GraphicsLayer] (a GPU display list) and replayed with
 * clipping/reflection, so the effect costs no re-rendering of PDF pages or text.
 */
internal object PageCurl {

    /** Maximum crease tilt in radians (~13°), applied when the turn starts at a corner. */
    private const val MAX_TILT = 0.23f

    class Geometry(
        val crease: Offset,
        /** Unit normal of the crease, pointing to the lifted (turned) side. */
        val normal: Offset,
        /** Fraction of the page already turned, 0..1. */
        val progress: Float,
    )

    /** Crease geometry for an in-flight turn ([offset] as in [PageTurnState]). */
    fun geometry(offset: Float, anchorY: Float, width: Float, height: Float): Geometry {
        val creaseX = if (offset < 0f) width + offset else offset
        val progress = (1f - creaseX / width).coerceIn(0f, 1f)
        // How strongly the sheet is held by a corner: −1 = top, 0 = middle, +1 = bottom.
        val bias = (anchorY.coerceIn(0f, 1f) - 0.5f) * 2f
        // The crease is pinned to the held corner's edge (bottom or top row), so the fold grows
        // out of the corner and never pops in. The tilt vanishes as progress → 1 so the sheet
        // lies flat and fully turned at the end (forward) / at the start (backward).
        val tilt = MAX_TILT * bias * (1f - progress)
        return Geometry(
            crease = Offset(creaseX, if (bias >= 0f) height else 0f),
            normal = Offset(cos(tilt), sin(tilt)),
            progress = progress,
        )
    }

    /**
     * Draws the turning sheet. [layer] must already contain the sheet's recorded content
     * (paper background included).
     */
    fun DrawScope.drawTurningSheet(
        layer: GraphicsLayer,
        g: Geometry,
        paper: Color,
        dark: Boolean,
        dp: Float,
    ) {
        val w = size.width
        val h = size.height
        val p = g.crease
        val n = g.normal
        val rect = listOf(Offset(0f, 0f), Offset(w, 0f), Offset(w, h), Offset(0f, h))

        val flat = clipPolygon(rect, p, n, keepPositive = false)
        val lifted = clipPolygon(rect, p, n, keepPositive = true)
        val flap = lifted.map { reflect(it, p, n) }
        // How far the flap reaches from the crease (its width, measured along the normal).
        val depth = lifted.maxOfOrNull { dot(it - p, n) } ?: 0f

        // 1) Flat part of the sheet: untouched front of the page.
        if (flat.size >= 3) {
            clipPath(pathOf(flat)) { drawLayer(layer) }
        }
        if (lifted.size < 3 || depth <= 0.5f) return

        val lift = sin(PI.toFloat() * g.progress).coerceAtLeast(0.15f) // strongest mid-turn

        // 2) Shadow the lifted sheet casts on the page being revealed (right of the crease).
        val castWidth = min(w * 0.16f, 14f * dp + depth * 0.35f)
        clipPath(pathOf(lifted)) {
            drawRect(
                brush = Brush.linearGradient(
                    0f to Color.Black.copy(alpha = (if (dark) 0.55f else 0.30f) * lift),
                    0.35f to Color.Black.copy(alpha = (if (dark) 0.25f else 0.12f) * lift),
                    1f to Color.Transparent,
                    start = p,
                    end = p + n * castWidth,
                ),
            )
        }

        // 3) Soft drop shadow of the flap onto the flat page (stacked offsets ≈ blur).
        if (flat.size >= 3) {
            clipPath(pathOf(flat)) {
                val steps = floatArrayOf(2f, 5f, 9f)
                for (s in steps) {
                    val shift = n * (-s * dp)
                    drawPath(pathOf(flap.map { it + shift }), Color.Black.copy(alpha = 0.055f * lift))
                }
            }
        }

        // 4) The flap: back of the paper, with the page faintly showing through (mirrored),
        //    shaded like a curved sheet (dark crease → light middle → slight edge shading).
        val back = if (dark) Color(0xFF262626) else Color(0xFFF2F2F2)
        clipPath(pathOf(flap)) {
            drawRect(back)
            withTransform({ transform(reflectionMatrix(p, n)) }) { drawLayer(layer) }
            drawRect(back.copy(alpha = 0.88f))
            drawRect(
                brush = Brush.linearGradient(
                    0f to Color.Black.copy(alpha = if (dark) 0.45f else 0.24f),
                    0.18f to Color.Black.copy(alpha = if (dark) 0.15f else 0.07f),
                    0.55f to Color.White.copy(alpha = if (dark) 0.04f else 0.10f),
                    1f to Color.Black.copy(alpha = if (dark) 0.20f else 0.08f),
                    start = p,
                    end = p - n * depth,
                ),
            )
        }
    }

    // ---------------------------------------------------------------- geometry helpers

    private fun dot(a: Offset, b: Offset) = a.x * b.x + a.y * b.y

    private fun reflect(q: Offset, p: Offset, n: Offset): Offset {
        val d = dot(q - p, n)
        return q - n * (2f * d)
    }

    /** Reflection across the line through [p] with normal [n]: q' = q − 2((q − p)·n)n. */
    private fun reflectionMatrix(p: Offset, n: Offset): Matrix {
        val a = 1f - 2f * n.x * n.x
        val b = -2f * n.x * n.y
        val d = 1f - 2f * n.y * n.y
        val k = 2f * dot(p, n)
        return Matrix().apply {
            // Compose Matrix: this[row, column]; x' = m00 x + m10 y + m30 (column-vector convention).
            this[0, 0] = a; this[1, 0] = b; this[3, 0] = k * n.x
            this[0, 1] = b; this[1, 1] = d; this[3, 1] = k * n.y
        }
    }

    /** Sutherland–Hodgman clip of a convex polygon by the half-plane (q − p)·n ≥ 0 (or ≤ 0). */
    private fun clipPolygon(poly: List<Offset>, p: Offset, n: Offset, keepPositive: Boolean): List<Offset> {
        val sign = if (keepPositive) 1f else -1f
        val out = ArrayList<Offset>(poly.size + 2)
        for (i in poly.indices) {
            val a = poly[i]
            val b = poly[(i + 1) % poly.size]
            val da = sign * dot(a - p, n)
            val db = sign * dot(b - p, n)
            if (da >= 0f) out += a
            if ((da >= 0f) != (db >= 0f)) {
                val t = da / (da - db)
                out += a + (b - a) * t
            }
        }
        return out
    }

    private fun pathOf(points: List<Offset>): Path = Path().apply {
        if (points.isEmpty()) return@apply
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
        close()
    }
}
