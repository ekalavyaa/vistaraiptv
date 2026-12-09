package com.vistara.iptv.source

import android.content.Context

/** Persists the user's custom sources and the last selected source. */
class SourceStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("sources", Context.MODE_PRIVATE)

    fun loadCustom(): List<Source> = SourceCodec.decode(prefs.getString(KEY_CUSTOM, null))

    fun saveCustom(sources: List<Source>) {
        prefs.edit().putString(KEY_CUSTOM, SourceCodec.encode(sources)).apply()
    }

    fun selectedId(): String? = prefs.getString(KEY_SELECTED, null)

    fun saveSelectedId(id: String) {
        prefs.edit().putString(KEY_SELECTED, id).apply()
    }

    private companion object {
        const val KEY_CUSTOM = "custom_sources"
        const val KEY_SELECTED = "selected_id"
    }
}
