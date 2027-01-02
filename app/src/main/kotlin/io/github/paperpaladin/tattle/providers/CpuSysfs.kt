// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.system.Os
import android.system.OsConstants
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.io.File
import java.io.IOException

// Per-core kernel files an ordinary app may or may not read. Each path is its own attempted
// read and the row shows the content or the exact exception. Which files open differs by
// kernel, OEM and SELinux policy, and an offline core hides its cpufreq directory, so the
// result on this device is the finding. None of these reads is tied to a permission.
// Frequencies are in kHz (Documentation/admin-guide/pm/cpufreq.rst). Core frequencies, cache
// sizes and the cluster layout are hardware fingerprint inputs: PERMANENT_HARDWARE.

private const val CPU = "/sys/devices/system/cpu"

private fun readTrimmed(path: String): String = File(path).readText().trim()

// One sysfs file, shown as text, or with a unit when it holds one number.
private fun cpuFileRow(
    id: String, path: String, unit: String? = null, stability: Stability? = null,
    show: (String) -> Any? = { it },
): Field = field(id, path, path, stability = stability) {
    val text = readTrimmed(path)
    if (unit != null && text.toLongOrNull() != null) FieldValue.Ok(text, unit) else show(text)
}

/** possible, present, online and offline: the kernel's own lists of cores. */
internal fun cpuGlobalListFields(): List<Field> =
    listOf(
        "possible" to Stability.PERMANENT_HARDWARE, "present" to Stability.PERMANENT_HARDWARE,
        "online" to null, "offline" to null,
    ).map { (name, stability) -> cpuFileRow("cpu.list.$name", "$CPU/$name", stability = stability) }

/**
 * Which core numbers to show rows for. The first list that can be read wins: the kernel's "present" list (cores
 * that exist, offline ones too), then "possible", which some MediaTek, Unisoc and emulator kernels pad with cores
 * that do not exist, then the cpuN directories, then a plain count from sysconf.
 */
