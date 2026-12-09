package com.vistara.iptv.ui

import com.vistara.iptv.settings.AspectMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenLayoutTest {

    @Test
    fun builtInSourcesHaveUniqueIdsAndHttpsUrls() {
        val ids = com.vistara.iptv.source.Sources.builtIn.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(com.vistara.iptv.source.Sources.builtIn.all { it.url.startsWith("https://") && it.builtIn })
        assertTrue(com.vistara.iptv.source.Sources.DEFAULT_ID in ids)
    }

    @Test
    fun gridCardsGrowWithScreenWidth() {
        assertEquals(150, ScreenLayout.gridMinWidthDp(360)) // phone
        assertEquals(180, ScreenLayout.gridMinWidthDp(600)) // small tablet
        assertEquals(200, ScreenLayout.gridMinWidthDp(900)) // large tablet
        assertEquals(220, ScreenLayout.gridMinWidthDp(960 + 100)) // TV
    }

    @Test
    fun phoneGetsAtLeastTwoColumns() {
        // 360dp wide minus 32dp padding = 328dp; two 150dp cards plus a 12dp gap = 312dp.
        assertTrue((360 - 32 - 12) / ScreenLayout.gridMinWidthDp(360) >= 2)
    }

    @Test
    fun tvKeepsOverscanSafeMargins() {
        assertEquals(ContentInsets(48, 27), ScreenLayout.contentInsets(960, isTelevision = true))
    }

    @Test
    fun nonTvMarginsDependOnWidth() {
        assertEquals(ContentInsets(16, 0), ScreenLayout.contentInsets(360, isTelevision = false))
        assertEquals(ContentInsets(24, 0), ScreenLayout.contentInsets(720, isTelevision = false))
    }

    @Test
    fun aspectModeCyclesThroughAllAndWraps() {
        assertEquals(AspectMode.ZOOM, AspectMode.FIT.next())
        assertEquals(AspectMode.STRETCH, AspectMode.ZOOM.next())
        assertEquals(AspectMode.FIT, AspectMode.STRETCH.next())
    }

    @Test
    fun unknownSavedAspectFallsBackToFit() {
        assertEquals(AspectMode.FIT, AspectMode.fromName(null))
        assertEquals(AspectMode.FIT, AspectMode.fromName("nonsense"))
        assertEquals(AspectMode.ZOOM, AspectMode.fromName("ZOOM"))
    }
}
