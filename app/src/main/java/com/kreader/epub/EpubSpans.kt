package com.kreader.epub

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.style.LineHeightSpan
import android.text.style.ReplacementSpan
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Adds vertical space before the first line and after the last line of a paragraph.
 * Values are fractions of the font's line height so they follow the font size setting.
 */
class ParagraphSpacingSpan(
    private val beforeEm: Float,
    private val afterEm: Float,
) : LineHeightSpan {
    override fun chooseHeight(
        text: CharSequence,
        start: Int,
        end: Int,
        spanstartv: Int,
        lineHeight: Int,
        fm: Paint.FontMetricsInt,
    ) {
        val spanned = text as? android.text.Spanned ?: return
        val spanStart = spanned.getSpanStart(this)
        val spanEnd = spanned.getSpanEnd(this)
        val unit = fm.descent - fm.ascent
        if (start == spanStart && beforeEm > 0f) {
            val extra = (unit * beforeEm).roundToInt()
            fm.ascent -= extra
            fm.top -= extra
        }
        if (end >= spanEnd && afterEm > 0f) {
            val extra = (unit * afterEm).roundToInt()
            fm.descent += extra
            fm.bottom += extra
        }
    }
}

/**
 * An EPUB illustration laid out as its own line. Only the image dimensions are needed for
 * pagination; the pixels are decoded lazily (and converted to grayscale) when the page is drawn.
 */
class EpubImageSpan(
    private val path: String,
    private val intrinsicWidth: Int,
    private val intrinsicHeight: Int,
    private val images: EpubImageProvider,
) : ReplacementSpan() {

    private var drawW = 1
    private var drawH = 1
    /** Line ascent. StaticLayout multiplies line height by the line spacing (adding the extra
     *  below the baseline), so the line reserves drawH / spacing and the image fills the extra. */
    private var lineH = 1

    private fun measure() {
        val maxW = images.maxWidth.coerceAtLeast(1)
        val maxH = (images.maxHeight * 0.96f).toInt().coerceAtLeast(1)
        // EPUB images are sized in CSS pixels; allow upscaling up to the screen density.
        val scale = min(min(maxW.toFloat() / intrinsicWidth, maxH.toFloat() / intrinsicHeight), images.density)
        drawW = (intrinsicWidth * scale).roundToInt().coerceAtLeast(1)
        drawH = (intrinsicHeight * scale).roundToInt().coerceAtLeast(1)
        lineH = kotlin.math.ceil(drawH / images.lineSpacing.coerceAtLeast(1f)).toInt().coerceAtLeast(1)
    }

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        measure()
        if (fm != null) {
            fm.ascent = -lineH
            fm.top = -lineH
            fm.descent = 0
            fm.bottom = 0
        }
        return drawW
    }

    override fun draw(
        canvas: Canvas,
        text: CharSequence?,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint,
    ) {
        val bmp = images.load(path, drawW, drawH) ?: return
        val imageTop = (y - lineH).toFloat()
        canvas.drawBitmap(bmp, null, RectF(x, imageTop, x + drawW, imageTop + drawH), images.drawPaint)
    }
}
