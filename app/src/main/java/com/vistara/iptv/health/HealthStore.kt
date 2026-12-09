package com.vistara.iptv.health

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Persists probe results per stream URL in a small JSON file. */
class HealthStore(context: Context) {

    private val file = File(context.applicationContext.filesDir, "stream_health.json")

    fun load(): Map<String, ChannelHealth> = try {
        if (!file.exists()) {
            emptyMap()
        } else {
            val root = JSONObject(file.readText())
            buildMap {
                for (url in root.keys()) {
                    val o = root.getJSONObject(url)
                    put(
                        url,
                        ChannelHealth(
                            status = runCatching { HealthStatus.valueOf(o.getString("s")) }
                                .getOrDefault(HealthStatus.UNKNOWN),
                            lastCheckedAt = o.optLong("c"),
                            lastOkAt = o.optLong("o", -1).takeIf { it >= 0 },
                            failures = o.optInt("f"),
                            lastError = o.optString("e").takeIf { it.isNotEmpty() },
                            firstFailureAt = o.optLong("ff", -1).takeIf { it >= 0 },
                            latencyMs = o.optInt("l", -1).takeIf { it >= 0 },
                        ),
                    )
                }
            }
        }
    } catch (e: Exception) {
        // A corrupt file must never crash the app: start fresh.
        emptyMap()
    }

    fun save(data: Map<String, ChannelHealth>) {
        try {
            val root = JSONObject()
            for ((url, h) in data) {
                root.put(
                    url,
                    JSONObject().apply {
                        put("s", h.status.name)
                        put("c", h.lastCheckedAt)
                        h.lastOkAt?.let { put("o", it) }
                        put("f", h.failures)
                        h.lastError?.let { put("e", it) }
                        h.firstFailureAt?.let { put("ff", it) }
                        h.latencyMs?.let { put("l", it) }
                    },
                )
            }
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(root.toString())
                tmp.delete()
            }
        } catch (e: Exception) {
            // Losing a health snapshot is harmless; it is rebuilt by the next probe run.
        }
    }
}
