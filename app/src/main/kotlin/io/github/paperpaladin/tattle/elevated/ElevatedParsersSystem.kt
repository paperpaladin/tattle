// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import io.github.paperpaladin.tattle.monitor.MonitorLogic

/** One "cpu" or "cpuN" line of /proc/stat: the busy and total jiffies (the counters tick at the kernel's USER_HZ). */
data class CpuTicks(val name: String, val busy: Long, val total: Long)

/**
 * The aggregate and per-core lines of /proc/stat. Idle time is idle plus iowait; everything else counts as busy.
 * Guest time is already inside user and nice, so the guest columns are left out of the total.
 */
fun parseProcStat(text: String): List<CpuTicks> = text.lineSequence().mapNotNull { line ->
    val parts = line.trim().split(Regex("\\s+"))
    if (parts.size < 5 || !Regex("cpu\\d*").matches(parts[0])) return@mapNotNull null
    val n = parts.drop(1).take(8).map { it.toLongOrNull() ?: return@mapNotNull null }
    val idle = n[3] + n.getOrElse(4) { 0 }
    val total = n.sum()
    CpuTicks(parts[0], total - idle, total)
}.toList()

/** Busy share of each line between two reads, 0.0 to 1.0, by name. A counter that went backwards gives null. */
fun cpuLoad(before: List<CpuTicks>, after: List<CpuTicks>): Map<String, Double?> {
    val earlier = before.associateBy { it.name }
    return after.associate { now ->
        val then = earlier[now.name]
        val load = if (then == null) null else {
            val total = MonitorLogic.counterDelta(then.total, now.total)
            val busy = MonitorLogic.counterDelta(then.busy, now.busy)
            if (total == null || busy == null || total == 0L) null else busy.toDouble() / total
        }
        now.name to load
    }
}

/** One thermal zone: its sysfs name, its type string and its temperature in degrees Celsius (null if unreadable). */
data class ThermalZone(val zone: String, val type: String, val celsius: Double?)

/**
 * Parses the output of one shell command that prints, for each zone, a line "zone <name> <type>" and then
 * "temp <name> <value>": `for z in /sys/class/thermal/thermal_zone*; do echo "zone ${z##*/} $(cat $z/type)";
 * echo "temp ${z##*/} $(cat $z/temp)"; done`. The kernel reports millidegrees; values above 1000 are divided.
 */
fun parseThermal(text: String): List<ThermalZone> {
    val types = LinkedHashMap<String, String>()
    val temps = HashMap<String, Double?>()
    for (line in text.lineSequence()) {
        val parts = line.trim().split(Regex("\\s+"), limit = 3)
        if (parts.size < 2) continue
        when (parts[0]) {
            "zone" -> types[parts[1]] = parts.getOrElse(2) { "" }
            "temp" -> temps[parts[1]] = parts.getOrNull(2)?.trim()?.toDoubleOrNull()?.let { if (kotlin.math.abs(it) >= 1000) it / 1000 else it }
        }
    }
    return types.map { (zone, type) -> ThermalZone(zone, type, temps[zone]) }
}

/** One line of `ps -A -o PID,USER,RSS,NAME`. RSS is in kilobytes. */
data class ProcessRow(val pid: Int, val user: String, val rssKb: Long, val name: String)

/** Parses ps output, skipping the header and any line that does not have a numeric pid and RSS. */
fun parsePs(text: String): List<ProcessRow> = text.lineSequence().mapNotNull { line ->
    val parts = line.trim().split(Regex("\\s+"), limit = 4)
    if (parts.size < 4) return@mapNotNull null
    val pid = parts[0].toIntOrNull() ?: return@mapNotNull null
    val rss = parts[2].toLongOrNull() ?: return@mapNotNull null
    ProcessRow(pid, parts[1], rss, parts[3].trim())
}.toList()

/** The [count] processes with the largest resident set, largest first. */
fun topByRss(rows: List<ProcessRow>, count: Int): List<ProcessRow> = rows.sortedByDescending { it.rssKb }.take(count)

/** The first [n] lines of [text], and how many lines there were in all. */
fun firstLines(text: String, n: Int): Pair<String, Int> {
    val lines = text.lines().let { if (it.lastOrNull() == "") it.dropLast(1) else it }
    return lines.take(n).joinToString("\n") to lines.size
}
