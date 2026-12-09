package com.vistara.iptv.settings

/** How video is fitted to the screen. */
enum class AspectMode(val label: String) {
    /** Whole picture visible, black bars if the shapes differ. */
    FIT("Fit"),

    /** Fills the screen by cropping the edges, keeps proportions. */
    ZOOM("Zoom"),

    /** Fills the screen by stretching, distorts proportions. */
    STRETCH("Stretch");

    fun next(): AspectMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromName(name: String?): AspectMode = entries.firstOrNull { it.name == name } ?: FIT
    }
}
