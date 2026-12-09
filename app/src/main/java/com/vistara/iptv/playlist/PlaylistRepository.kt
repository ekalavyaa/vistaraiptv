package com.vistara.iptv.playlist

import com.vistara.iptv.model.Channel
import com.vistara.iptv.model.ChannelLanguage
import com.vistara.iptv.net.StreamHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** [checkedAt] is when the copy was last confirmed current, not when the file was written. */
data class CachedPlaylist(val channels: List<Channel>, val checkedAt: Long)

sealed interface FetchResult {
    val checkedAt: Long

    /** New data was downloaded, parsed and saved. */
    data class Updated(val channels: List<Channel>, override val checkedAt: Long) : FetchResult

    /** The server confirmed the saved copy is still current; nothing was downloaded. */
    data class NotModified(override val checkedAt: Long) : FetchResult
}

class PlaylistRepository(
    private val dir: File,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private fun safeId(sourceId: String) = sourceId.filter { it.isLetterOrDigit() || it == '-' }

    /** One cache file per source, so switching sources never overwrites another's copy. */
    private fun cacheFile(sourceId: String) = File(dir, "playlist_${safeId(sourceId)}.m3u")

    private fun metaFile(sourceId: String) = File(dir, "playlist_${safeId(sourceId)}.meta.json")

    private fun readMeta(sourceId: String): SourceMeta? =
        try {
            metaFile(sourceId).takeIf { it.exists() }?.readText()?.let(MetaCodec::decode)
        } catch (e: IOException) {
            null
        }

    /** Removes a custom source's saved copy. */
    fun deleteCache(sourceId: String) {
        cacheFile(sourceId).delete()
        metaFile(sourceId).delete()
    }

    /**
     * The last good playlist for [sourceId], or null if there is none. An unreadable copy is
     * deleted, so a later fetch starts clean instead of asking the server "has this changed?"
     * about a file we cannot use.
     */
    suspend fun loadCached(sourceId: String): CachedPlaylist? = withContext(Dispatchers.Default) {
        val file = cacheFile(sourceId)
        if (!file.exists()) return@withContext null
        val channels = try {
            process(file.readText())
        } catch (e: Exception) {
            emptyList()
        }
        if (channels.isEmpty()) {
            deleteCache(sourceId)
            return@withContext null
        }
        CachedPlaylist(channels, readMeta(sourceId)?.checkedAt ?: file.lastModified())
    }

    /**
     * Checks the source and downloads it only if it changed. The saved validators (ETag and
     * Last-Modified) are sent back so an unchanged file costs a few hundred bytes.
     *
     * The saved copy is replaced only after the new playlist parsed to at least one channel,
     * so a failed refresh never erases a good copy.
     */
    suspend fun fetch(sourceId: String, url: String): FetchResult = withContext(Dispatchers.IO) {
        val file = cacheFile(sourceId)
        // Only ask "has it changed?" when we hold a copy to fall back on.
        val saved = if (file.exists() && file.length() > 0) readMeta(sourceId) else null

        val request = try {
            Request.Builder()
                .url(url)
                .header("User-Agent", StreamHttp.USER_AGENT)
                .apply {
                    saved?.etag?.let { header("If-None-Match", it) }
                    saved?.lastModified?.let { header("If-Modified-Since", it) }
                }
                .build()
        } catch (e: IllegalArgumentException) {
            throw IOException("Invalid playlist URL")
        }

        client.newCall(request).execute().use { response ->
            if (response.code == 304) {
                // A 304 to a request that carried no validators is a misbehaving server.
                if (saved == null) throw IOException("HTTP 304")
                val now = clock()
                writeMeta(sourceId, saved.copy(checkedAt = now))
                return@use FetchResult.NotModified(now)
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")

            val body = response.body?.string() ?: throw IOException("Empty response")
            if (!body.trimStart('﻿', ' ', '\n', '\r', '\t').startsWith("#EXTM3U")) {
                throw IOException("Not an M3U playlist")
            }
            val channels = process(body)
            if (channels.isEmpty()) throw IOException("Playlist has no channels")

            // File first, validators second. If we die in between, the next check just downloads
            // again. The reverse order could pair a new ETag with an old file, and the server
            // would then answer "not modified" for a stale copy forever.
            writeFile(file, body)
            val now = clock()
            writeMeta(sourceId, SourceMeta(response.header("ETag"), response.header("Last-Modified"), now))
            FetchResult.Updated(channels, now)
        }
    }

    private fun process(text: String): List<Channel> {
        val parsed = M3UParser.parse(text).distinctBy { it.id to it.streamUrl }
        return ChannelMerger.merge(parsed).sortedWith(
            compareBy<Channel> { languageRank(it.language) }.thenBy { it.name.lowercase() },
        )
    }

    private fun writeMeta(sourceId: String, meta: SourceMeta) = writeFile(metaFile(sourceId), MetaCodec.encode(meta))

    private fun writeFile(target: File, text: String) {
        try {
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(target)) {
                target.writeText(text)
                tmp.delete()
            }
        } catch (e: IOException) {
            // Saving is best-effort; the freshly fetched list is still returned.
        }
    }

    private fun languageRank(language: ChannelLanguage) = when (language) {
        // Malayalam first, then English: the app's language priority.
        ChannelLanguage.MALAYALAM -> 0
        ChannelLanguage.ENGLISH -> 1
        ChannelLanguage.OTHER -> 2
        ChannelLanguage.UNKNOWN -> 3
    }
}
