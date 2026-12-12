package com.kreader.render

import android.util.LruCache

/**
 * Small LRU cache of rendered pages, bounded by bytes. With ALPHA_8 bitmaps a full-screen phone
 * page is ~2–3 MB, so the default budget keeps roughly the current page plus a few neighbours.
 *
 * Evicted bitmaps are not recycled explicitly: the UI might still be drawing them, and since
 * Android 8 bitmap memory is reclaimed automatically once unreferenced.
 */
class PageCache(maxBytes: Int = defaultBudget()) {

    data class Key(
        val page: Int,
        val width: Int,
        val height: Int,
        val crop: Boolean,
        val highContrast: Boolean,
    )

    private val cache = object : LruCache<Key, RenderedPage>(maxBytes) {
        override fun sizeOf(key: Key, value: RenderedPage): Int = value.bitmap.allocationByteCount
    }

    operator fun get(key: Key): RenderedPage? = cache.get(key)

    fun put(key: Key, page: RenderedPage) {
        cache.put(key, page)
    }

    fun clear() = cache.evictAll()

    companion object {
        private fun defaultBudget(): Int {
            val max = Runtime.getRuntime().maxMemory()
            return (max / 8).coerceIn(16L * 1024 * 1024, 48L * 1024 * 1024).toInt()
        }
    }
}
