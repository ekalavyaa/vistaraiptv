package com.vistara.iptv.model

enum class ChannelLanguage {
    MALAYALAM,
    ENGLISH,
    OTHER,
    UNKNOWN,
}

/** A stream URL plus the HTTP headers it needs (Referer, User-Agent). */
data class StreamTarget(val url: String, val headers: Map<String, String> = emptyMap())

data class Channel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val logoUrl: String?,
    val groupTitle: String?,
    val tvgId: String?,
    val language: ChannelLanguage,
    /** Alternative streams for the same channel, tried in order if [streamUrl] fails. */
    val backupUrls: List<String> = emptyList(),
    /** Headers per stream URL. Only URLs that need headers have an entry. */
    val headersByUrl: Map<String, Map<String, String>> = emptyMap(),
) {
    /**
     * Identity used for favorites. [id] falls back to a list-position hash that
     * changes between refreshes, so use tvg-id when present, else the stream URL.
     */
    val favoriteKey: String get() = tvgId ?: streamUrl

    val allUrls: List<String> get() = listOf(streamUrl) + backupUrls

    fun headersFor(url: String): Map<String, String> = headersByUrl[url].orEmpty()

    val targets: List<StreamTarget> get() = allUrls.map { StreamTarget(it, headersFor(it)) }
}
