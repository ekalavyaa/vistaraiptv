package com.vistara.iptv.health

import com.vistara.iptv.model.Channel

/**
 * Turns individual probe results into a status. One failure never means dead:
 * streams flap, and a phone can simply be offline.
 */
object HealthPolicy {

    /** Soft failures (timeouts, connection errors) must span this long to count as dead. */
    const val SOFT_FAILURE_SPAN_MS = 10 * 60_000L

    private const val OK_FRESH_MS = 24 * 60 * 60_000L
    private const val FAILING_RECHECK_MS = 10 * 60_000L
    private const val DEAD_RECHECK_MS = 7 * 24 * 60 * 60_000L

    private val hardFailurePrefixes = listOf(
        "HTTP 404",
        "HTTP 410",
        "not m3u8",
        "html page",
        "empty playlist",
        // Playback's BAD_HTTP_STATUS covers 5xx and 403 too, which can be temporary, so it is not hard.
        "ERROR_CODE_IO_FILE_NOT_FOUND",
        "ERROR_CODE_PARSING_",
    )

    /** Hard failures point at the stream itself, not at the network, so two in a row are enough. */
    fun isHard(reason: String): Boolean = hardFailurePrefixes.any { reason.startsWith(it) }

    fun next(previous: ChannelHealth?, result: ProbeResult, now: Long): ChannelHealth = when (result) {
        is ProbeResult.Ok -> ChannelHealth(
            status = HealthStatus.OK,
            lastCheckedAt = now,
            lastOkAt = now,
            failures = 0,
            lastError = null,
            firstFailureAt = null,
            latencyMs = result.latencyMs,
        )

        is ProbeResult.Unverified -> ChannelHealth(
            status = HealthStatus.UNVERIFIED,
            lastCheckedAt = now,
            lastOkAt = previous?.lastOkAt,
            failures = 0,
            lastError = result.reason,
            firstFailureAt = null,
            latencyMs = null,
        )

        is ProbeResult.Failed -> {
            val priorFailures = previous?.failures ?: 0
            val failures = priorFailures + 1
            val firstFailureAt = if (priorFailures > 0) previous?.firstFailureAt ?: now else now
            val dead = failures >= 2 &&
                (isHard(result.reason) || now - firstFailureAt >= SOFT_FAILURE_SPAN_MS)
            ChannelHealth(
                status = if (dead) HealthStatus.DEAD else HealthStatus.FAILING,
                lastCheckedAt = now,
                lastOkAt = previous?.lastOkAt,
                failures = failures,
                lastError = result.reason,
                firstFailureAt = firstFailureAt,
                latencyMs = null,
            )
        }
    }

    /** Whether a stored result is old enough to probe again. */
    fun isStale(health: ChannelHealth?, now: Long): Boolean {
        if (health == null) return true
        val age = now - health.lastCheckedAt
        return when (health.status) {
            HealthStatus.OK, HealthStatus.UNVERIFIED -> age > OK_FRESH_MS
            HealthStatus.FAILING -> age > FAILING_RECHECK_MS
            HealthStatus.DEAD -> age > DEAD_RECHECK_MS
            HealthStatus.UNKNOWN -> true
        }
    }
}

object HealthSummary {

    private fun rank(status: HealthStatus) = when (status) {
        HealthStatus.OK -> 0
        HealthStatus.UNVERIFIED -> 1
        HealthStatus.FAILING -> 2
        HealthStatus.UNKNOWN -> 3
        HealthStatus.DEAD -> 4
    }

    fun ofUrl(url: String, health: Map<String, ChannelHealth>): HealthStatus =
        health[url]?.status ?: HealthStatus.UNKNOWN

    /** A channel is as healthy as its best stream: dead only when every URL is dead. */
    fun of(channel: Channel, health: Map<String, ChannelHealth>): HealthStatus {
        if (health.isEmpty()) return HealthStatus.UNKNOWN
        return channel.allUrls.map { ofUrl(it, health) }.minByOrNull(::rank) ?: HealthStatus.UNKNOWN
    }

    /** Stable sort: best URLs first, dead ones last. */
    fun orderUrls(urls: List<String>, health: Map<String, ChannelHealth>): List<String> =
        urls.sortedBy { rank(ofUrl(it, health)) }
}
