package com.vistara.iptv.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ListFocusTest {
    private val keys = listOf("a", "b", "c")

    @Test fun emptyListHasNoTarget() = assertNull(ListFocus.targetIndex(emptyList(), "a"))
    @Test fun noRestoreKeyFocusesFirst() = assertEquals(0, ListFocus.targetIndex(keys, null))
    @Test fun restoreKeyFocusesThatCard() = assertEquals(2, ListFocus.targetIndex(keys, "c"))
    @Test fun missingRestoreKeyFallsBackToFirst() = assertEquals(0, ListFocus.targetIndex(keys, "zzz"))
}
