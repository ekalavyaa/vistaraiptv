package com.vistara.iptv.playlist

import com.vistara.iptv.model.Channel
import com.vistara.iptv.model.ChannelLanguage

/**
 * Merges entries that share a tvg-id (ignoring an "@SD" / "@HD" style suffix) into
 * one channel with backup URLs. Entries without a tvg-id are never merged: matching
 * on names alone could point a favorite at the wrong channel.
 */
object ChannelMerger {

    fun merge(channels: List<Channel>): List<Channel> {
        val merged = ArrayList<Channel>(channels.size)
        val indexByBase = HashMap<String, Int>()

        for (channel in channels) {
            val base = baseId(channel.tvgId)
            if (base == null) {
                merged += channel
                continue
            }

            val index = indexByBase[base]
            if (index == null) {
                indexByBase[base] = merged.size
                merged += channel
                continue
            }

            val primary = merged[index]
            val known = primary.allUrls
            val isNewUrl = channel.streamUrl !in known
            merged[index] = primary.copy(
                backupUrls = if (isNewUrl) primary.backupUrls + channel.streamUrl else primary.backupUrls,
                // A backup stream keeps the headers it needs, separate from the primary's.
                headersByUrl = if (isNewUrl) primary.headersByUrl + channel.headersByUrl else primary.headersByUrl,
                logoUrl = primary.logoUrl ?: channel.logoUrl,
                groupTitle = primary.groupTitle ?: channel.groupTitle,
                language = if (primary.language == ChannelLanguage.UNKNOWN) channel.language else primary.language,
            )
        }
        return merged
    }

    private fun baseId(tvgId: String?): String? =
        tvgId?.substringBefore('@')?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()
}
