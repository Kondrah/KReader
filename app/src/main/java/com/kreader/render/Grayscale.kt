package com.kreader.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Everything that turns color content into grayscale lives here.
 *
 * Two strategies are used:
 *
 * 1. **PDF pages → "ink" bitmaps** ([toInk]). A rendered ARGB page is converted to luminance
 *    (Rec. 601 weights, the same ones `ColorMatrix.setSaturation(0)` uses) and stored as an
 *    `ALPHA_8` bitmap where alpha = amount of ink (255 − luminance). The UI draws it tinted with
 *    the theme's ink color over the paper color, which guarantees:
 *      - pure neutral grays (R = G = B) whatever the source colors were;
 *      - free light/dark inversion (black ink on white, or white ink on black);
 *      - 1 byte per pixel instead of 4 (4× less RAM per cached page).
 *
 * 2. **Covers and EPUB images** ([toGrayscale], [grayscalePaint]) use an Android [ColorMatrix]
 *    with zero saturation, optionally combined with an inversion matrix for dark mode.
 *
 * The original files are never modified; conversion happens only at render time.
 */
object Grayscale {

    /** Rec. 601 luma weights, scaled to 8.8 fixed point (77 + 150 + 29 = 256). */
    private const val WR = 77
    private const val WG = 150
    private const val WB = 29

    private val identityLut = IntArray(256) { it }

    /**
     * High contrast: drops faint noise (paper texture, scan dust) and darkens mid-tones so thin
     * or light-gray text becomes solid. Values are "ink" amounts (0 = paper, 255 = full ink).
     */
    private val highContrastLut = IntArray(256) { ink ->
        if (ink < 18) {
            0
        } else {
            val n = ((ink - 18) / (255f - 18f)).coerceIn(0f, 1f)
            (255f * n.pow(0.6f)).roundToInt().coerceIn(0, 255)
        }
    }

    fun inkLut(highContrast: Boolean): IntArray = if (highContrast) highContrastLut else identityLut

    /**
     * Converts an opaque ARGB_8888 bitmap into an ALPHA_8 "ink" bitmap.
     * [rowBuffer] is reused between calls to avoid allocations; it must hold at least `src.width` ints.
     */
    fun toInk(src: Bitmap, lut: IntArray, rowBuffer: IntArray): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val stride = out.rowBytes
        val bytes = ByteArray(stride * h)
        for (y in 0 until h) {
            src.getPixels(rowBuffer, 0, w, 0, y, w, 1)
            val base = y * stride
            for (x in 0 until w) {
                val c = rowBuffer[x]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val luminance = (r * WR + g * WG + b * WB) shr 8
                bytes[base + x] = lut[255 - luminance].toByte()
            }
        }
        out.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
        return out
    }

    /** Zero-saturation color matrix (R = G = B = luma). */
    fun saturationZeroMatrix(): ColorMatrix = ColorMatrix().apply { setSaturation(0f) }

    /** Grayscale matrix followed by an inversion (for dark mode images). */
    fun invertedGrayscaleMatrix(): ColorMatrix {
        val invert = ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        return saturationZeroMatrix().apply { postConcat(invert) }
    }

    fun grayscalePaint(inverted: Boolean): Paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(if (inverted) invertedGrayscaleMatrix() else saturationZeroMatrix())
    }

    /**
     * Returns a grayscale ARGB copy of [src] (optionally scaled to [targetWidth] x [targetHeight]),
     * composited on white so transparent areas don't turn black.
     */
    fun toGrayscale(src: Bitmap, targetWidth: Int = src.width, targetHeight: Int = src.height): Bitmap {
        val out = Bitmap.createBitmap(targetWidth.coerceAtLeast(1), targetHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint = grayscalePaint(inverted = false)
        canvas.drawBitmap(
            src,
            null,
            android.graphics.Rect(0, 0, out.width, out.height),
            paint,
        )
        return out
    }
}
