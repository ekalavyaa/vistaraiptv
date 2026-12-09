package com.vistara.iptv.playlist

import com.vistara.iptv.health.HealthPolicy
import com.vistara.iptv.health.ProbeResult
import com.vistara.iptv.model.Channel
import com.vistara.iptv.model.ChannelLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelFilterTest {

    private fun ch(name: String, group: String? = null, tvgId: String? = null) = Channel(
        id = name, name = name, streamUrl = "https://x/$name.m3u8",
        logoUrl = null, groupTitle = group, tvgId = tvgId, language = ChannelLanguage.UNKNOWN,
    )

    private val channels = listOf(
        ch("Asianet News", "News", tvgId = "asianet.in"),
        ch("Kairali TV", "Entertainment"),
        ch("BBC World News", "News", tvgId = "bbc.uk"),
    )

    @Test
    fun blankQueryReturnsEverything() {
        assertEquals(channels, ChannelFilter.apply(channels, "  "))
    }

    @Test
    fun searchIsCaseInsensitiveOnName() {
        assertEquals(listOf("Kairali TV"), ChannelFilter.apply(channels, "kairali").map { it.name })
    }

    @Test
    fun allWordsMustMatchInAnyOrder() {
        assertEquals(listOf("BBC World News"), ChannelFilter.apply(channels, "news world").map { it.name })
    }

    @Test
    fun searchAlsoMatchesGroupTitle() {
        assertEquals(listOf("Kairali TV"), ChannelFilter.apply(channels, "entertainment").map { it.name })
    }

    @Test
    fun noMatchGivesEmptyList() {
        assertEquals(emptyList<Channel>(), ChannelFilter.apply(channels, "zzz"))
    }

    @Test
    fun favoritesTabShowsOnlyFavorites() {
        val favorites = setOf("asianet.in", "https://x/Kairali TV.m3u8") // tvgId, or URL when no tvgId
        val result = ChannelFilter.apply(channels, "", HomeTab.FAVORITES, favorites)
        assertEquals(listOf("Asianet News", "Kairali TV"), result.map { it.name })
    }

    @Test
    fun favoritesTabCombinesWithSearch() {
        val favorites = setOf("asianet.in", "bbc.uk")
        val result = ChannelFilter.apply(channels, "bbc", HomeTab.FAVORITES, favorites)
        assertEquals(listOf("BBC World News"), result.map { it.name })
    }

    @Test
    fun allTabIgnoresFavorites() {
        assertEquals(channels, ChannelFilter.apply(channels, "", HomeTab.ALL, setOf("bbc.uk")))
    }

    private fun dead() = HealthPolicy.next(
        HealthPolicy.next(null, ProbeResult.Failed("HTTP 404"), 0L),
        ProbeResult.Failed("HTTP 404"), 60_000L,
    )

    private val healthWithDeadKairali = mapOf("https://x/Kairali TV.m3u8" to dead())

    @Test
    fun deadChannelsAreHiddenOnAllTabUnlessShowBroken() {
        val hidden = ChannelFilter.apply(channels, "", health = healthWithDeadKairali, showBroken = false)
        assertEquals(listOf("Asianet News", "BBC World News"), hidden.map { it.name })

        val shown = ChannelFilter.apply(channels, "", health = healthWithDeadKairali, showBroken = true)
        assertEquals(3, shown.size)
    }

    @Test
    fun deadFavoritesStayVisibleOnFavoritesTab() {
        val result = ChannelFilter.apply(
            channels, "", HomeTab.FAVORITES, setOf("https://x/Kairali TV.m3u8"),
            health = healthWithDeadKairali, showBroken = false,
        )
        assertEquals(listOf("Kairali TV"), result.map { it.name })
    }

    @Test
    fun noHealthDataHidesNothing() {
        assertEquals(channels, ChannelFilter.apply(channels, "", health = emptyMap(), showBroken = false))
    }

    @Test
    fun channelWithOneLiveBackupIsNotHidden() {
        val withBackup = channels[1].copy(backupUrls = listOf("https://backup/kairali"))
        val list = listOf(channels[0], withBackup)
        val ok = HealthPolicy.next(null, ProbeResult.Ok(), 0L)
        val health = mapOf("https://x/Kairali TV.m3u8" to dead(), "https://backup/kairali" to ok)
        val result = ChannelFilter.apply(list, "", health = health, showBroken = false)
        assertEquals(2, result.size)
    }

    @Test
    fun countBrokenCountsOnlyFullyDeadChannels() {
        assertEquals(1, ChannelFilter.countBroken(channels, healthWithDeadKairali))
        assertEquals(0, ChannelFilter.countBroken(channels, emptyMap()))
    }

    @Test
    fun searchFindsStarSportsInASportsSource() {
        val list = listOf(ch("Star Sports Khel (1080p)", "Sports"), ch("Ten Sports Pakistan", "Sports"), ch("CNN", "News"))
        assertEquals(listOf("Star Sports Khel (1080p)"), ChannelFilter.apply(list, "star sports").map { it.name })
    }

    @Test
    fun countsOnlyChannelsPresentInPlaylist() {
        val favorites = setOf("asianet.in", "gone.from.playlist")
        assertEquals(1, ChannelFilter.countFavorites(channels, favorites))
        assertEquals(0, ChannelFilter.countFavorites(channels, emptySet()))
    }
}
