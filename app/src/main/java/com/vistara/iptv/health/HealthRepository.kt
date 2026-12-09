package com.vistara.iptv.health

import android.content.Context
import com.vistara.iptv.model.StreamTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

class HealthRepository(
    context: Context,
    private val prober: StreamProber = StreamProber(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val store = HealthStore(context)
    private val network = NetworkMonitor(context)

    private val lock = Any()
    private val data = HashMap<String, ChannelHealth>(store.load())
    private var lastPublishAt = 0L

    private val _health = MutableStateFlow<Map<String, ChannelHealth>>(HashMap(data))

    /** Snapshot for the UI. During a probe run it updates about once a second. */
    val health: StateFlow<Map<String, ChannelHealth>> = _health.asStateFlow()

    private val _progress = MutableStateFlow<HealthProgress?>(null)
    val progress: StateFlow<HealthProgress?> = _progress.asStateFlow()

    /** Records the result of a real playback attempt. Published immediately. */
    suspend fun recordPlayback(url: String, result: ProbeResult) = withContext(Dispatchers.IO) {
        // Failures while the phone has no network say nothing about the stream.
        if (result is ProbeResult.Failed && !network.isOnline()) return@withContext
        record(url, result)
        flush()
    }

    /**
     * Probes every stale URL, favorites first. Bounded concurrency overall and per host,
     * so a playlist full of one CDN is not hammered.
     */
    suspend fun checkAll(prioritized: List<StreamTarget>) = coroutineScope {
        val now = clock()
        val todo = synchronized(lock) { prioritized.filter { HealthPolicy.isStale(data[it.url], now) } }
        if (todo.isEmpty() || !network.isOnline()) return@coroutineScope

        val global = Semaphore(GLOBAL_CONCURRENCY)
        val perHost = ConcurrentHashMap<String, Semaphore>()
        var done = 0
        _progress.value = HealthProgress(0, todo.size)

        try {
            val jobs = todo.map { target ->
                launch(Dispatchers.IO) {
                    val url = target.url
                    val host = hostOf(url)
                    val hostGate = perHost.getOrPut(host) { Semaphore(PER_HOST_CONCURRENCY) }
                    global.withPermit {
                        hostGate.withPermit {
                            ensureActive()
                            val result = prober.probe(url, target.headers)
                            // Connectivity dropped mid-run: do not blame the streams.
                            val skip = result is ProbeResult.Failed && !network.isOnline()
                            if (!skip) record(url, result)
                        }
                    }
                    val finished = synchronized(lock) { ++done }
                    if (finished % 10 == 0 || finished == todo.size) {
                        _progress.value = HealthProgress(finished, todo.size)
                    }
                }
            }
            jobs.forEach { it.join() }
        } finally {
            _progress.value = null
            flush()
        }
    }

    private fun record(url: String, result: ProbeResult) {
        val now = clock()
        synchronized(lock) {
            data[url] = HealthPolicy.next(data[url], result, now)
            if (now - lastPublishAt >= PUBLISH_INTERVAL_MS) publishLocked(now)
        }
    }

    private fun flush() {
        val snapshot = synchronized(lock) {
            publishLocked(clock())
            HashMap(data)
        }
        store.save(snapshot)
    }

    private fun publishLocked(now: Long) {
        lastPublishAt = now
        _health.value = HashMap(data)
    }

    /**
     * Drops results not checked for [maxAgeMs] so the file does not grow forever. Age-based, not
     * playlist-based: results for other sources must survive switching sources.
     */
    fun pruneOlderThan(maxAgeMs: Long) {
        val cutoff = clock() - maxAgeMs
        val removed = synchronized(lock) {
            val changed = data.values.removeAll { it.lastCheckedAt < cutoff }
            if (changed) publishLocked(clock())
            changed
        }
        if (removed) flush()
    }

    private fun hostOf(url: String): String =
        url.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()

    private companion object {
        const val GLOBAL_CONCURRENCY = 12
        const val PER_HOST_CONCURRENCY = 2
        const val PUBLISH_INTERVAL_MS = 1_000L
    }
}
