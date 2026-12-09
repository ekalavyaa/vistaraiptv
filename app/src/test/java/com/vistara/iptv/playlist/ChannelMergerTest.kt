package com.vistara.iptv.playlist

import com.vistara.iptv.model.Channel
import com.vistara.iptv.model.ChannelLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelMergerTest {

    private fun ch(
        name: String,
        url: String,
        tvgId: String?,
        logo: String? = null,
        lang: ChannelLanguage = ChannelLanguage.UNKNOWN,
    ) = Channel(
        id = tvgId ?: name, name = name, streamUrl = url, logoUrl = logo,
        groupTitle = null, tvgId = tvgId, language = lang,
    )

    @Test
    fun sameTvgIdMergesIntoOneWithBackups() {
        val merged = ChannelMerger.merge(
            listOf(
                ch("Asianet", "https://a/1", "Asianet.in"),
                ch("Asianet HD", "https://a/2", "Asianet.in"),
                ch("Kairali", "https://k/1", "Kairali.in"),
            ),
        )
        assertEquals(2, merged.size)
        assertEquals(listOf("https://a/1", "https://a/2"), merged[0].allUrls)
        assertEquals("Asianet", merged[0].name)
    }

    @Test
    fun qualitySuffixAndCaseAreIgnored() {
        val merged = ChannelMerger.merge(
            listOf(
                ch("Asianet", "https://a/1", "Asianet.in@SD"),
                ch("Asianet", "https://a/2", "asianet.in"),
            ),
        )
        assertEquals(1, merged.size)
        assertEquals(2, merged[0].allUrls.size)
    }

    @Test
    fun entriesWithoutTvgIdAreNeverMerged() {
        val merged = ChannelMerger.merge(
            listOf(ch("News", "https://a/1", null), ch("News", "https://a/2", null)),
        )
        assertEquals(2, merged.size)
    }

    @Test
    fun duplicateUrlIsNotAddedTwice() {
        val merged = ChannelMerger.merge(
            listOf(ch("A", "https://a/1", "a.in"), ch("A", "https://a/1", "a.in")),
        )
        assertEquals(listOf("https://a/1"), merged.single().allUrls)
    }

    @Test
    fun missingFieldsAreFilledFromBackupEntries() {
        val merged = ChannelMerger.merge(
            listOf(
                ch("A", "https://a/1", "a.in"),
                ch("A", "https://a/2", "a.in", logo = "https://logo", lang = ChannelLanguage.MALAYALAM),
            ),
        ).single()
        assertEquals("https://logo", merged.logoUrl)
        assertEquals(ChannelLanguage.MALAYALAM, merged.language)
    }

    @Test
    fun mergePreservesFirstSeenOrder() {
        val merged = ChannelMerger.merge(
            listOf(ch("B", "https://b", "b.in"), ch("A", "https://a", "a.in"), ch("B2", "https://b2", "b.in")),
        )
        assertEquals(listOf("B", "A"), merged.map { it.name })
        assertNull(merged[1].backupUrls.firstOrNull())
    }
}
