package com.vistara.iptv.playlist

import com.vistara.iptv.health.ChannelHealth
import com.vistara.iptv.health.HealthStatus
import com.vistara.iptv.health.HealthSummary
import com.vistara.iptv.model.Channel

enum class HomeTab(val label: String) {
    ALL("All"),
    FAVORITES("Favorites"),
}

/** Pure Kotlin search, tab and health filtering, unit-testable on the JVM. */
object ChannelFilter {

    private val whitespace = Regex("\\s+")

    /**
     * Every word in [query] must appear in the channel name or group title
     * (case-insensitive, any order). Blank query matches everything.
     * With [HomeTab.FAVORITES], only channels whose favoriteKey is in [favorites];
     * dead favorites stay visible there so they are never silently removed.
     * On [HomeTab.ALL], channels whose every stream is DEAD are hidden unless [showBroken].
     */
    fun apply(
        channels: List<Channel>,
        query: String,
        tab: HomeTab = HomeTab.ALL,
        favorites: Set<String> = emptySet(),
        health: Map<String, ChannelHealth> = emptyMap(),
        showBroken: Boolean = true,
    ): List<Channel> {
        val tokens = query.trim().lowercase().split(whitespace).filter { it.isNotEmpty() }
        val hideBroken = tab == HomeTab.ALL && !showBroken && health.isNotEmpty()
        if (tokens.isEmpty() && tab == HomeTab.ALL && !hideBroken) return channels

        return channels.filter { channel ->
            matchesTab(channel, tab, favorites) &&
                (!hideBroken || HealthSummary.of(channel, health) != HealthStatus.DEAD) &&
                tokens.all { token ->
                    channel.name.contains(token, ignoreCase = true) ||
                        channel.groupTitle?.contains(token, ignoreCase = true) == true
                }
        }
    }

    private fun matchesTab(channel: Channel, tab: HomeTab, favorites: Set<String>): Boolean = when (tab) {
        HomeTab.ALL -> true
        HomeTab.FAVORITES -> channel.favoriteKey in favorites
    }

    fun countFavorites(channels: List<Channel>, favorites: Set<String>): Int =
        if (favorites.isEmpty()) 0 else channels.count { it.favoriteKey in favorites }

    fun countBroken(channels: List<Channel>, health: Map<String, ChannelHealth>): Int =
        if (health.isEmpty()) 0 else channels.count { HealthSummary.of(it, health) == HealthStatus.DEAD }
}
