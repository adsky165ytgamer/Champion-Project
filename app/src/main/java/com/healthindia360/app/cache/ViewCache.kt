package com.healthindia360.app.cache

import android.util.LruCache

/**
 * Bounded, thread-safe cache for hot computed/read views that are expensive to
 * recompute on every recomposition but cheap to invalidate when underlying data
 * changes.
 *
 * Size is bounded by the available app heap (~1/8 of max heap), so it cannot
 * grow unbounded. Entries are evicted LRU-first when the bound is exceeded.
 *
 * Use for derived, read-mostly values (sorted entry lists, summaries, formatted
 * strings) keyed by a cheaply-computed key (e.g. entries-hash + goal). The
 * ViewModel clears it on data mutations so a refresh recomputes from the new
 * source.
 */
object ViewCache {

    private val heapFraction = Runtime.getRuntime().maxMemory() / 8L
    // Conservative estimate: ~16 bytes/reference + value overhead; bound entries
    // to a small fraction of the heap budget so cache eviction stays predictable.
    private val maxEntries = (heapFraction / 1024L).coerceIn(128L, 1024L).toInt()

    private val cache = object : LruCache<String, Any>(maxEntries) {
        override fun sizeOf(key: String, value: Any): Int =
            (key.length + value.toString().length) * 4
    }

    /** Fetch a cached value, computing it via [block] if absent or stale. */
    @Synchronized
    fun <T> getOrCompute(key: String, block: () -> T): T {
        cache.get(key)?.let { @Suppress("UNCHECKED_CAST") return it as T }
        val value = block()
        cache.put(key, value)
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
