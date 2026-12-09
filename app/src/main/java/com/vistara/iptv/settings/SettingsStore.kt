package com.vistara.iptv.settings

import android.content.Context

class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun loadAspectMode(): AspectMode = AspectMode.fromName(prefs.getString(KEY_ASPECT, null))

    fun saveAspectMode(mode: AspectMode) {
        prefs.edit().putString(KEY_ASPECT, mode.name).apply()
    }

    /** Off by default: hiding http channels removes a large share of some sources. */
    fun loadHideInsecure(): Boolean = prefs.getBoolean(KEY_HIDE_INSECURE, false)

    fun saveHideInsecure(value: Boolean) {
        prefs.edit().putBoolean(KEY_HIDE_INSECURE, value).apply()
    }

    private companion object {
        const val KEY_ASPECT = "aspect_mode"
        const val KEY_HIDE_INSECURE = "hide_insecure"
    }
}
