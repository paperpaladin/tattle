// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.io.File

private const val CPUINFO = "/proc/cpuinfo"

/** Reads and parses the file once. SystemFiles already shows the raw text, so only parsed rows come from here. */
internal fun cpuReadInfo(): Result<CpuInfo> = runCatching { CpuInfoParser.parse(File(CPUINFO).readText()) }

/** /proc/cpuinfo as structured rows: the Hardware line, then each processor's core, codes and BogoMIPS, then the flags. */
internal fun cpuInfoFields(context: Context, info: Result<CpuInfo>): List<Field> {
    val parsed = info.getOrNull()
        ?: return listOf(field("cpu.cpuinfo", CPUINFO, CPUINFO) { info.getOrThrow() })
    val hardware = field("cpu.cpuinfo.hardware", context.getString(R.string.cpu_hardware), "$CPUINFO, \"Hardware\" line",
        stability = Stability.PERMANENT_HARDWARE) {
        parsed.hardware ?: FieldValue.Unavailable("no Hardware line in the file (x86 kernels and many recent arm64 kernels do not print one)")
    }
    val perCore = parsed.processors.flatMap { p ->
        val n = p.index
        val arm = p.get("CPU implementer") != null
        listOf(
            field("cpu.$n.core", context.getString(R.string.cpu_core_n, n), "$CPUINFO, \"CPU implementer\" and \"CPU part\" decoded by Tattle's table",
                stability = Stability.PERMANENT_HARDWARE) {
                val imp = p.implementer
                val part = p.part
                if (imp != null && part != null) CpuCoreNames.describe(imp, part)
                else p.get("model name") ?: FieldValue.Unavailable("no \"CPU implementer\", \"CPU part\" or \"model name\" line for this processor")
            },
            // The Arm and x86 rows below only apply to their own kind of block.
            if (arm) field("cpu.$n.midr", context.getString(R.string.cpu_midr_n, n), "$CPUINFO, \"CPU implementer\", \"CPU variant\", \"CPU part\", \"CPU revision\"",
                stability = Stability.PERMANENT_HARDWARE) {
                val imp = p.get("CPU implementer")
                "implementer $imp, variant ${p.get("CPU variant") ?: "?"}, part ${p.get("CPU part") ?: "?"}, revision ${p.get("CPU revision") ?: "?"}"
            } else null,
            if (arm) field("cpu.$n.bogomips", context.getString(R.string.cpu_bogomips_n, n), "$CPUINFO, \"BogoMIPS\"") {
                val v = p.get("BogoMIPS") ?: return@field FieldValue.Unavailable("no BogoMIPS line for this processor")
                FieldValue.Ok(v, "BogoMIPS")
            } else null,
            if (!arm) field("cpu.$n.x86", context.getString(R.string.cpu_x86_n, n), "$CPUINFO, \"vendor_id\", \"cpu family\", \"model\", \"stepping\"",
                stability = Stability.PERMANENT_HARDWARE) {
                val vendor = p.get("vendor_id") ?: "unknown vendor"
                "$vendor, family ${p.get("cpu family") ?: "?"}, model ${p.get("model") ?: "?"}, stepping ${p.get("stepping") ?: "?"}" +
                    (p.get("cache size")?.let { ", cache $it" } ?: "")
            } else null,
        ).filterNotNull()
    }
    val features = field("cpu.cpuinfo.features", context.getString(R.string.cpu_cpuinfo_features), "$CPUINFO, \"Features\" or \"flags\" lines",
        stability = Stability.PERMANENT_HARDWARE) {
        parsed.allFeatures.sorted()
    }
    return listOf(hardware) + perCore + features
}
