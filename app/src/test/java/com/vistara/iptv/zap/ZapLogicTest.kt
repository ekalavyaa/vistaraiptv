package com.vistara.iptv.zap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZapLogicTest {

    private val keys = listOf("a", "b", "c", "d")

    private fun next(current: String, skip: Set<String> = emptySet(), list: List<String> = keys) =
        ZapLogic.target(list, current, ZapDirection.NEXT) { it in skip }

    private fun prev(current: String, skip: Set<String> = emptySet(), list: List<String> = keys) =
        ZapLogic.target(list, current, ZapDirection.PREVIOUS) { it in skip }

    @Test
    fun nextAndPreviousMoveOneStep() {
        assertEquals("c", next("b"))
        assertEquals("a", prev("b"))
    }

    @Test
    fun wrapsAtBothEnds() {
        assertEquals("a", next("d"))
        assertEquals("d", prev("a"))
    }

    @Test
    fun deadChannelsArePassedOver() {
        assertEquals("d", next("b", skip = setOf("c")))
        assertEquals("a", prev("c", skip = setOf("b")))
    }

    @Test
    fun skippingWrapsAroundTheEnd() {
        assertEquals("a", next("c", skip = setOf("d")))
        assertEquals("d", prev("b", skip = setOf("a")))
    }

    @Test
    fun noWhereToGoWhenEveryOtherChannelIsSkipped() {
        assertNull(next("a", skip = setOf("b", "c", "d")))
        assertNull(prev("a", skip = setOf("b", "c", "d")))
    }

    @Test
    fun currentChannelIsNeverReturnedEvenIfItWouldPassTheSkipTest() {
        assertEquals("b", next("a", skip = setOf("c", "d")))
        assertNull(ZapLogic.target(listOf("a"), "a", ZapDirection.NEXT))
    }

    @Test
    fun aSkippedCurrentChannelDoesNotBreakAnything() {
        // The channel being watched may itself be dead (it failed): still zap away from it.
        assertEquals("b", next("a", skip = setOf("a")))
    }

    @Test
    fun emptyListHasNoTarget() {
        assertNull(next("a", list = emptyList()))
        assertNull(prev("a", list = emptyList()))
    }

    @Test
    fun missingCurrentChannelStartsAtTheEdges() {
        assertEquals("a", next("zzz"))
        assertEquals("d", prev("zzz"))
    }

    @Test
    fun missingCurrentStillHonoursSkips() {
        assertEquals("b", next("zzz", skip = setOf("a")))
        assertEquals("c", prev("zzz", skip = setOf("d")))
    }

    @Test
    fun twoChannelsToggleBetweenThem() {
        val two = listOf("x", "y")
        assertEquals("y", next("x", list = two))
        assertEquals("x", next("y", list = two))
        assertEquals("y", prev("x", list = two))
    }

    // ---- last channel recall ----

    private val tracker get() = RecallTracker<String> { it }

    @Test
    fun nothingToRecallAtFirst() {
        val t = tracker
        assertFalse(t.canRecall)
        t.played("a")
        assertFalse(t.canRecall)
        assertNull(t.recall())
    }

    @Test
    fun recallReturnsThePreviousChannel() {
        val t = tracker
        t.played("a"); t.played("b"); t.played("c")
        assertTrue(t.canRecall)
        assertEquals("b", t.recall())
    }

    @Test
    fun recallingTwiceSwapsBack() {
        val t = tracker
        t.played("a"); t.played("b")
        val back = t.recall()!!
        t.played(back)
        assertEquals("b", t.recall())
        t.played(t.recall()!!)
        assertEquals("a", t.recall())
    }

    @Test
    fun replayingTheSameChannelKeepsHistory() {
        val t = tracker
        t.played("a"); t.played("b"); t.played("b")
        assertEquals("a", t.recall())
    }

    @Test
    fun trackerComparesByKeyNotByObject() {
        data class Ch(val key: String, val rev: Int)
        val t = RecallTracker<Ch> { it.key }
        t.played(Ch("a", 1)); t.played(Ch("b", 1)); t.played(Ch("b", 2)) // same channel, refreshed object
        assertEquals("a", t.recall()?.key)
    }
}
