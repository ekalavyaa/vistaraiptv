package com.vistara.iptv.ui

import androidx.compose.runtime.Immutable
import com.vistara.iptv.health.HealthStatus
import com.vistara.iptv.model.Channel

/**
 * What one card needs, already computed. Cards compare this by value, so a health update that
 * does not change a card's own status or favorite flag does not redraw it.
 */
@Immutable
data class ChannelRow(
    val channel: Channel,
    val status: HealthStatus,
    val isFavorite: Boolean,
) {
    /** Stable across refreshes, unlike list position. */
    val key: String get() = channel.id + "|" + channel.streamUrl
}
