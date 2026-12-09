package com.vistara.iptv.playlist

import com.vistara.iptv.model.Channel

/**
 * Plain Kotlin M3U parser. No Android, Compose or Media3 dependencies, so it is
 * unit-testable on the JVM.
 */
object M3UParser {

    private val attrRegex = Regex("""([A-Za-z0-9_\-]+)="([^"]*)"""")

    fun parse(text: String): List<Channel> {
        val channels = mutableListOf<Channel>()
        var pendingInfo: String? = null
        var pendingHeaders = LinkedHashMap<String, String>()

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim().removePrefix("﻿")
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingInfo = line
                    pendingHeaders = LinkedHashMap()
                }

                line.startsWith("#EXTVLCOPT", ignoreCase = true) -> parseOption(line, pendingHeaders)

                line.startsWith("#") -> Unit // other tags ignored for now

                else -> {
                    val info = pendingInfo
                    val headers = pendingHeaders
                    pendingInfo = null
                    pendingHeaders = LinkedHashMap()
                    if (info != null && line.contains("://")) {
                        buildChannel(info, line, channels.size, headers)?.let(channels::add)
                    }
                }
            }
        }
        return channels
    }

    private fun buildChannel(info: String, url: String, index: Int, optionHeaders: Map<String, String>): Channel? {
        val body = info.substringAfter(':', "")
        val commaIndex = firstCommaOutsideQuotes(body)
        val attrPart = if (commaIndex >= 0) body.substring(0, commaIndex) else body
        val displayName = if (commaIndex >= 0) body.substring(commaIndex + 1).trim() else ""

        val attrs = attrRegex.findAll(attrPart).associate { it.groupValues[1].lowercase() to it.groupValues[2] }

        val name = displayName.ifBlank { attrs["tvg-name"].orEmpty() }.trim()
        if (name.isEmpty()) return null

        val tvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() }
        val group = attrs["group-title"]?.takeIf { it.isNotBlank() }

        // Headers can appear as EXTINF attributes and/or #EXTVLCOPT lines; the option lines win.
        val headers = LinkedHashMap<String, String>()
        addHeader(headers, "Referer", attrs["http-referrer"] ?: attrs["http-referer"])
        addHeader(headers, "User-Agent", attrs["http-user-agent"])
        headers.putAll(optionHeaders)

        return Channel(
            id = tvgId ?: "$index:${url.hashCode()}",
            name = name,
            streamUrl = url,
            logoUrl = attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
            groupTitle = group,
            tvgId = tvgId,
            language = LanguageClassifier.classify(
                tvgLanguage = attrs["tvg-language"],
                groupTitle = group,
                name = name,
            ),
            headersByUrl = if (headers.isEmpty()) emptyMap() else mapOf(url to headers),
        )
    }

    /** `#EXTVLCOPT:http-referrer=https://...` and `http-user-agent=...`. Other options are ignored. */
    private fun parseOption(line: String, into: MutableMap<String, String>) {
        val body = line.substringAfter(':', "")
        val key = body.substringBefore('=').trim().lowercase()
        val value = body.substringAfter('=', "").trim()
        when (key) {
            "http-referrer", "http-referer" -> addHeader(into, "Referer", value)
            "http-user-agent" -> addHeader(into, "User-Agent", value)
        }
    }

    private fun addHeader(into: MutableMap<String, String>, name: String, value: String?) {
        if (value.isNullOrBlank() || !isValidHeaderValue(value)) return
        into[name] = value.trim()
    }

    /** A bad header value makes the HTTP client throw, so drop it rather than break the channel. */
    private fun isValidHeaderValue(value: String): Boolean =
        value.all { it == '\t' || it.code in 0x20..0x7e }

    private fun firstCommaOutsideQuotes(s: String): Int {
        var inQuotes = false
        for ((i, c) in s.withIndex()) {
            when {
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> return i
            }
        }
        return -1
    }
}
