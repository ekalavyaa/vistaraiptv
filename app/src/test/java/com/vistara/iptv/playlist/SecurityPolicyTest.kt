package com.vistara.iptv.playlist

import com.vistara.iptv.model.Channel
import com.vistara.iptv.model.ChannelLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityPolicyTest {

    private fun ch(
        name: String,
        url: String,
        tvgId: String? = null,
        backups: List<String> = emptyList(),
        headers: Map<String, Map<String, String>> = emptyMap(),
    ) = Channel(
        id = name, name = name, streamUrl = url, logoUrl = null, groupTitle = null, tvgId = tvgId,
        language = ChannelLanguage.UNKNOWN, backupUrls = backups, headersByUrl = headers,
    )

    @Test
    fun onlyHttpsIsSecure() {
        assertTrue(SecurityPolicy.isSecure("https://a.example/x.m3u8"))
        assertTrue(SecurityPolicy.isSecure("HTTPS://a.example/x.m3u8"))
        assertFalse(SecurityPolicy.isSecure("http://a.example/x.m3u8"))
        assertFalse(SecurityPolicy.isSecure("rtmp://a.example/live"))
        assertFalse(SecurityPolicy.isSecure("udp://239.0.0.1:1234"))
        assertFalse(SecurityPolicy.isSecure(""))
    }

    @Test
    fun secureChannelsAreUntouchedAndKeepTheSameInstance() {
        val a = ch("A", "https://a.example/1.m3u8", "a.in", listOf("https://b.example/1.m3u8"))
        assertTrue(SecurityPolicy.secureOnly(listOf(a)).single() === a)
    }

    @Test
    fun insecureOnlyChannelsAreRemoved() {
        val result = SecurityPolicy.secureOnly(listOf(ch("A", "http://a.example/1.m3u8"), ch("B", "https://b.example/1.m3u8")))
        assertEquals(listOf("B"), result.map { it.name })
    }

    @Test
    fun anHttpsBackupIsPromotedWhenTheMainStreamIsInsecure() {
        val a = ch("A", "http://a.example/1.m3u8", "a.in", listOf("https://b.example/1.m3u8", "http://c.example/1.m3u8"))
        val result = SecurityPolicy.secureOnly(listOf(a)).single()
        assertEquals("https://b.example/1.m3u8", result.streamUrl)
        assertEquals(emptyList<String>(), result.backupUrls)
    }

    @Test
    fun insecureBackupsAreDroppedAndOrderIsKept() {
        val a = ch(
            "A", "https://a.example/1.m3u8", "a.in",
            listOf("http://x.example/1.m3u8", "https://b.example/1.m3u8", "https://c.example/1.m3u8"),
        )
        val result = SecurityPolicy.secureOnly(listOf(a)).single()
        assertEquals(listOf("https://a.example/1.m3u8", "https://b.example/1.m3u8", "https://c.example/1.m3u8"), result.allUrls)
    }

    @Test
    fun headersFollowTheirStreams() {
        val a = ch(
            "A", "http://a.example/1.m3u8", "a.in", listOf("https://b.example/1.m3u8"),
            headers = mapOf(
                "http://a.example/1.m3u8" to mapOf("Referer" to "https://old/"),
                "https://b.example/1.m3u8" to mapOf("Referer" to "https://new/"),
            ),
        )
        val result = SecurityPolicy.secureOnly(listOf(a)).single()
        assertEquals(mapOf("Referer" to "https://new/"), result.headersFor("https://b.example/1.m3u8"))
        assertTrue(result.headersFor("http://a.example/1.m3u8").isEmpty())
        assertEquals(setOf("https://b.example/1.m3u8"), result.headersByUrl.keys)
    }

    @Test
    fun favoriteKeyStaysStableWhenABackupIsPromoted() {
        val a = ch("A", "http://a.example/1.m3u8", "a.in", listOf("https://b.example/1.m3u8"))
        val before = a.favoriteKey
        assertEquals(before, SecurityPolicy.secureOnly(listOf(a)).single().favoriteKey)
    }

    @Test
    fun channelWithoutTvgIdIsNeverRepointed() {
        // Without a tvg-id the favorite key is the URL, so such a channel must be kept as is or removed.
        val secure = ch("S", "https://s.example/1.m3u8")
        val insecure = ch("I", "http://i.example/1.m3u8")
        val result = SecurityPolicy.secureOnly(listOf(secure, insecure))
        assertEquals(listOf("https://s.example/1.m3u8"), result.map { it.favoriteKey })
    }

    @Test
    fun orderIsPreserved() {
        val list = listOf(ch("C", "https://c/1"), ch("A", "http://a/1"), ch("B", "https://b/1"))
        assertEquals(listOf("C", "B"), SecurityPolicy.secureOnly(list).map { it.name })
    }

    @Test
    fun countHiddenMatchesWhatSecureOnlyRemoves() {
        val list = listOf(
            ch("A", "http://a/1"),
            ch("B", "https://b/1"),
            ch("C", "http://c/1", "c.in", listOf("https://c2/1")), // survives via backup
            ch("D", "http://d/1", "d.in", listOf("http://d2/1")), // all insecure
        )
        assertEquals(2, SecurityPolicy.countHidden(list))
        assertEquals(list.size - 2, SecurityPolicy.secureOnly(list).size)
        assertEquals(0, SecurityPolicy.countHidden(emptyList()))
    }
}
