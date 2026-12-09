package com.vistara.iptv.playlist

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class PlaylistRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var server: MockWebServer
    private var now = 1_000_000L
    private lateinit var repo: PlaylistRepository
    private lateinit var url: String

    private val playlistV1 = "#EXTM3U\n#EXTINF:-1 tvg-id=\"A.in\",Alpha\nhttps://a.example/1.m3u8\n"
    private val playlistV2 = "#EXTM3U\n#EXTINF:-1 tvg-id=\"A.in\",Alpha\nhttps://a.example/1.m3u8\n" +
        "#EXTINF:-1 tvg-id=\"B.in\",Bravo\nhttps://b.example/1.m3u8\n"

    @Before
    fun setUp() {
        server = MockWebServer().also { it.start() }
        url = server.url("/list.m3u").toString()
        repo = PlaylistRepository(dir = tmp.newFolder(), clock = { now })
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun ok(body: String, etag: String? = "\"v1\"", lastModified: String? = "Wed, 09 Dec 2026 00:00:00 GMT") =
        MockResponse().setBody(body).apply {
            etag?.let { setHeader("ETag", it) }
            lastModified?.let { setHeader("Last-Modified", it) }
        }

    private fun fetch() = runBlocking { repo.fetch("s1", url) }

    @Test
    fun firstFetchDownloadsAndSendsNoValidators() {
        server.enqueue(ok(playlistV1))
        val result = fetch()
        assertTrue(result is FetchResult.Updated)
        assertEquals(1, (result as FetchResult.Updated).channels.size)

        val req = server.takeRequest()
        assertNull(req.getHeader("If-None-Match"))
        assertNull(req.getHeader("If-Modified-Since"))
    }

    @Test
    fun secondFetchSendsValidatorsAndTreats304AsUpToDate() {
        server.enqueue(ok(playlistV1))
        fetch()
        server.takeRequest()

        now += 3_600_000
        server.enqueue(MockResponse().setResponseCode(304))
        val result = fetch()

        assertTrue(result is FetchResult.NotModified)
        assertEquals(now, result.checkedAt)
        val req = server.takeRequest()
        assertEquals("\"v1\"", req.getHeader("If-None-Match"))
        assertEquals("Wed, 09 Dec 2026 00:00:00 GMT", req.getHeader("If-Modified-Since"))
    }

    @Test
    fun notModifiedRefreshesTheCheckedTimeSoTheCopyCountsAsFresh() {
        server.enqueue(ok(playlistV1))
        fetch()
        now += 7 * 3_600_000
        server.enqueue(MockResponse().setResponseCode(304))
        fetch()

        val cached = runBlocking { repo.loadCached("s1") }!!
        assertEquals(now, cached.checkedAt)
        assertFalse(RefreshPolicy.shouldAutoRefresh(cached.checkedAt, now, refreshing = false, playing = false, lastFailureAt = null))
    }

    @Test
    fun changedFileReplacesTheCopyAndTheValidator() {
        server.enqueue(ok(playlistV1, etag = "\"v1\""))
        fetch()
        server.enqueue(ok(playlistV2, etag = "\"v2\""))
        val result = fetch() as FetchResult.Updated
        assertEquals(2, result.channels.size)
        assertEquals(2, runBlocking { repo.loadCached("s1") }!!.channels.size)

        server.takeRequest(); server.takeRequest()
        server.enqueue(MockResponse().setResponseCode(304))
        fetch()
        assertEquals("\"v2\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun serverWithoutEtagStillWorksUsingLastModified() {
        server.enqueue(ok(playlistV1, etag = null))
        fetch()
        server.takeRequest()
        server.enqueue(MockResponse().setResponseCode(304))
        fetch()
        val req = server.takeRequest()
        assertNull(req.getHeader("If-None-Match"))
        assertEquals("Wed, 09 Dec 2026 00:00:00 GMT", req.getHeader("If-Modified-Since"))
    }

    @Test
    fun serverWithNoValidatorsAlwaysRedownloads() {
        server.enqueue(ok(playlistV1, etag = null, lastModified = null))
        fetch()
        server.takeRequest()
        server.enqueue(ok(playlistV2, etag = null, lastModified = null))
        assertTrue(fetch() is FetchResult.Updated)
        val req = server.takeRequest()
        assertNull(req.getHeader("If-None-Match"))
        assertNull(req.getHeader("If-Modified-Since"))
    }

    @Test
    fun failedRefreshKeepsTheOldCopyAndItsValidator() {
        server.enqueue(ok(playlistV1, etag = "\"v1\""))
        fetch()

        server.enqueue(MockResponse().setResponseCode(500))
        try {
            fetch(); fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("500"))
        }

        val cached = runBlocking { repo.loadCached("s1") }!!
        assertEquals(1, cached.channels.size)
        server.takeRequest(); server.takeRequest()
        server.enqueue(MockResponse().setResponseCode(304))
        fetch()
        assertEquals("\"v1\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun garbageResponseDoesNotReplaceTheGoodCopy() {
        server.enqueue(ok(playlistV1, etag = "\"v1\""))
        fetch()
        server.enqueue(ok("<html>Error</html>", etag = "\"bad\""))
        try {
            fetch(); fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("Not an M3U"))
        }
        assertEquals("Alpha", runBlocking { repo.loadCached("s1") }!!.channels.single().name)
    }

    @Test
    fun emptyPlaylistIsRejected() {
        server.enqueue(ok("#EXTM3U\n"))
        try {
            fetch(); fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("no channels"))
        }
        assertNull(runBlocking { repo.loadCached("s1") })
    }

    @Test
    fun unexpected304WithoutASavedCopyIsAnError() {
        server.enqueue(MockResponse().setResponseCode(304))
        try {
            fetch(); fail("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("304"))
        }
    }

    @Test
    fun sourcesAreCachedIndependently() {
        server.enqueue(ok(playlistV1, etag = "\"one\""))
        runBlocking { repo.fetch("s1", url) }
        server.enqueue(ok(playlistV2, etag = "\"two\""))
        runBlocking { repo.fetch("s2", url) }

        assertEquals(1, runBlocking { repo.loadCached("s1") }!!.channels.size)
        assertEquals(2, runBlocking { repo.loadCached("s2") }!!.channels.size)

        server.takeRequest(); server.takeRequest()
        server.enqueue(MockResponse().setResponseCode(304))
        runBlocking { repo.fetch("s1", url) }
        assertEquals("\"one\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun deletingASourceRemovesItsCopyAndValidators() {
        server.enqueue(ok(playlistV1))
        fetch()
        repo.deleteCache("s1")
        assertNull(runBlocking { repo.loadCached("s1") })

        server.takeRequest()
        server.enqueue(ok(playlistV1))
        fetch()
        assertNull(server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun corruptCopyIsDiscardedSoTheNextFetchDownloadsInFull() {
        server.enqueue(ok(playlistV1, etag = "\"v1\""))
        fetch()
        server.takeRequest()
        // Damage the saved playlist but leave its validators behind.
        java.io.File(tmp.root, tmp.root.list()!!.first()).listFiles()!!
            .first { it.name.endsWith(".m3u") }.writeText("not a playlist at all")

        assertNull(runBlocking { repo.loadCached("s1") })

        server.enqueue(ok(playlistV1, etag = "\"v1\""))
        assertTrue(fetch() is FetchResult.Updated)
        assertNull("must not ask 'unchanged?' about a file we threw away", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun missingMetaFallsBackToFileTimeForOlderInstalls() {
        server.enqueue(ok(playlistV1))
        fetch()
        val dir = tmp.root.listFiles()!!.first { it.isDirectory }
        dir.listFiles()!!.first { it.name.endsWith(".meta.json") }.delete()

        val cached = runBlocking { repo.loadCached("s1") }!!
        assertEquals(1, cached.channels.size)
        assertTrue(cached.checkedAt > 0)
    }
}
