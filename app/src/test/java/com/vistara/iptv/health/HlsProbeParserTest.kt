package com.vistara.iptv.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsProbeParserTest {

    @Test
    fun masterPlaylistIsOk() {
        val body = "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=800000\nlow/index.m3u8\n"
        assertTrue(HlsProbeParser.classify(body) is ProbeResult.Ok)
    }

    @Test
    fun livemediaPlaylistIsOk() {
        val body = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6.0,\nseg1.ts\n"
        assertTrue(HlsProbeParser.classify(body) is ProbeResult.Ok)
    }

    @Test
    fun htmlPageIsFailed() {
        assertEquals(ProbeResult.Failed("not m3u8"), HlsProbeParser.classify("<html><body>Blocked</body></html>"))
    }

    @Test
    fun endedPlaylistIsUnverifiedNotFailed() {
        val body = "#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6.0,\nseg1.ts\n#EXT-X-ENDLIST\n"
        assertTrue(HlsProbeParser.classify(body) is ProbeResult.Unverified)
    }

    @Test
    fun headerOnlyPlaylistIsEmpty() {
        assertEquals(ProbeResult.Failed("empty playlist"), HlsProbeParser.classify("#EXTM3U\n"))
    }

    @Test
    fun leadingBomAndWhitespaceAreIgnored() {
        val body = "﻿\n  #EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nx.m3u8"
        assertTrue(HlsProbeParser.classify(body) is ProbeResult.Ok)
    }
}
