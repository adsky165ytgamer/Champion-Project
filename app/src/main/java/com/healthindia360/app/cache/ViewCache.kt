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

    /** Explicitly store a value under [key]. */
    @Synchronized
    fun put(key: String, value: Any) {
        cache.put(key, value)
    }

    /** Fetch a cached value, computing it via [block] if absent or stale. */
    @Synchronized
    fun <T : Any> getOrCompute(key: String, block: () -> T): T {
        cache.get(key)?.let { @Suppress("UNCHECKED_CAST") return it as T }
        val value = block()
        cache.put(key, value)
        return value
    }

    /** Return a cached value if present and matching [T], or null without inserting into LruCache. */
    @Synchronized
    fun getRaw(key: String): Any? = cache.get(key)

    /** Return a cached value if present and matching [T], or null without inserting into LruCache. */
    inline fun <reified T : Any> getOrNull(key: String): T? = getRaw(key) as? T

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
