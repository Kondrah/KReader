package com.kreader.epub

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.util.LruCache
import com.kreader.render.Grayscale

/**
 * Decodes EPUB images on demand, converts them to grayscale and keeps a small LRU cache.
 * Layout constraints ([maxWidth], [maxHeight], [density]) are updated before each pagination.
 */
class EpubImageProvider(private val archive: EpubArchive) {

    @Volatile var maxWidth: Int = 1000
    @Volatile var maxHeight: Int = 1600
    @Volatile var density: Float = 2f
    @Volatile var lineSpacing: Float = 1f

    /** Paint used to draw images: grayscale, or inverted grayscale in dark mode. */
    @Volatile var drawPaint: Paint = Grayscale.grayscalePaint(inverted = false)
        private set

    private var inverted = false

    private val cache = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    fun setInverted(value: Boolean) {
        if (value == inverted) return
        inverted = value
        drawPaint = Grayscale.grayscalePaint(inverted = value)
    }

    /** Image dimensions without decoding pixels. */
    fun bounds(path: String): Pair<Int, Int>? {
        val bytes = archive.read(path) ?: return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        return opts.outWidth to opts.outHeight
    }

    /** Grayscale bitmap of [path] at (approximately) [w] x [h]. */
    fun load(path: String, w: Int, h: Int): Bitmap? {
        val key = "$path@$w x $h"
        cache.get(key)?.let { return it }
        val bytes = archive.read(path) ?: return null
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / (sample * 2) >= w && opts.outHeight / (sample * 2) >= h) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        val gray = Grayscale.toGrayscale(decoded, w, h)
        if (gray !== decoded) decoded.recycle()
        cache.put(key, gray)
        return gray
    }

    fun clear() = cache.evictAll()
}
