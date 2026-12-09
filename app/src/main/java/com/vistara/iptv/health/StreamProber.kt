package com.vistara.iptv.health

import com.vistara.iptv.net.StreamHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One-shot network probe of a single stream URL. */
class StreamProber(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build(),
) {

    suspend fun probe(url: String, headers: Map<String, String> = emptyMap()): ProbeResult = withContext(Dispatchers.IO) {
        val lower = url.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return@withContext ProbeResult.Unverified("not http")
        }
        // Tokenised URLs expire, so a later probe would wrongly report them dead.
        if ("token=" in lower || "expires=" in lower || "exp=" in lower) {
            return@withContext ProbeResult.Unverified("expiring url")
        }

        val request = try {
            Request.Builder()
                .url(url)
                .header("User-Agent", StreamHttp.USER_AGENT)
                .apply { headers.forEach { (name, value) -> header(name, value) } } // same headers the player sends
                .header("Range", "bytes=0-65535")
                .build()
        } catch (e: IllegalArgumentException) {
            return@withContext ProbeResult.Failed("bad url")
        }

        val started = System.nanoTime()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use ProbeResult.Failed("HTTP ${response.code}")
                val latency = ((System.nanoTime() - started) / 1_000_000).toInt()

                val contentType = response.header("Content-Type").orEmpty().lowercase()
                val path = url.substringBefore('?').lowercase()
                val looksHls = path.endsWith(".m3u8") || "mpegurl" in contentType

                if (!looksHls) {
                    return@use if ("text/html" in contentType) {
                        ProbeResult.Failed("html page")
                    } else {
                        // TS, MP4 and other direct streams: connecting is all we can check cheaply.
                        ProbeResult.Unverified("direct stream")
                    }
                }

                val source = response.body?.source() ?: return@use ProbeResult.Failed("empty playlist")
                source.request(PROBE_BYTES)
                val size = minOf(source.buffer.size, PROBE_BYTES)
                val text = source.buffer.readUtf8(size)
                when (val result = HlsProbeParser.classify(text)) {
                    is ProbeResult.Ok -> ProbeResult.Ok(latency)
                    else -> result
                }
            }
        } catch (e: IOException) {
            ProbeResult.Failed(e.javaClass.simpleName)
        }
    }

    private companion object {
        const val PROBE_BYTES = 65_536L
    }
}
