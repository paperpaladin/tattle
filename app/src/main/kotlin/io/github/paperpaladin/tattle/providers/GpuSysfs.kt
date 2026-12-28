// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field
import java.io.File
import java.nio.file.Files
import java.nio.file.Paths

/**
 * GPU clock and load from sysfs. These files are normally readable only by root or the system,
 * so a refusal is the expected result and shows as Blocked with the exact exception. A read
 * that works is tagged as needing no access, a refused one as needing root.
 */
private val kgslRoot = "/sys/class/kgsl/kgsl-3d0"

/** relative path and the unit of its content, null where the file prints its own unit. */
private val kgslFiles = listOf(
    "gpuclk" to "Hz", "max_gpuclk" to "Hz", "gpu_busy_percentage" to null, "gpu_model" to null,
    "devfreq/cur_freq" to "Hz", "devfreq/available_frequencies" to "Hz", "devfreq/governor" to null,
)
private val devfreqFiles = listOf(
    "cur_freq" to "Hz", "min_freq" to "Hz", "max_freq" to "Hz", "available_frequencies" to "Hz", "governor" to null,
)
// Arm Mali kbase driver files. The names differ between driver generations, so a missing one is expected.
private val maliFiles = listOf("gpuinfo" to null, "clock" to "MHz", "utilization" to null, "power_policy" to null, "core_mask" to null)

private val gpuNamePattern = Regex("mali|gpu|kgsl|g3d|pvr|sgpu|adreno|img|rgx", RegexOption.IGNORE_CASE)

private fun idPart(text: String) = text.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_')

/**
 * A missing file belongs to another maker's driver (no kgsl files on a Mali GPU, and the reverse), so it is
 * shown as not present. Only a refusal is marked as needing root.
 */
private fun sorted(row: Field): Field {
    val v = row.value
    if (v !is FieldValue.Blocked) return row.copy(access = Access.None)
    val missing = v.exceptionText.contains("No such file") || v.exceptionText.contains("NoSuchFile")
    return if (missing) row.copy(value = FieldValue.Unavailable("not present on this GPU"), access = Access.None) else row.copy(access = Access.Root)
}

private fun sysfsRow(context: Context, id: String, path: String, unit: String?): Field {
    val row = field(id, context.getString(R.string.gpu_sysfs_n, path), path) {
        val text = File(path).readText().trim()
        if (unit != null && text.isNotEmpty()) FieldValue.Ok(text, unit) else text
    }
    return sorted(row)
}

private fun listing(context: Context, id: String, dir: String, label: Int, keep: (String) -> Boolean): Pair<Field, List<String>> {
    var kept = emptyList<String>()
    val row = field(id, context.getString(label), "Files.newDirectoryStream($dir)") {
        // The directory stream throws the real error (AccessDenied, NoSuchFile), which File.list() hides.
        kept = Files.newDirectoryStream(Paths.get(dir)).use { s -> s.map { it.fileName.toString() }.filter(keep).sorted() }
        kept.joinToString(", ").ifEmpty { "no matching entry" }
    }
    return sorted(row) to kept
}

internal fun gpuSysfsFields(context: Context): List<Field> {
    val out = ArrayList<Field>()
    for ((file, unit) in kgslFiles) {
        out += sysfsRow(context, "gpu.freq.kgsl.${idPart(file)}", "$kgslRoot/$file", unit)
    }
    val (devfreqRow, devfreq) = listing(context, "gpu.freq.devfreq", "/sys/class/devfreq", R.string.gpu_devfreq_list) { gpuNamePattern.containsMatchIn(it) }
    out += devfreqRow
    for (name in devfreq) {
        for ((file, unit) in devfreqFiles) {
            out += sysfsRow(context, "gpu.freq.devfreq.${idPart(name)}.$file", "/sys/class/devfreq/$name/$file", unit)
        }
    }
    val (platformRow, mali) = listing(context, "gpu.freq.mali", "/sys/devices/platform", R.string.gpu_mali_list) { it.contains("mali", ignoreCase = true) }
    out += platformRow
    for (name in mali) {
        for ((file, unit) in maliFiles) {
            out += sysfsRow(context, "gpu.freq.mali.${idPart(name)}.$file", "/sys/devices/platform/$name/$file", unit)
        }
    }
    return out
}