internal fun cpuCoreIndexes(): List<Int> {
    for (list in listOf("present", "possible")) {
        runCatching { CpuLogic.parseCpuList(readTrimmed("$CPU/$list")) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
    }
    File(CPU).list()?.mapNotNull { Regex("cpu(\\d+)").matchEntire(it)?.groupValues?.get(1)?.toInt() }
        ?.sorted()?.takeIf { it.isNotEmpty() }?.let { return it }
    val count = runCatching { Os.sysconf(OsConstants._SC_NPROCESSORS_CONF).toInt() }.getOrDefault(Runtime.getRuntime().availableProcessors())
    return (0 until count.coerceIn(1, 256)).toList()
}

/** Each core's maximum frequency and cluster id, with null where a file could not be read. */
/** Under 10 MHz is no real core's top speed: some emulators report 2 kHz. Such a value is taken as not reported. */
private fun plausibleKhz(khz: Long) = khz >= 10_000

internal fun cpuReadCores(indexes: List<Int>): List<CpuCore> {
    // A core the kernel has taken offline loses its cpufreq and topology folders, and then showed as a cluster of
    // its own with no maximum. Its cpufreq policy still lists it in related_cpus, beside the maximum.
    val policyMax = HashMap<Int, Long>()
    runCatching { File("$CPU/cpufreq").listFiles { f -> f.name.startsWith("policy") }.orEmpty() }.getOrDefault(emptyArray()).forEach { p ->
        runCatching {
            val max = readTrimmed("${p.path}/cpuinfo_max_freq").toLong().takeIf(::plausibleKhz) ?: return@runCatching
            CpuLogic.parseCpuList(readTrimmed("${p.path}/related_cpus").split(Regex("\\s+")).joinToString(",")).forEach { policyMax[it] = max }
        }
    }
    return indexes.map { n ->
        CpuCore(
            n,
            runCatching { readTrimmed("$CPU/cpu$n/cpufreq/cpuinfo_max_freq").toLong() }.getOrNull()?.takeIf(::plausibleKhz) ?: policyMax[n],
            runCatching { readTrimmed("$CPU/cpu$n/topology/cluster_id").toInt() }.getOrNull(),
        )
    }
}

/** The summary row: cores grouped into clusters. */
internal fun cpuClusterField(context: Context, cores: List<CpuCore>): Field =
    field("cpu.clusters", context.getString(R.string.cpu_clusters), "$CPU/cpuN/cpufreq/cpuinfo_max_freq, $CPU/cpuN/topology/cluster_id",
        stability = Stability.PERMANENT_HARDWARE) {
        if (cores.all { it.maxKhz == null && it.clusterId == null }) {
            FieldValue.Unavailable(context.getString(R.string.cpu_clusters_unknown))
        } else {
            CpuLogic.clusters(cores).map(CpuLogic::clusterText)
        }
    }

/** All sysfs rows for one core. */
internal fun cpuCoreFields(context: Context, n: Int): List<Field> {
    val base = "$CPU/cpu$n"
    val freq = "$base/cpufreq"
    val topo = "$base/topology"
    return listOf(
        cpuFileRow("cpu.$n.online", "$base/online", show = { if (it == "1") "online" else if (it == "0") "offline" else it }),
        cpuFileRow("cpu.$n.min_freq", "$freq/cpuinfo_min_freq", "kHz", Stability.PERMANENT_HARDWARE),
        cpuFileRow("cpu.$n.max_freq", "$freq/cpuinfo_max_freq", "kHz", Stability.PERMANENT_HARDWARE),
        cpuFileRow("cpu.$n.cur_freq", "$freq/scaling_cur_freq", "kHz"),
        cpuFileRow("cpu.$n.governor", "$freq/scaling_governor"),
        // The list of steps the governor may pick from; it differs between models of one SoC.
        cpuFileRow("cpu.$n.available_frequencies", "$freq/scaling_available_frequencies", "kHz", Stability.PERMANENT_HARDWARE),
        cpuTimeInStateRow(context, n, "$freq/stats/time_in_state"),
        cpuFileRow("cpu.$n.cluster_id", "$topo/cluster_id", stability = Stability.PERMANENT_HARDWARE),
        cpuFileRow("cpu.$n.core_siblings", "$topo/core_siblings", stability = Stability.PERMANENT_HARDWARE),
        cpuFileRow("cpu.$n.core_siblings_list", "$topo/core_siblings_list", stability = Stability.PERMANENT_HARDWARE),
        cpuFileRow("cpu.$n.package_id", "$topo/physical_package_id", stability = Stability.PERMANENT_HARDWARE),
        cpuFileRow("cpu.$n.core_id", "$topo/core_id", stability = Stability.PERMANENT_HARDWARE),
    ) + cpuCacheFields(context, n, "$base/cache")
}

private fun cpuTimeInStateRow(context: Context, n: Int, path: String): Field = field("cpu.$n.time_in_state", path, path) {
    val rows = CpuLogic.parseTimeInState(readTrimmed(path))
    if (rows.isEmpty()) FieldValue.Unavailable(context.getString(R.string.na_no_frequency_lines_in_the)) else CpuLogic.timeInStateLines(rows)
}

// The listing row, then one row for each indexN directory in it. If the listing is refused,
// index0 is tried by name so there is always one direct attempt.
private fun cpuCacheFields(context: Context, n: Int, dir: String): List<Field> {
    var names = emptyList<String>()
    val listing = field("cpu.$n.cache", "$dir/", "File(\"$dir\").list()") {
        names = (File(dir).list() ?: throw IOException("list() returned null: not a directory, or not readable"))
            .filter { Regex("index\\d+").matches(it) }.sortedBy { it.removePrefix("index").toInt() }
        if (names.isEmpty()) FieldValue.Unavailable(context.getString(R.string.na_no_indexn_entries)) else "${names.size} levels: ${names.joinToString(", ")}"
    }
    return listOf(listing) + names.ifEmpty { listOf("index0") }.map { index ->
        val path = "$dir/$index"
        field("cpu.$n.cache.$index", "$path/{level,type,size}", "$path/level, type, size, shared_cpu_list",
            stability = Stability.PERMANENT_HARDWARE) {
            val level = readTrimmed("$path/level")
            val type = readTrimmed("$path/type")
            val size = readTrimmed("$path/size")
            val shown = CpuLogic.cacheBytes(size)?.let(CpuLogic::cacheSize) ?: size
            // The sharing list is a bonus: a cache whose size opens but whose list does not still shows.
            val shared = runCatching { readTrimmed("$path/shared_cpu_list") }.getOrNull()?.takeIf { it.isNotEmpty() }
            "L$level $type, $shown" + (shared?.let { ", shared by cpu $it" } ?: "")
        }
    }
}
