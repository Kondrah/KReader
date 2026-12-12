package com.kreader.render

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A rendered page: an ALPHA_8 ink bitmap plus the geometry used to produce it. */
class RenderedPage(val bitmap: Bitmap, val geometry: PageGeometry)

/**
 * How a page (or its cropped content area) is fitted into the viewport.
 * [clip] is in PDF points; [scale] converts points to pixels.
 */
data class PageGeometry(
    val clip: RectF,
    val scale: Float,
    val width: Int,
    val height: Int,
)

/**
 * Thin, thread-safe wrapper around [PdfRenderer].
 *
 * PdfRenderer allows a single open page at a time and is not thread-safe, so every access is
 * serialized through [mutex] and runs on the IO dispatcher. Pages are rendered on demand only:
 * nothing is loaded up-front, which keeps memory flat even for documents with thousands of pages.
 */
class PdfDocumentRenderer private constructor(
    private val fd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : Closeable {

    val pageCount: Int = renderer.pageCount

    private val mutex = Mutex()
    private val pageSizes = arrayOfNulls<RectF>(pageCount)
    private val contentBounds = HashMap<Int, RectF>()
    private var scratch: Bitmap? = null
    private var rowBuffer = IntArray(0)

    @Volatile
    private var closed = false

    /** Page bounds in points, origin at 0,0. */
    suspend fun pageBounds(index: Int): RectF = locked {
        pageBoundsLocked(index)
    }

    /**
     * Renders page [index] fitted (contain) into [viewportW] x [viewportH] pixels.
     * With [cropMargins], blank margins are detected and trimmed so the text fills the screen.
     */
    suspend fun render(
        index: Int,
        viewportW: Int,
        viewportH: Int,
        cropMargins: Boolean,
        highContrast: Boolean,
    ): RenderedPage = locked {
        val bounds = pageBoundsLocked(index)
        val clip = if (cropMargins) contentBoundsLocked(index, bounds) else bounds
        val geometry = fit(clip, viewportW, viewportH)
        val matrix = Matrix().apply {
            postTranslate(-clip.left, -clip.top)
            postScale(geometry.scale, geometry.scale)
        }
        val bmp = renderLocked(index, geometry.width, geometry.height, matrix, Grayscale.inkLut(highContrast))
        RenderedPage(bmp, geometry)
    }

    /**
     * Renders an arbitrary region at high resolution: [matrix] maps page points to output pixels.
     * Used for sharp zoomed-in views without rendering the whole page at a huge size.
     */
    suspend fun renderRegion(
        index: Int,
        outW: Int,
        outH: Int,
        matrix: Matrix,
        highContrast: Boolean,
    ): Bitmap = locked {
        renderLocked(index, outW, outH, matrix, Grayscale.inkLut(highContrast))
    }

    /** Small grayscale ARGB thumbnail of a page (used for library covers). */
    suspend fun thumbnail(index: Int, maxWidth: Int): Bitmap = locked {
        val bounds = pageBoundsLocked(index)
        val scale = maxWidth / bounds.width()
        val w = maxWidth
        val h = (bounds.height() * scale).roundToInt().coerceAtLeast(1)
        val argb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        argb.eraseColor(Color.WHITE)
        val page = renderer.openPage(index)
        try {
            page.render(argb, null, Matrix().apply { postScale(scale, scale) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        } finally {
            page.close()
        }
        val gray = Grayscale.toGrayscale(argb)
        argb.recycle()
        gray
    }

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            check(!closed) { "Document closed" }
            block()
        }
    }

    private fun pageBoundsLocked(index: Int): RectF {
        pageSizes[index]?.let { return it }
        val page = renderer.openPage(index)
        val r = try {
            RectF(0f, 0f, page.width.toFloat(), page.height.toFloat())
        } finally {
            page.close()
        }
        pageSizes[index] = r
        return r
    }

    private fun renderLocked(index: Int, w: Int, h: Int, matrix: Matrix, lut: IntArray): Bitmap {
        val target = obtainScratch(w, h)
        target.eraseColor(Color.WHITE)
        val page = renderer.openPage(index)
        try {
            page.render(target, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        } finally {
            page.close()
        }
        if (rowBuffer.size < w) rowBuffer = IntArray(w)
        return Grayscale.toInk(target, lut, rowBuffer)
    }

    /** Reuses one ARGB scratch bitmap for consecutive renders of the same size. */
    private fun obtainScratch(w: Int, h: Int): Bitmap {
        val s = scratch
        if (s != null && !s.isRecycled && s.width == w && s.height == h) return s
        s?.recycle()
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { scratch = it }
    }

    /**
     * Finds the printed area of a page by rendering a small preview and scanning for ink.
     * Results are cached per page. Falls back to the full page for blank pages.
     */
    private fun contentBoundsLocked(index: Int, bounds: RectF): RectF {
        contentBounds[index]?.let { return it }
        val probeW = 220
        val scale = probeW / bounds.width()
        val probeH = (bounds.height() * scale).roundToInt().coerceAtLeast(1)
        val ink = renderLocked(index, probeW, probeH, Matrix().apply { postScale(scale, scale) }, Grayscale.inkLut(false))
        val stride = ink.rowBytes
        val bytes = ByteArray(stride * probeH)
        ink.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(bytes))
        ink.recycle()

        val threshold = 40
        var top = -1
        var bottom = -1
        var left = probeW
        var right = -1
        for (y in 0 until probeH) {
            var rowHasInk = false
            val base = y * stride
            for (x in 0 until probeW) {
                if ((bytes[base + x].toInt() and 0xFF) > threshold) {
                    rowHasInk = true
                    if (x < left) left = x
                    if (x > right) right = x
                }
            }
            if (rowHasInk) {
                if (top < 0) top = y
                bottom = y
            }
        }

        val result = if (top < 0 || right < 0) {
            bounds
        } else {
            val padX = bounds.width() * 0.025f
            val padY = bounds.height() * 0.02f
            var r = RectF(
                max(bounds.left, left / scale - padX),
                max(bounds.top, top / scale - padY),
                min(bounds.right, (right + 1) / scale + padX),
                min(bounds.bottom, (bottom + 1) / scale + padY),
            )
            // Never zoom into a tiny fragment (e.g. a page with only a page number).
            r = ensureMinSize(r, bounds, 0.45f)
            r
        }
        contentBounds[index] = result
        return result
    }

    private fun ensureMinSize(r: RectF, bounds: RectF, minFraction: Float): RectF {
        val minW = bounds.width() * minFraction
        val minH = bounds.height() * minFraction
        val out = RectF(r)
        if (out.width() < minW) {
            val cx = out.centerX()
            out.left = (cx - minW / 2).coerceIn(bounds.left, bounds.right - minW)
            out.right = out.left + minW
        }
        if (out.height() < minH) {
            val cy = out.centerY()
            out.top = (cy - minH / 2).coerceIn(bounds.top, bounds.bottom - minH)
            out.bottom = out.top + minH
        }
        return out
    }

    override fun close() {
        if (closed) return
        // Wait for any in-flight render, then release native resources.
        kotlinx.coroutines.runBlocking {
            mutex.withLock {
                closed = true
                runCatching { renderer.close() }
                runCatching { fd.close() }
                scratch?.recycle()
                scratch = null
            }
        }
    }

    companion object {
        /** Opens [file]; throws on corrupt or password-protected documents. */
        fun open(file: File): PdfDocumentRenderer {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            return try {
                PdfDocumentRenderer(fd, PdfRenderer(fd))
            } catch (t: Throwable) {
                fd.close()
                throw t
            }
        }

        /** Fits [clip] (points) into the viewport, preserving aspect ratio. */
        fun fit(clip: RectF, viewportW: Int, viewportH: Int): PageGeometry {
            val scale = min(viewportW / clip.width(), viewportH / clip.height())
            return PageGeometry(
                clip = RectF(clip),
                scale = scale,
                width = (clip.width() * scale).roundToInt().coerceAtLeast(1),
                height = (clip.height() * scale).roundToInt().coerceAtLeast(1),
            )
        }
    }
}
