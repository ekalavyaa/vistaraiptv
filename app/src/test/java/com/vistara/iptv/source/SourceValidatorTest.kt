package com.vistara.iptv.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceValidatorTest {

    private val existing = Sources.builtIn

    private fun valid(name: String, url: String, list: List<Source> = existing): Source {
        val result = SourceValidator.validate(name, url, list)
        assertTrue("expected valid but got $result", result is SourceValidation.Valid)
        return (result as SourceValidation.Valid).source
    }

    private fun invalid(name: String, url: String, list: List<Source> = existing): String {
        val result = SourceValidator.validate(name, url, list)
        assertTrue("expected invalid but got $result", result is SourceValidation.Invalid)
        return (result as SourceValidation.Invalid).message
    }

    @Test
    fun acceptsHttpsUrlAndKeepsName() {
        val s = valid("My list", "https://example.com/list.m3u")
        assertEquals("My list", s.name)
        assertEquals("https://example.com/list.m3u", s.url)
        assertEquals(false, s.builtIn)
    }

    @Test
    fun blankUrlIsRejected() {
        assertTrue(invalid("x", "   ").contains("Enter"))
    }

    @Test
    fun missingSchemeGetsHttps() {
        assertEquals("https://example.com/a.m3u", valid("", "example.com/a.m3u").url)
    }

    @Test
    fun unsupportedSchemesAreRejected() {
        assertTrue(invalid("", "ftp://example.com/a.m3u").contains("http"))
        assertTrue(invalid("", "file:///sdcard/a.m3u").contains("http"))
        assertTrue(invalid("", "javascript:alert(1)").isNotEmpty())
    }

    @Test
    fun garbageIsRejected() {
        invalid("", "http://")
        invalid("", "https://exa mple.com/a.m3u")
    }

    @Test
    fun githubBlobPageIsRewrittenToRaw() {
        val s = valid("", "https://github.com/user/repo/blob/main/lists/in.m3u")
        assertEquals("https://raw.githubusercontent.com/user/repo/main/lists/in.m3u", s.url)
    }

    @Test
    fun rawGithubUrlIsLeftAlone() {
        val url = "https://raw.githubusercontent.com/user/repo/main/in.m3u"
        assertEquals(url, valid("", url).url)
    }

    @Test
    fun duplicateOfBuiltInIsRejected() {
        assertTrue(invalid("", "https://iptv-org.github.io/iptv/languages/mal.m3u").contains("already"))
        assertTrue(invalid("", "HTTPS://IPTV-ORG.GITHUB.IO/iptv/languages/mal.m3u").contains("already"))
    }

    @Test
    fun blankNameFallsBackToFileName() {
        assertEquals("my channels", valid("", "https://example.com/my_channels.m3u").name)
        assertEquals("example.com", valid("", "https://example.com/").name)
    }

    @Test
    fun longNamesAreTruncatedAndControlCharsRemoved() {
        val s = valid("a\tb\nc".padEnd(80, 'x'), "https://example.com/z.m3u")
        assertTrue(s.name.length <= 40)
        assertTrue('\t' !in s.name && '\n' !in s.name)
    }

    @Test
    fun httpLinksToGithubHostsAreUpgradedToHttps() {
        assertEquals("https://raw.githubusercontent.com/u/r/main/a.m3u", valid("", "http://raw.githubusercontent.com/u/r/main/a.m3u").url)
        assertEquals("https://someone.github.io/list.m3u", valid("", "http://someone.github.io/list.m3u").url)
    }

    @Test
    fun httpLinksToOtherHostsAreKeptAsTyped() {
        assertEquals("http://192.168.1.5:8080/list.m3u", valid("", "http://192.168.1.5:8080/list.m3u").url)
    }

    @Test
    fun upgradedLinkStillCountsAsADuplicate() {
        val first = valid("", "https://example.github.io/a.m3u")
        assertTrue(invalid("", "http://example.github.io/a.m3u", existing + first).contains("already"))
    }

    @Test
    fun lookalikeHostsAreNotTreatedAsGithub() {
        assertEquals(false, SourceValidator.isHttpsOnlyHost("evilgithub.com"))
        assertEquals(false, SourceValidator.isHttpsOnlyHost("github.com.evil.example"))
        assertEquals(true, SourceValidator.isHttpsOnlyHost("gist.github.com"))
        assertEquals("http://github.com.evil.example/a.m3u", valid("", "http://github.com.evil.example/a.m3u").url)
    }

    @Test
    fun insecureHintFiresOnlyForUnencryptedLinksThatCannotBeUpgraded() {
        assertEquals(true, SourceValidator.isInsecure("http://example.com/a.m3u"))
        assertEquals(true, SourceValidator.isInsecure("  HTTP://10.0.0.2:8080/a.m3u "))
        assertEquals(false, SourceValidator.isInsecure("https://example.com/a.m3u"))
        assertEquals(false, SourceValidator.isInsecure("example.com/a.m3u"))
        assertEquals(false, SourceValidator.isInsecure("http://raw.githubusercontent.com/u/r/a.m3u"))
        assertEquals(false, SourceValidator.isInsecure("http://"))
        assertEquals(false, SourceValidator.isInsecure(""))
    }

    @Test
    fun idsAreUniqueAndNeverClashWithBuiltIns() {
        val a = valid("", "https://example.com/a.m3u")
        val b = valid("", "https://example.com/b.m3u", existing + a)
        assertTrue(a.id != b.id)
        assertTrue(existing.none { it.id == a.id })
    }
}
