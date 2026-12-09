package com.vistara.iptv.playlist

import com.vistara.iptv.model.Channel

/** Decides which streams count as secure, and trims channels down to them. Pure Kotlin. */
object SecurityPolicy {

    /** Only https is encrypted. Plain http, rtmp, rtsp and udp are all readable on the network. */
    fun isSecure(url: String): Boolean = url.startsWith("https://", ignoreCase = true)

    /**
     * Keeps only the https streams of each channel. A channel left with none disappears. If the
     * main stream is insecure but a backup is https, the backup becomes the main stream.
     *
     * Favorites keep working: a channel's favorite key is its tvg-id, or its stream URL when it has
     * none. Only channels with a tvg-id are ever merged with backups, so a channel without one is
     * either untouched or removed, never re-pointed.
     */
    fun secureOnly(channels: List<Channel>): List<Channel> = channels.mapNotNull { channel ->
        val urls = channel.allUrls.filter(::isSecure)
        when {
            urls.isEmpty() -> null
            urls.size == channel.allUrls.size -> channel
            else -> channel.copy(
                streamUrl = urls.first(),
                backupUrls = urls.drop(1),
                headersByUrl = channel.headersByUrl.filterKeys { it in urls },
            )
        }
    }

    /** Channels that [secureOnly] would remove entirely. */
    fun countHidden(channels: List<Channel>): Int =
        channels.count { channel -> channel.allUrls.none(::isSecure) }
}
