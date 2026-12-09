package com.vistara.iptv.source

data class Source(
    val id: String,
    val name: String,
    val url: String,
    val builtIn: Boolean,
)

object Sources {
    const val DEFAULT_ID = "in"

    val builtIn: List<Source> = listOf(
        Source("in", "India (all)", "https://iptv-org.github.io/iptv/countries/in.m3u", builtIn = true),
        Source("mal", "Malayalam", "https://iptv-org.github.io/iptv/languages/mal.m3u", builtIn = true),
        Source("eng", "English", "https://iptv-org.github.io/iptv/languages/eng.m3u", builtIn = true),
        Source("sports", "Sports (world)", "https://iptv-org.github.io/iptv/categories/sports.m3u", builtIn = true),
        Source("news", "News", "https://iptv-org.github.io/iptv/categories/news.m3u", builtIn = true),
        Source("movies", "Movies", "https://iptv-org.github.io/iptv/categories/movies.m3u", builtIn = true),
        Source("music", "Music", "https://iptv-org.github.io/iptv/categories/music.m3u", builtIn = true),
        Source("kids", "Kids", "https://iptv-org.github.io/iptv/categories/kids.m3u", builtIn = true),
    )
}
