package com.vistara.iptv.health

/** Classifies the body of an `.m3u8` response. Pure Kotlin, no network. */
object HlsProbeParser {

    fun classify(body: String): ProbeResult {
        val text = body.trimStart('﻿', ' ', '\n', '\r', '\t')
        return when {
            !text.startsWith("#EXTM3U") -> ProbeResult.Failed("not m3u8")
            // Master playlist: lists variants.
            "#EXT-X-STREAM-INF" in text -> ProbeResult.Ok()
            // Ended playlist is not a live channel, but may still be playable: do not hide it.
            "#EXT-X-ENDLIST" in text -> ProbeResult.Unverified("not live")
            "#EXTINF" in text || "#EXT-X-TARGETDURATION" in text -> ProbeResult.Ok()
            else -> ProbeResult.Failed("empty playlist")
        }
    }
}
