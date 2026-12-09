package com.vistara.iptv.playlist

import com.vistara.iptv.model.ChannelLanguage

/**
 * Milestone 1 classifier. Whole-word match on explicit language metadata first,
 * then group-title, then name. Anything without evidence stays UNKNOWN.
 */
object LanguageClassifier {

    private val malayalam = Regex("""\b(malayalam|mal|ml)\b""", RegexOption.IGNORE_CASE)
    private val english = Regex("""\b(english|eng|en)\b""", RegexOption.IGNORE_CASE)

    fun classify(tvgLanguage: String?, groupTitle: String?, name: String): ChannelLanguage {
        // Explicit language field is the strongest signal.
        if (!tvgLanguage.isNullOrBlank()) {
            return when {
                malayalam.containsMatchIn(tvgLanguage) -> ChannelLanguage.MALAYALAM
                english.containsMatchIn(tvgLanguage) -> ChannelLanguage.ENGLISH
                else -> ChannelLanguage.OTHER
            }
        }

        // Weaker signals: the full word "malayalam"/"english" only, to avoid
        // short-token false positives like "ML" or "EN" inside channel names.
        for (text in listOfNotNull(groupTitle, name)) {
            when {
                text.contains("malayalam", ignoreCase = true) -> return ChannelLanguage.MALAYALAM
                text.contains("english", ignoreCase = true) -> return ChannelLanguage.ENGLISH
            }
        }
        return ChannelLanguage.UNKNOWN
    }
}
