package com.vistara.iptv.zap

enum class ZapDirection { NEXT, PREVIOUS }

/** Picks the channel to switch to. Pure Kotlin, JVM-testable. */
object ZapLogic {

    /**
     * Key of the channel to switch to, or null when there is nowhere to go.
     *
     * Wraps around the ends. Channels for which [skip] is true (dead streams) are passed over, and
     * the current channel is never returned. If [currentKey] is not in [keys], NEXT gives the first
     * channel and PREVIOUS gives the last.
     */
    fun target(
        keys: List<String>,
        currentKey: String,
        direction: ZapDirection,
        skip: (String) -> Boolean = { false },
    ): String? {
        val n = keys.size
        if (n == 0) return null
        val current = keys.indexOf(currentKey)
        val step = if (direction == ZapDirection.NEXT) 1 else -1
        // Start just outside the list when the current channel is missing from it.
        val start = when {
            current >= 0 -> current
            direction == ZapDirection.NEXT -> -1
            else -> n
        }
        for (i in 1..n) {
            val key = keys[Math.floorMod(start + step * i, n)]
            if (key == currentKey) continue
            if (!skip(key)) return key
        }
        return null
    }
}

/**
 * Remembers the channel watched before the current one, for a "last channel" key.
 * Recalling twice swaps back, like a TV remote's last-channel button.
 */
class RecallTracker<T>(private val keyOf: (T) -> String) {
    private var current: T? = null
    private var previous: T? = null

    val canRecall: Boolean get() = previous != null

    /** Call whenever a channel starts playing, whether chosen, zapped to or recalled. */
    fun played(item: T) {
        val c = current
        if (c == null || keyOf(c) != keyOf(item)) {
            previous = c
            current = item
        }
    }

    /** The channel to go back to, or null. Call [played] with it once it starts. */
    fun recall(): T? = previous

    /** Forget everything, e.g. when the user leaves the player. */
    fun clear() {
        current = null
        previous = null
    }
}
