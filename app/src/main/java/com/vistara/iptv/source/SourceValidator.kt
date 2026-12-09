package com.vistara.iptv.source

import java.net.URI
import java.net.URISyntaxException

sealed interface SourceValidation {
    data class Valid(val source: Source) : SourceValidation
    data class Invalid(val message: String) : SourceValidation
}

/** Validates and normalises a user-entered playlist URL. Pure Kotlin, JVM-testable. */
object SourceValidator {

    private const val MAX_NAME = 40

    private val githubBlob = Regex("""^https?://github\.com/([^/]+)/([^/]+)/blob/(.+)$""", RegexOption.IGNORE_CASE)

    fun validate(name: String, url: String, existing: List<Source>): SourceValidation {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return SourceValidation.Invalid("Enter a playlist URL.")

        val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
        val normalized = normalizeGithub(withScheme)

        val uri = try {
            URI(normalized)
        } catch (e: URISyntaxException) {
            return SourceValidation.Invalid("That is not a valid URL.")
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return SourceValidation.Invalid("The URL must start with http:// or https://")
        }
        if (uri.host.isNullOrBlank()) return SourceValidation.Invalid("That is not a valid URL.")

        // The app refuses cleartext to these hosts, so an http link to them is upgraded rather than failing.
        val finalUrl = if (scheme == "http" && isHttpsOnlyHost(uri.host.lowercase())) {
            "https" + normalized.substring(4)
        } else {
            normalized
        }

        if (existing.any { it.url.equals(finalUrl, ignoreCase = true) }) {
            return SourceValidation.Invalid("This playlist is already in your sources.")
        }

        val cleanName = name.trim()
            .replace(Regex("[\\t\\r\\n]+"), " ")
            .ifEmpty { defaultName(uri) }
            .take(MAX_NAME)

        return SourceValidation.Valid(Source(uniqueId(finalUrl, existing), cleanName, finalUrl, builtIn = false))
    }

    /** Hosts that always serve https. Keep in sync with res/xml/network_security_config.xml. */
    private val httpsOnlyHosts = listOf("github.com", "github.io", "githubusercontent.com")

    fun isHttpsOnlyHost(host: String): Boolean = httpsOnlyHosts.any { host == it || host.endsWith(".$it") }

    /** True for a link the user typed that would travel unencrypted, so the dialog can warn. */
    fun isInsecure(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true)) return false
        val host = trimmed.substring(7).substringBefore('/').substringBefore(':').substringBefore('?').lowercase()
        return host.isNotEmpty() && !isHttpsOnlyHost(host)
    }

    /** A github.com "blob" page is HTML, not a playlist. Rewrite it to the raw file. */
    fun normalizeGithub(url: String): String {
        val match = githubBlob.matchEntire(url) ?: return url
        val (user, repo, rest) = match.destructured
        return "https://raw.githubusercontent.com/$user/$repo/${rest.substringBefore('?')}"
    }

    private fun defaultName(uri: URI): String {
        val last = uri.path.orEmpty().trimEnd('/').substringAfterLast('/')
        val base = last.substringBeforeLast('.', last).replace('_', ' ').replace('-', ' ').trim()
        return base.ifEmpty { uri.host.orEmpty() }
    }

    private fun uniqueId(url: String, existing: List<Source>): String {
        val taken = existing.map { it.id }.toSet()
        val base = "c" + Integer.toHexString(url.hashCode())
        if (base !in taken) return base
        var n = 2
        while ("$base-$n" in taken) n++
        return "$base-$n"
    }
}
