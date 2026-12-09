package com.vistara.iptv.playlist

/** Saved facts about a source's playlist file. */
data class SourceMeta(
    /** Server validator, sent back as If-None-Match so an unchanged file costs almost no data. */
    val etag: String?,
    /** Server's Last-Modified header, sent as If-Modified-Since when there is no etag. */
    val lastModified: String?,
    /** Last time we successfully confirmed the saved copy is current (new data or "304"). */
    val checkedAt: Long,
)

/** When to refresh automatically, and how to describe the age of a playlist. Pure Kotlin. */
object RefreshPolicy {

    const val STALE_AFTER_MS = 6L * 60 * 60_000
    const val RETRY_AFTER_FAILURE_MS = 5L * 60_000
    const val CHECK_INTERVAL_MS = 15L * 60_000

    /**
     * Whether an automatic refresh should run now.
     * [lastFailureAt] suppresses retries so an offline phone does not hammer the server.
     * Never while a refresh is already running, and never while the user is watching a channel.
     */
    fun shouldAutoRefresh(
        checkedAt: Long?,
        now: Long,
        refreshing: Boolean,
        playing: Boolean,
        lastFailureAt: Long?,
    ): Boolean {
        if (refreshing || playing) return false
        if (lastFailureAt != null && now - lastFailureAt in 0 until RETRY_AFTER_FAILURE_MS) return false
        if (checkedAt == null) return true
        // A clock set backwards makes the age negative: treat that as stale rather than fresh forever.
        val age = now - checkedAt
        return age < 0 || age >= STALE_AFTER_MS
    }

    /** "Just now", "5 min ago", "3 h ago", "2 d ago". */
    fun describeAge(checkedAt: Long?, now: Long): String {
        if (checkedAt == null) return "Not updated yet"
        val ageMs = now - checkedAt
        if (ageMs < 0) return "Updated recently"
        val minutes = ageMs / 60_000
        return when {
            minutes < 1 -> "Updated just now"
            minutes < 60 -> "Updated $minutes min ago"
            minutes < 60 * 24 -> "Updated ${minutes / 60} h ago"
            else -> "Updated ${minutes / (60 * 24)} d ago"
        }
    }
}
