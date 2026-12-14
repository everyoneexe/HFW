package dev.hfw.core

/** Time bounds for avoiding synchronous provider I/O while keeping icon changes self-healing. */
internal object LegacyIconCachePolicy {
    const val POSITIVE_TTL_MS = 10_000L
    const val MISS_TTL_MS = 3_000L

    fun isFresh(loadedAt: Long, now: Long, miss: Boolean): Boolean {
        val ttl = if (miss) MISS_TTL_MS else POSITIVE_TTL_MS
        return loadedAt >= 0L && now >= loadedAt && now - loadedAt <= ttl
    }
}
