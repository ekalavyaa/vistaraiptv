package com.vistara.iptv.playlist

import com.vistara.iptv.model.ChannelLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3UParserTest {

    private val sample = """
        #EXTM3U
        #EXTINF:-1 tvg-id="Asianet.in" tvg-name="Asianet" tvg-logo="https://x/logo.png" tvg-language="Malayalam" group-title="Entertainment",Asianet
        https://example.com/asianet/index.m3u8
        #EXTINF:-1 tvg-id="BBC.uk" group-title="News",BBC World News, HD
        http://example.com/bbc.m3u8
        #EXTINF:-1 tvg-id="" tvg-logo="" group-title="",Plain Channel
        https://example.com/plain.m3u8
        #EXTINF:-1 group-title="Malayalam",Kairali TV
        #EXTVLCOPT:http-user-agent=Foo
        https://example.com/kairali.m3u8
        #EXTINF:-1 tvg-language="Hindi",Star Plus
        https://example.com/star.m3u8
        #EXTINF:-1,No URL follows
        #EXTINF:-1,Bad URL
        not-a-url
        #EXTINF:-1,
        https://example.com/noname.m3u8
    """.trimIndent()

    @Test
    fun parsesValidEntriesAndSkipsMalformed() {
        val channels = M3UParser.parse(sample)
        assertEquals(
            listOf("Asianet", "BBC World News, HD", "Plain Channel", "Kairali TV", "Star Plus"),
            channels.map { it.name },
        )
    }

    @Test
    fun readsAttributes() {
        val asianet = M3UParser.parse(sample).first()
        assertEquals("Asianet.in", asianet.tvgId)
        assertEquals("https://x/logo.png", asianet.logoUrl)
        assertEquals("Entertainment", asianet.groupTitle)
        assertEquals("https://example.com/asianet/index.m3u8", asianet.streamUrl)
    }

    @Test
    fun keepsCommaInDisplayName() {
        val bbc = M3UParser.parse(sample)[1]
        assertEquals("BBC World News, HD", bbc.name)
    }

    @Test
    fun blankAttributesBecomeNull() {
        val plain = M3UParser.parse(sample)[2]
        assertNull(plain.tvgId)
        assertNull(plain.logoUrl)
        assertNull(plain.groupTitle)
    }

    @Test
    fun handlesCrlfAndBom() {
        val crlf = "﻿#EXTM3U\r\n#EXTINF:-1,One\r\nhttps://a/b.m3u8\r\n"
        val channels = M3UParser.parse(crlf)
        assertEquals(1, channels.size)
        assertEquals("One", channels[0].name)
    }

    @Test
    fun classifiesLanguage() {
        val byName = M3UParser.parse(sample).associate { it.name to it.language }
        assertEquals(ChannelLanguage.MALAYALAM, byName["Asianet"])
        assertEquals(ChannelLanguage.MALAYALAM, byName["Kairali TV"]) // from group-title
        assertEquals(ChannelLanguage.OTHER, byName["Star Plus"])
        assertEquals(ChannelLanguage.UNKNOWN, byName["Plain Channel"])
    }

    @Test
    fun doesNotGuessFromShortTokens() {
        // "ML" / "EN" inside names must not count as language evidence.
        val text = "#EXTM3U\n#EXTINF:-1,EN Sports ML\nhttps://a/b.m3u8\n"
        assertEquals(ChannelLanguage.UNKNOWN, M3UParser.parse(text).single().language)
    }

    @Test
    fun emptyInputGivesNoChannels() {
        assertTrue(M3UParser.parse("").isEmpty())
        assertTrue(M3UParser.parse("#EXTM3U\n").isEmpty())
    }
}
