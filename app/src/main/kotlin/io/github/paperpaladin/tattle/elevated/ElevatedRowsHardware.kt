// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.providers.FingerprintHash
import java.util.Locale

private const val CPU_INTERVAL_MS = 300

private fun percent(fraction: Double) = String.format(Locale.ROOT, "%.1f %%", fraction * 100)

/**
 * System-wide and per-core CPU load from /proc/stat, which an ordinary app cannot read. One command reads the file,
 * sleeps 300 ms and reads it again, so the interval is measured inside one shell and does not include the time
 * it takes to start a process.
 */
internal fun cpuLoadRows(run: ElevatedRun): List<Field> {
    val context = run.context
    var load = emptyMap<String, Double?>()
    val source = "cat /proc/stat, $CPU_INTERVAL_MS ms apart"
    val total = run.row("elevated.cpu.load.total", context.getString(R.string.elevated_cpu_total), source) {
        val out = run.text("cat /proc/stat; sleep 0.3; echo ====; cat /proc/stat")
        val parts = out.split("\n====\n")
        require(parts.size == 2) { "the two /proc/stat reads could not be told apart" }
        load = cpuLoad(parseProcStat(parts[0]), parseProcStat(parts[1]))
        val all = load["cpu"] ?: throw IllegalStateException("no usable aggregate cpu line in /proc/stat")
        context.getString(R.string.elevated_cpu_value, percent(all), CPU_INTERVAL_MS)
    }
    val cores = load.filterKeys { it != "cpu" }.map { (name, fraction) ->
        run.row("elevated.cpu.load.$name", context.getString(R.string.elevated_cpu_core, name), source) {
            if (fraction == null) FieldValue.Unavailable("no change in the counters between the two reads")
            else context.getString(R.string.elevated_cpu_value, percent(fraction), CPU_INTERVAL_MS)
        }
    }
    return listOf(total) + cores
}

/** Every thermal zone, in one command: its type and temperature. */
internal fun thermalRows(run: ElevatedRun): List<Field> {
    val context = run.context
    var zones = emptyList<ThermalZone>()
    val command = "for z in /sys/class/thermal/thermal_zone*; do [ -e \"\$z\" ] || continue; echo \"zone \${z##*/} \$(cat \$z/type)\"; echo \"temp \${z##*/} \$(cat \$z/temp)\"; done"
    val summary = run.row("elevated.thermal.summary", context.getString(R.string.elevated_thermal_summary), "/sys/class/thermal/thermal_zone*/type and temp") {
        zones = parseThermal(run.text(command))
        context.resources.getQuantityString(R.plurals.elevated_thermal_count, zones.size, zones.size)
    }
    val ids = FingerprintHash.uniqueIds("elevated.thermal.zone", zones.map { it.zone })
    return listOf(summary) + zones.mapIndexed { i, z ->
        run.row(ids[i], context.getString(R.string.elevated_thermal_zone, z.zone, z.type.ifEmpty { "?" }), "/sys/class/thermal/${z.zone}/temp") {
            z.celsius?.let { FieldValue.Ok(String.format(Locale.ROOT, "%.1f", it), "°C") } ?: FieldValue.Unavailable("temp could not be read")
        }
    }
}

// The same files providers/GpuSysfs.kt tries without access, copied because that list is private there.
private const val KGSL = "/sys/class/kgsl/kgsl-3d0"
private val kgslFiles = listOf("gpuclk", "max_gpuclk", "gpu_busy_percentage", "gpu_model", "devfreq/cur_freq", "devfreq/available_frequencies", "devfreq/governor")
private val gpuNameGlobs = listOf("*mali*", "*gpu*", "*kgsl*", "*g3d*", "*pvr*", "*sgpu*", "*adreno*", "*img*", "*rgx*")
private const val DEVFREQ_FILES = "cur_freq min_freq max_freq available_frequencies governor"
private const val MALI_FILES = "gpuinfo clock utilization power_policy core_mask"

/** The kgsl, devfreq and Mali sysfs files of the GPU section, read together in one command. */
internal fun gpuSysfsRows(run: ElevatedRun): List<Field> {
    val context = run.context
    val kgsl = kgslFiles.joinToString(" ") { "$KGSL/$it" }
    val cases = gpuNameGlobs.joinToString("|")
    val command = "for f in $kgsl; do echo \"== \$f\"; cat \$f 2>&1; done; " +
        "for d in /sys/class/devfreq/*; do case \"\${d##*/}\" in $cases) for n in $DEVFREQ_FILES; do echo \"== \$d/\$n\"; cat \$d/\$n 2>&1; done;; esac; done; " +
        // A glob that matches nothing stays literal, so it is skipped; and a loop exits with its last command's
        // status, so without the closing true a phone with no Mali GPU failed the whole read.
        "for d in /sys/devices/platform/*mali*; do [ -e \"\$d\" ] || continue; for n in $MALI_FILES; do echo \"== \$d/\$n\"; cat \$d/\$n 2>&1; done; done; true"
    var read = emptyList<Pair<String, String>>()
    var tried = 0
    val summary = run.row("elevated.gpu.summary", context.getString(R.string.elevated_gpu_summary), "cat on the kgsl, devfreq and Mali files") {
        val blocks = parseCatBlocks(run.text(command))
        tried = blocks.size
        read = blocks.filter { !catFailed(it.second) && it.second.isNotEmpty() }
        context.resources.getQuantityString(R.plurals.elevated_gpu_count, tried, read.size, tried)
    }
    val ids = FingerprintHash.uniqueIds("elevated.gpu.file", read.map { it.first.removePrefix("/sys/") })
    return listOf(summary) + read.mapIndexed { i, (path, content) ->
        run.row(ids[i], context.getString(R.string.elevated_gpu_file, path), path) { content }
    }
}
