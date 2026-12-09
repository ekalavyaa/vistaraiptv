package com.vistara.iptv.playlist

import org.json.JSONObject

/** Reads and writes [SourceMeta] as a small JSON object. Bad data gives null, never a crash. */
object MetaCodec {

    fun encode(meta: SourceMeta): String = JSONObject().apply {
        meta.etag?.let { put("etag", it) }
        meta.lastModified?.let { put("lm", it) }
        put("checkedAt", meta.checkedAt)
    }.toString()

    fun decode(text: String?): SourceMeta? {
        if (text.isNullOrBlank()) return null
        return try {
            val o = JSONObject(text)
            if (!o.has("checkedAt")) return null
            SourceMeta(
                etag = o.optString("etag").takeIf { it.isNotEmpty() },
                lastModified = o.optString("lm").takeIf { it.isNotEmpty() },
                checkedAt = o.getLong("checkedAt"),
            )
        } catch (e: Exception) {
            null
        }
    }
}
