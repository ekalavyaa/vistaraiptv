package com.vistara.iptv.favorites

import android.content.Context

/** Persists favorite channel keys on the device. */
class FavoritesStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("favorites", Context.MODE_PRIVATE)

    fun load(): Set<String> = prefs.getStringSet(KEY, null)?.toSet() ?: emptySet()

    fun save(keys: Set<String>) {
        // Hand SharedPreferences its own copy; it must never see a set we later mutate.
        prefs.edit().putStringSet(KEY, HashSet(keys)).apply()
    }

    private companion object {
        const val KEY = "favorite_keys"
    }
}
