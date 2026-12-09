package com.vistara.iptv.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshPolicyTest {

    private val hour = 3_600_000L
    private val min = 60_000L
    private val now = 100 * hour

    private fun should(
        checkedAt: Long?,
        refreshing: Boolean = false,
        playing: Boolean = false,
        lastFailureAt: Long? = null,
    ) = RefreshPolicy.shouldAutoRefresh(checkedAt, now, refreshing, playing, lastFailureAt)

    @Test
    fun freshCopyIsLeftAlone() {
        assertFalse(should(checkedAt = now - 5 * hour))
    }

    @Test
    fun staleCopyRefreshesAtSixHours() {
        assertFalse(should(checkedAt = now - 6 * hour + 1))
        assertTrue(should(checkedAt = now - 6 * hour))
        assertTrue(should(checkedAt = now - 20 * hour))
    }

    @Test
    fun neverCheckedRefreshes() {
        assertTrue(should(checkedAt = null))
    }

    @Test
    fun neverRefreshesWhileAlreadyRefreshingOrWatching() {
        assertFalse(should(checkedAt = null, refreshing = true))
        assertFalse(should(checkedAt = now - 20 * hour, playing = true))
    }

    @Test
    fun recentFailurePausesRetries() {
        assertFalse(should(checkedAt = now - 20 * hour, lastFailureAt = now - 2 * min))
        assertTrue(should(checkedAt = now - 20 * hour, lastFailureAt = now - 5 * min))
    }

    @Test
    fun clockSetBackwardsCountsAsStaleNotFreshForever() {
        assertTrue(should(checkedAt = now + 10 * hour))
        // A failure timestamp in the future must not block retries forever either.
        assertTrue(should(checkedAt = now - 20 * hour, lastFailureAt = now + 10 * hour))
    }

    @Test
    fun ageLabels() {
        assertEquals("Not updated yet", RefreshPolicy.describeAge(null, now))
        assertEquals("Updated just now", RefreshPolicy.describeAge(now - 30_000, now))
        assertEquals("Updated 1 min ago", RefreshPolicy.describeAge(now - 90_000, now))
        assertEquals("Updated 59 min ago", RefreshPolicy.describeAge(now - 59 * min, now))
        assertEquals("Updated 1 h ago", RefreshPolicy.describeAge(now - 61 * min, now))
        assertEquals("Updated 23 h ago", RefreshPolicy.describeAge(now - 23 * hour - 30 * min, now))
        assertEquals("Updated 2 d ago", RefreshPolicy.describeAge(now - 50 * hour, now))
        assertEquals("Updated recently", RefreshPolicy.describeAge(now + hour, now))
    }

    @Test
    fun metaRoundTrips() {
        val meta = SourceMeta(etag = "\"abc\"", lastModified = "Wed, 09 Dec 2026 00:11:48 GMT", checkedAt = 12345L)
        assertEquals(meta, MetaCodec.decode(MetaCodec.encode(meta)))
    }

    @Test
    fun metaWithMissingValidatorsRoundTrips() {
        val meta = SourceMeta(etag = null, lastModified = null, checkedAt = 7L)
        assertEquals(meta, MetaCodec.decode(MetaCodec.encode(meta)))
    }

    @Test
    fun corruptMetaIsNullNotACrash() {
        assertNull(MetaCodec.decode(null))
        assertNull(MetaCodec.decode(""))
        assertNull(MetaCodec.decode("{not json"))
        assertNull(MetaCodec.decode("{\"etag\":\"x\"}")) // no checkedAt
        assertNotNull(MetaCodec.decode("{\"checkedAt\":5}"))
    }
}
