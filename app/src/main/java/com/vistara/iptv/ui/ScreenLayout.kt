package com.vistara.iptv.ui

data class ContentInsets(val horizontalDp: Int, val verticalDp: Int)

/** Screen-size rules for the channel grid. Pure Kotlin, JVM-testable. */
object ScreenLayout {

    /** Minimum card width, so a phone gets 2 columns and bigger screens get larger cards. */
    fun gridMinWidthDp(screenWidthDp: Int): Int = when {
        screenWidthDp >= 1000 -> 220
        screenWidthDp >= 840 -> 200
        screenWidthDp >= 600 -> 180
        else -> 150
    }

    /** TVs overscan: keep content about 5% inside the edges. */
    fun contentInsets(screenWidthDp: Int, isTelevision: Boolean): ContentInsets = when {
        isTelevision -> ContentInsets(horizontalDp = 48, verticalDp = 27)
        screenWidthDp >= 600 -> ContentInsets(horizontalDp = 24, verticalDp = 0)
        else -> ContentInsets(horizontalDp = 16, verticalDp = 0)
    }
}
