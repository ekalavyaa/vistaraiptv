package com.vistara.iptv.health

import com.vistara.iptv.model.Channel
import com.vistara.iptv.model.ChannelLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthPolicyTest {

    private val t0 = 1_000_000_000L
    private val min = 60_000L

    private fun fail(reason: String) = ProbeResult.Failed(reason)

    @Test
    fun okResetsFailures() {
        val failing = HealthPolicy.next(null, fail("timeout"), t0)
        val ok = HealthPolicy.next(failing, ProbeResult.Ok(120), t0 + min)
        assertEquals(HealthStatus.OK, ok.status)
        assertEquals(0, ok.failures)
        assertEquals(120, ok.latencyMs)
    }

    @Test
    fun singleFailureIsOnlyFailing() {
        val h = HealthPolicy.next(null, fail("HTTP 404"), t0)
        assertEquals(HealthStatus.FAILING, h.status)
        assertEquals(1, h.failures)
    }

    @Test
    fun twoHardFailuresMakeDead() {
        val first = HealthPolicy.next(null, fail("HTTP 404"), t0)
        val second = HealthPolicy.next(first, fail("HTTP 404"), t0 + min)
        assertEquals(HealthStatus.DEAD, second.status)
    }

    @Test
    fun softFailuresCloseTogetherStayFailing() {
        val first = HealthPolicy.next(null, fail("SocketTimeoutException"), t0)
        val second = HealthPolicy.next(first, fail("SocketTimeoutException"), t0 + min)
        assertEquals(HealthStatus.FAILING, second.status)
    }

    @Test
    fun softFailuresSpreadOverTimeMakeDead() {
        val first = HealthPolicy.next(null, fail("SocketTimeoutException"), t0)
        val second = HealthPolicy.next(first, fail("SocketTimeoutException"), t0 + HealthPolicy.SOFT_FAILURE_SPAN_MS)
        assertEquals(HealthStatus.DEAD, second.status)
    }

    @Test
    fun firstFailureTimeIsKeptAcrossFailures() {
        val first = HealthPolicy.next(null, fail("timeout"), t0)
        val second = HealthPolicy.next(first, fail("timeout"), t0 + min)
        assertEquals(t0, second.firstFailureAt)
    }

    @Test
    fun recoveryAfterFailureClearsFirstFailure() {
        val failing = HealthPolicy.next(null, fail("HTTP 404"), t0)
        val ok = HealthPolicy.next(failing, ProbeResult.Ok(), t0 + min)
        val again = HealthPolicy.next(ok, fail("HTTP 404"), t0 + 2 * min)
        assertEquals(HealthStatus.FAILING, again.status) // counting restarted
        assertEquals(t0 + 2 * min, again.firstFailureAt)
    }

    @Test
    fun unverifiedIsNotAFailureAndKeepsLastOk() {
        val ok = HealthPolicy.next(null, ProbeResult.Ok(), t0)
        val unverified = HealthPolicy.next(ok, ProbeResult.Unverified("expiring url"), t0 + min)
        assertEquals(HealthStatus.UNVERIFIED, unverified.status)
        assertEquals(0, unverified.failures)
        assertEquals(t0, unverified.lastOkAt)
    }

    @Test
    fun badHttpStatusFromPlaybackIsNotHardBecauseItCoversTemporaryErrors() {
        assertFalse(HealthPolicy.isHard("ERROR_CODE_IO_BAD_HTTP_STATUS"))
        assertTrue(HealthPolicy.isHard("HTTP 404"))
        assertTrue(HealthPolicy.isHard("not m3u8"))
    }

    @Test
    fun stalenessDependsOnStatus() {
        val ok = HealthPolicy.next(null, ProbeResult.Ok(), t0)
        assertFalse(HealthPolicy.isStale(ok, t0 + 60 * min))
        assertTrue(HealthPolicy.isStale(ok, t0 + 25 * 60 * min))

        val failing = HealthPolicy.next(null, fail("timeout"), t0)
        assertFalse(HealthPolicy.isStale(failing, t0 + 5 * min))
        assertTrue(HealthPolicy.isStale(failing, t0 + 11 * min))

        assertTrue(HealthPolicy.isStale(null, t0))
    }

    @Test
    fun channelIsDeadOnlyWhenEveryUrlIsDead() {
        val channel = Channel(
            id = "c", name = "C", streamUrl = "https://a", logoUrl = null, groupTitle = null,
            tvgId = "c", language = ChannelLanguage.UNKNOWN, backupUrls = listOf("https://b"),
        )
        fun dead() = HealthPolicy.next(HealthPolicy.next(null, fail("HTTP 404"), t0), fail("HTTP 404"), t0 + min)
        val ok = HealthPolicy.next(null, ProbeResult.Ok(), t0)

        assertEquals(HealthStatus.DEAD, HealthSummary.of(channel, mapOf("https://a" to dead(), "https://b" to dead())))
        assertEquals(HealthStatus.OK, HealthSummary.of(channel, mapOf("https://a" to dead(), "https://b" to ok)))
        assertEquals(HealthStatus.UNKNOWN, HealthSummary.of(channel, emptyMap()))
    }

    @Test
    fun orderUrlsPutsHealthyFirstAndDeadLast() {
        val ok = HealthPolicy.next(null, ProbeResult.Ok(), t0)
        val dead = HealthPolicy.next(HealthPolicy.next(null, fail("HTTP 404"), t0), fail("HTTP 404"), t0 + min)
        val health = mapOf("a" to dead, "b" to ok)
        assertEquals(listOf("b", "c", "a"), HealthSummary.orderUrls(listOf("a", "b", "c"), health))
    }
}
