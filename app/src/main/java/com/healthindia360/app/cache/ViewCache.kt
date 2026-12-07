package com.healthindia360.app.cache

import android.util.LruCache

/**
 * Bounded, thread-safe cache for hot computed/read views that are expensive to
 * recompute on every recomposition but cheap to invalidate when underlying data
 * changes.
 *
 * Budgeted in bytes (~1/8 of max heap, clamped between 512 KB and 4 MB) to match
 * [sizeOf] byte accounting so larger objects such as [InsightsReport] (~2-4 KB)
 * remain cached rather than getting evicted immediately on insert.
 */
object ViewCache {

    private val maxBytes = (Runtime.getRuntime().maxMemory() / 8L)
        .coerceIn(512L * 1024L, 4L * 1024L * 1024L)
        .toInt()

    private val cache = object : LruCache<String, Any>(maxBytes) {
        override fun sizeOf(key: String, value: Any): Int =
            ((key.length + value.toString().length) * 4).coerceAtLeast(1)
    }

    /** Fetch a cached value, computing it via [block] if absent or stale. */
    @Synchronized
    fun <T> getOrCompute(key: String, block: () -> T): T {
        cache.get(key)?.let { @Suppress("UNCHECKED_CAST") return it as T }
        val value = block()
        if (value != null) {
            cache.put(key, value)
        }
        return value
    }

    /** Return a cached value if present, or null without inserting into LruCache. */
    @Synchronized
    fun <T> getOrNull(key: String): T? {
        @Suppress("UNCHECKED_CAST")
        return cache.get(key) as? T
    }

    /** Remove a single key. */
    @Synchronized
    fun remove(key: String) {
        cache.remove(key)
    }

    /** Clear the whole cache (call on data mutations before refresh). */
    @Synchronized
    fun clear() {
        cache.evictAll()
    }
}
