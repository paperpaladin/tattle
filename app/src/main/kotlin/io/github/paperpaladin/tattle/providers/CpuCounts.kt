// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.PowerManager
import android.system.Os
import android.system.OsConstants
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Levels checked against the SDK's api-versions.xml (android-37.2) in December 2026, and they
// match the inventory: Os.sysconf and OsConstants 21, PowerManager.isSustainedPerformanceModeSupported 24,
// Build.SOC_MANUFACTURER and SOC_MODEL 31, PerformanceHintManager 31. The inventory says
// "preferred update rate"; the method is getPreferredUpdateRateNanos() and returns nanoseconds.
// None of these needs a permission and none changed for targetSdk 37.

/** Processor counts and the platform's performance hints. */
internal fun cpuCountFields(context: Context): List<Field> = listOf(
    // Can be lower than the configured count while the kernel keeps cores offline.
    field("cpu.count.available", context.getString(R.string.cpu_count_available), "Runtime.availableProcessors()") {
        Runtime.getRuntime().availableProcessors()
    },
    field("cpu.count.conf", context.getString(R.string.cpu_count_conf), "Os.sysconf(OsConstants._SC_NPROCESSORS_CONF)",
        stability = Stability.PERMANENT_HARDWARE) {
        Os.sysconf(OsConstants._SC_NPROCESSORS_CONF)
    },
    field("cpu.count.online", context.getString(R.string.cpu_count_online), "Os.sysconf(OsConstants._SC_NPROCESSORS_ONLN)") {
        Os.sysconf(OsConstants._SC_NPROCESSORS_ONLN)
    },
    field("cpu.sustained_performance", context.getString(R.string.cpu_sustained),
        "PowerManager.isSustainedPerformanceModeSupported()", minSdk = 24) {
        context.getSystemService(PowerManager::class.java).isSustainedPerformanceModeSupported
    },
    field("cpu.perf_hint_rate", context.getString(R.string.cpu_hint_rate),
        "PerformanceHintManager.getPreferredUpdateRateNanos()", minSdk = 31) {
        val manager = context.getSystemService(PerformanceHintManager::class.java)
            ?: return@field FieldValue.Unavailable(context.getString(R.string.na_the_performancehintmanager_service_is_not))
        val nanos = manager.preferredUpdateRateNanos
        if (nanos <= 0) FieldValue.Unavailable(context.getString(R.string.na_the_device_reported, nanos.toString())) else FieldValue.Ok(nanos.toString(), "ns")
    },
)

// No SoC lookup table is bundled. The licence of every candidate is unconfirmed (see the
// report that came with this change), so the name, vendor, process node and GPU rows say so
// rather than guess. ro.board.platform and the other board properties are already in the
// device tab, and the cpuinfo Hardware line is in this tab.
/** SoC rows: what the system reports, then four rows that need a table Tattle does not have. */
internal fun cpuSocFields(context: Context): List<Field> = listOf(
    field("soc.summary", context.getString(R.string.soc_summary), "Build.SOC_MANUFACTURER, Build.SOC_MODEL",
        stability = Stability.PERMANENT_HARDWARE, minSdk = 31) {
        // The two values are the same ones the device tab shows as build.soc_manufacturer and build.soc_model.
        val known = listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL).filter { it != Build.UNKNOWN && it.isNotBlank() }
        if (known.isEmpty()) FieldValue.Unavailable(context.getString(R.string.na_both_values_are_unknown)) else known.joinToString(" ")
    },
) + listOf(
    "name" to R.string.soc_name, "vendor" to R.string.soc_vendor,
    "process" to R.string.soc_process, "gpu" to R.string.soc_gpu,
).map { (key, label) ->
    field("soc.$key", context.getString(label), "no source: bundled SoC table") {
        FieldValue.Unavailable(context.getString(R.string.soc_no_table))
    }
}
