package com.vistara.iptv.source

/** One line per custom source: id TAB name TAB url. Bad lines are skipped, never fatal. */
object SourceCodec {

    fun encode(sources: List<Source>): String =
        sources.filter { !it.builtIn }.joinToString("\n") { "${it.id}\t${clean(it.name)}\t${clean(it.url)}" }

    fun decode(text: String?): List<Source> {
        if (text.isNullOrBlank()) return emptyList()
        return text.lineSequence().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size != 3) return@mapNotNull null
            val (id, name, url) = parts
            if (id.isBlank() || url.isBlank()) null else Source(id, name, url, builtIn = false)
        }.distinctBy { it.id }.toList()
    }

    private fun clean(s: String) = s.replace(Regex("[\\t\\r\\n]+"), " ")
}
