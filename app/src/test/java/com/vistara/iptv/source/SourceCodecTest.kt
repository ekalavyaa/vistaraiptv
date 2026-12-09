package com.vistara.iptv.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceCodecTest {

    private val custom = Source("c1", "My list", "https://example.com/a.m3u", builtIn = false)

    @Test
    fun roundTrip() {
        assertEquals(listOf(custom), SourceCodec.decode(SourceCodec.encode(listOf(custom))))
    }

    @Test
    fun builtInsAreNeverPersisted() {
        assertEquals("", SourceCodec.encode(Sources.builtIn))
    }

    @Test
    fun badLinesAreSkipped() {
        val text = "garbage\nc1\tOne\thttps://a/1.m3u\n\t\t\nc2\tTwo"
        assertEquals(listOf("c1"), SourceCodec.decode(text).map { it.id })
    }

    @Test
    fun nullOrBlankGivesEmpty() {
        assertTrue(SourceCodec.decode(null).isEmpty())
        assertTrue(SourceCodec.decode("  \n").isEmpty())
    }

    @Test
    fun tabsAndNewlinesInNamesCannotCorruptTheFile() {
        val tricky = custom.copy(name = "a\tb\nc")
        val decoded = SourceCodec.decode(SourceCodec.encode(listOf(tricky)))
        assertEquals(1, decoded.size)
        assertEquals("a b c", decoded[0].name)
    }

    @Test
    fun duplicateIdsKeepFirst() {
        val text = "c1\tOne\thttps://a/1.m3u\nc1\tTwo\thttps://a/2.m3u"
        assertEquals("One", SourceCodec.decode(text).single().name)
    }
}
