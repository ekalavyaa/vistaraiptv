package com.vistara.iptv.health

enum class HealthStatus {
    /** Never checked. */
    UNKNOWN,
    OK,

    /** Cannot be checked reliably (expiring URL, ended playlist, non-HTTP). Treated as usable. */
    UNVERIFIED,

    /** Failed recently, not yet confirmed dead. Still shown. */
    FAILING,

    /** Confirmed failing. Hidden by default. */
    DEAD,
}

data class ChannelHealth(
    val status: HealthStatus,
    val lastCheckedAt: Long,
    val lastOkAt: Long?,
    val failures: Int,
    val lastError: String?,
    val firstFailureAt: Long?,
    val latencyMs: Int?,
)

/** Outcome of one probe or one real playback attempt of a single stream URL. */
sealed interface ProbeResult {
    data class Ok(val latencyMs: Int? = null) : ProbeResult
    data class Failed(val reason: String) : ProbeResult
    data class Unverified(val reason: String) : ProbeResult
}

data class HealthProgress(val done: Int, val total: Int)
