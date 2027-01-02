// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

/** Pure arithmetic for the live monitors, free of Android calls so plain JUnit can test it. */
internal object MonitorLogic {

    /**
     * The growth of a cumulative counter between two reads. Null when either read is negative
     * (TrafficStats.UNSUPPORTED is -1) or when the counter went backwards, which means it was
     * reset (a reboot, an interface restarting). A reset gives one gap, not a guessed figure.
     */
    fun counterDelta(before: Long, after: Long): Long? =
        if (before < 0 || after < 0 || after < before) null else after - before

    /** Units per second over an interval. Null for an empty or backwards interval. */
    fun perSecond(delta: Long, elapsedNanos: Long): Double? =
        if (elapsedNanos <= 0) null else delta / (elapsedNanos / 1e9)

    /** Bytes per second from two cumulative byte counters. */
    fun bytesPerSecond(before: Long, after: Long, elapsedNanos: Long): Double? =
        counterDelta(before, after)?.let { perSecond(it, elapsedNanos) }

    /**
     * CPU time used over an interval as a fraction of one core: 1.0 is one core fully busy, 2.0
     * is two. Takes jiffies (utime plus stime) and the clock tick in Hz. Null when the counter
     * reset or the interval or tick is unusable.
     */
    fun loadFraction(ticksBefore: Long, ticksAfter: Long, clockTick: Long, elapsedNanos: Long): Double? {
        if (clockTick <= 0) return null
        val delta = counterDelta(ticksBefore, ticksAfter) ?: return null
        return perSecond(delta, elapsedNanos)?.div(clockTick)
    }

    /** The "Threads:" line of /proc/self/status. Null when it is missing or not a number. */
    fun threadCount(status: String): Int? = status.lineSequence()
        .firstOrNull { it.startsWith("Threads:") }?.substringAfter(':')?.trim()?.toIntOrNull()

    /** A value as a fraction of a maximum, capped at 1.5. Null for an unknown or non-positive maximum. */
    /** A maximum frequency of zero or less is a misread; null lets the graph use the highest seen instead. */
    fun plausibleMax(khz: Long): Long? = khz.takeIf { it > 0 }

    fun fractionOf(value: Long?, max: Long?): Float? =
        if (value == null || max == null || max <= 0) null else (value.toFloat() / max).coerceIn(0f, 1.5f)

    /**
     * The axis for a graph: the smallest and largest value, padded by a twentieth, or widened to
     * one unit when they are equal. With [fromZero] the bottom stays at zero when every value is
     * positive. Null when there is nothing to draw.
     */
    fun axisRange(values: Collection<Float?>, fromZero: Boolean): ClosedFloatingPointRange<Float>? {
        val present = values.filterNotNull()
        if (present.isEmpty()) return null
        var lo = present.min()
        var hi = present.max()
        if (hi - lo < 1e-6f) { lo -= 0.5f; hi += 0.5f }
        val pad = (hi - lo) * 0.05f
        return (if (fromZero && lo >= 0f) 0f else lo - pad)..(hi + pad)
    }
}
