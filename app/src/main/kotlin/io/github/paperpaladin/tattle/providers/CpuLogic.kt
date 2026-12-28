// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import java.util.Locale

/** One core as far as sysfs would tell us. Null means the file could not be read. */
internal data class CpuCore(val index: Int, val maxKhz: Long?, val clusterId: Int?)

/** Pure logic for the CPU section, kept free of Android calls so plain JUnit can test it. */
internal object CpuLogic {

    /** Kernel cpu list syntax such as "0-3,6": the sysfs files possible, present, online, offline, core_siblings_list. */
    fun parseCpuList(text: String): List<Int> {
        val out = sortedSetOf<Int>()
        for (part in text.trim().split(',')) {
            if (part.isBlank()) continue
            val range = part.trim().split('-')
            val from = range[0].toIntOrNull() ?: return emptyList()
            val to = if (range.size > 1) range[1].toIntOrNull() ?: return emptyList() else from
            if (to < from || to - from > 4095) return emptyList()
            for (i in from..to) out += i
        }
        return out.toList()
    }

    /** "0-3, 5" back from a sorted list. */
    fun formatCpuList(cpus: List<Int>): String {
        if (cpus.isEmpty()) return ""
        val parts = mutableListOf<String>()
        var start = cpus[0]
        var prev = start
        for (c in cpus.drop(1) + Int.MIN_VALUE) {
            if (c == prev + 1) { prev = c; continue }
            parts += if (start == prev) "$start" else "$start-$prev"
            start = c; prev = c
        }
        return parts.joinToString(", ")
    }

    /**
     * Groups cores into clusters by cluster id (when sysfs gives one) and maximum frequency.
     * Cores of one cluster share a frequency domain, so they share a maximum; cores with no
     * frequency file are grouped by cluster id alone. Result is sorted by frequency, slowest first.
     */
    // ponytail: two clusters with the same id-less maximum frequency merge into one group. The
    // cpufreq policy directories (related_cpus) would separate them; add that read if it matters.
    fun clusters(cores: List<CpuCore>): List<List<CpuCore>> {
        // An offline core has no topology folder, so no cluster id. It joins the online cores of the same maximum
        // when they all share one id, instead of showing as a cluster of its own.
        val idByMax = cores.filter { it.clusterId != null && it.maxKhz != null }.groupBy { it.maxKhz }
            .mapValues { (_, same) -> same.map { it.clusterId }.distinct().singleOrNull() }
        return cores.groupBy { (it.clusterId ?: it.maxKhz?.let(idByMax::get) ?: -1) to (it.maxKhz ?: -1L) }.values
            .sortedWith(compareBy({ it[0].maxKhz ?: Long.MAX_VALUE }, { it[0].index }))
    }

    /** "cpu0-3 at 1804 MHz", for one cluster. */
    fun clusterText(cluster: List<CpuCore>): String {
        val cpus = "cpu" + formatCpuList(cluster.map { it.index }.sorted()).replace(", ", ", cpu")
        val khz = cluster[0].maxKhz ?: return "$cpus, maximum frequency unknown"
        return "$cpus at ${mhz(khz)} MHz maximum"
    }

    fun mhz(khz: Long): String = if (khz % 1000 == 0L) "${khz / 1000}" else String.format(Locale.ROOT, "%.1f", khz / 1000.0)

    data class TimeInState(val khz: Long, val ticks: Long)

    /** Lines of "frequency_khz ticks", where a tick is 10 ms (the cpufreq stats documentation). Bad lines are skipped. */
    fun parseTimeInState(text: String): List<TimeInState> = text.lines().mapNotNull { line ->
        val p = line.trim().split(Regex("\\s+"))
        if (p.size != 2) null else {
            val khz = p[0].toLongOrNull()
            val ticks = p[1].toLongOrNull()
            if (khz == null || ticks == null) null else TimeInState(khz, ticks)
        }
    }

    /** One line per frequency: "1804 MHz: 12.3 s (45.0%)". Frequencies with no time are listed last as a count. */
    fun timeInStateLines(rows: List<TimeInState>): List<String> {
        val total = rows.sumOf { it.ticks }
        val used = rows.filter { it.ticks > 0 }
        val lines = used.map {
            val share = if (total > 0) it.ticks * 100.0 / total else 0.0
            String.format(Locale.ROOT, "%s MHz: %.1f s (%.1f%%)", mhz(it.khz), it.ticks / 100.0, share)
        }
        val idle = rows.size - used.size
        return if (idle > 0) lines + "$idle more with no time recorded" else lines
    }

    /** "32K" or "2M" as the cache `size` file prints it, to bytes. Null when it is not that shape. */
    fun cacheBytes(text: String): Long? {
        val t = text.trim().uppercase()
        val factor = when {
            t.endsWith("K") -> 1024L
            t.endsWith("M") -> 1024L * 1024
            t.endsWith("G") -> 1024L * 1024 * 1024
            else -> 1L
        }
        return (if (factor == 1L) t else t.dropLast(1)).toLongOrNull()?.times(factor)
    }

    /** "32 KiB", "1.5 MiB", "512 B". */
    fun cacheSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 && bytes % (1024 * 1024) == 0L -> "${bytes / (1024 * 1024)} MiB"
        bytes >= 1024 * 1024 -> String.format(Locale.ROOT, "%.1f MiB", bytes / (1024.0 * 1024))
        bytes >= 1024 && bytes % 1024 == 0L -> "${bytes / 1024} KiB"
        bytes >= 1024 -> String.format(Locale.ROOT, "%.1f KiB", bytes / 1024.0)
        else -> "$bytes B"
    }

    /** utime and stime, in clock ticks, from one /proc/self/stat line. Null when the line is malformed. */
    fun selfCpuTicks(stat: String): Long? {
        // The second field is the command name in brackets and may hold spaces, so cut after the last ")".
        val rest = stat.substringAfterLast(')', "").trim().split(' ')
        // rest[0] is field 3 (state), so utime (field 14) is rest[11] and stime (field 15) is rest[12].
        val utime = rest.getOrNull(11)?.toLongOrNull() ?: return null
        val stime = rest.getOrNull(12)?.toLongOrNull() ?: return null
        return utime + stime
    }

    /** Own-process load over an interval, as a percentage of one core. Null when the interval is empty. */
    fun loadPercent(ticksBefore: Long, ticksAfter: Long, clockTick: Long, elapsedNanos: Long): Double? {
        if (clockTick <= 0 || elapsedNanos <= 0) return null
        val cpuSeconds = (ticksAfter - ticksBefore).toDouble() / clockTick
        return cpuSeconds / (elapsedNanos / 1e9) * 100.0
    }

    /** Both sources, side by side: whether cpu_features and /proc/cpuinfo list the same flag. */
    fun flagComparison(native: Boolean, inCpuinfo: Boolean): String = when {
        native && inCpuinfo -> "detected, and listed in /proc/cpuinfo"
        native -> "detected, not listed in /proc/cpuinfo"
        inCpuinfo -> "not detected, but listed in /proc/cpuinfo"
        else -> "not detected, not listed in /proc/cpuinfo"
    }

    /** Parses cpu_features' key=value lines. Later duplicates win. */
    fun parseNative(text: String): Map<String, String> =
        text.lines().filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
}
