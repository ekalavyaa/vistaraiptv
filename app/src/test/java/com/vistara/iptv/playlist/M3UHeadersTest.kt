package com.vistara.iptv.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3UHeadersTest {

    @Test
    fun readsRefererAndUserAgentFromExtvlcopt() {
        val text = """
            #EXTM3U
            #EXTINF:-1 tvg-id="A.in" group-title="Sports",Channel A
            #EXTVLCOPT:http-referrer=https://example.com/live
            #EXTVLCOPT:http-user-agent=MyAgent/1.0
            https://cdn.example.com/a.m3u8
        """.trimIndent()
        val ch = M3UParser.parse(text).single()
        assertEquals(
            mapOf("Referer" to "https://example.com/live", "User-Agent" to "MyAgent/1.0"),
            ch.headersFor("https://cdn.example.com/a.m3u8"),
        )
    }

    @Test
    fun readsHeadersFromExtinfAttributes() {
        val text = """
            #EXTM3U
            #EXTINF:-1 http-referrer="https://iblups.com/" http-user-agent="Agent X" group-title="Sports",B
            https://cdn.example.com/b.m3u8
        """.trimIndent()
        val headers = M3UParser.parse(text).single().headersFor("https://cdn.example.com/b.m3u8")
        assertEquals("https://iblups.com/", headers["Referer"])
        assertEquals("Agent X", headers["User-Agent"])
    }

    @Test
    fun optionLinesOverrideAttributes() {
        val text = """
            #EXTM3U
            #EXTINF:-1 http-referrer="https://old.example/",C
            #EXTVLCOPT:http-referrer=https://new.example/
            https://cdn.example.com/c.m3u8
        """.trimIndent()
        assertEquals("https://new.example/", M3UParser.parse(text).single().headersFor("https://cdn.example.com/c.m3u8")["Referer"])
    }

    @Test
    fun headersDoNotLeakToTheNextChannel() {
        val text = """
            #EXTM3U
            #EXTINF:-1,First
            #EXTVLCOPT:http-referrer=https://only-first.example/
            https://cdn.example.com/1.m3u8
            #EXTINF:-1,Second
            https://cdn.example.com/2.m3u8
        """.trimIndent()
        val (first, second) = M3UParser.parse(text)
        assertTrue(first.headersFor(first.streamUrl).isNotEmpty())
        assertTrue(second.headersFor(second.streamUrl).isEmpty())
    }

    @Test
    fun headersFromAnOrphanOptionAreDroppedWithTheBrokenEntry() {
        val text = """
            #EXTM3U
            #EXTINF:-1,Broken (no url)
            #EXTVLCOPT:http-referrer=https://leaky.example/
            #EXTINF:-1,Good
            https://cdn.example.com/g.m3u8
        """.trimIndent()
        val good = M3UParser.parse(text).single()
        assertEquals("Good", good.name)
        assertTrue(good.headersFor(good.streamUrl).isEmpty())
    }

    @Test
    fun invalidHeaderValuesAreDroppedNotFatal() {
        val text = "#EXTM3U\n#EXTINF:-1,D\n#EXTVLCOPT:http-user-agent=Agent éè\nhttps://cdn.example.com/d.m3u8\n"
        val ch = M3UParser.parse(text).single()
        assertEquals("D", ch.name)
        assertTrue(ch.headersFor(ch.streamUrl).isEmpty())
    }

    @Test
    fun unrelatedVlcOptionsAreIgnored() {
        val text = "#EXTM3U\n#EXTINF:-1,E\n#EXTVLCOPT:network-caching=1000\nhttps://cdn.example.com/e.m3u8\n"
        val ch = M3UParser.parse(text).single()
        assertTrue(ch.headersFor(ch.streamUrl).isEmpty())
    }

    @Test
    fun mergedBackupKeepsItsOwnHeaders() {
        val text = """
            #EXTM3U
            #EXTINF:-1 tvg-id="X.in",X
            https://a.example.com/x.m3u8
            #EXTINF:-1 tvg-id="X.in",X backup
            #EXTVLCOPT:http-referrer=https://b.example.com/
            https://b.example.com/x.m3u8
        """.trimIndent()
        val merged = ChannelMerger.merge(M3UParser.parse(text)).single()
        assertEquals(2, merged.allUrls.size)
        assertTrue(merged.headersFor("https://a.example.com/x.m3u8").isEmpty())
        assertEquals("https://b.example.com/", merged.headersFor("https://b.example.com/x.m3u8")["Referer"])
        assertEquals("https://b.example.com/x.m3u8", merged.targets[1].url)
        assertEquals("https://b.example.com/", merged.targets[1].headers["Referer"])
    }
}
