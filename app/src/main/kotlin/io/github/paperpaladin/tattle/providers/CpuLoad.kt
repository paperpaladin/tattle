// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.system.Os
import android.system.OsConstants
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field
import java.io.File
import java.util.Locale

// How long the two /proc/self/stat samples are apart. Long enough for a tick or two at 100 Hz,
// short enough not to hold the section up.
private const val SAMPLE_MILLIS = 100L

// Later milestone: system-wide per-core load from /proc/stat through Shizuku or root. No
// Shizuku code is here yet; the "system" row below says so.
/** Load rows: the refused /proc/stat, this app's own load, and the row that explains why the rest is missing. */
internal fun cpuLoadFields(context: Context): List<Field> = listOf(
    // Blocked for apps since Android 8 (the inventory's claim; the reference does not say). SystemFiles
    // shows the whole file; this row reads the first line, the all-core totals.
    field("cpu.load.proc_stat", context.getString(R.string.cpu_load_proc_stat), "/proc/stat", access = Access.Shizuku) {
        File("/proc/stat").bufferedReader().use { it.readLine() }
    },
    field("cpu.load.self", context.getString(R.string.cpu_load_self), "/proc/self/stat fields 14 and 15 twice, ${SAMPLE_MILLIS} ms apart; Os.sysconf(_SC_CLK_TCK)") {
        val tick = Os.sysconf(OsConstants._SC_CLK_TCK)
        val t0 = System.nanoTime()
        val before = CpuLogic.selfCpuTicks(File("/proc/self/stat").readText()) ?: throw IllegalStateException("cannot parse /proc/self/stat")
        Thread.sleep(SAMPLE_MILLIS)
        val after = CpuLogic.selfCpuTicks(File("/proc/self/stat").readText()) ?: throw IllegalStateException("cannot parse /proc/self/stat")
        val load = CpuLogic.loadPercent(before, after, tick, System.nanoTime() - t0)
            ?: return@field FieldValue.Unavailable(context.getString(R.string.na_no_usable_interval_or_clock))
        FieldValue.Ok(String.format(Locale.ROOT, "%.1f", load), "%")
    },
    field("cpu.load.system", context.getString(R.string.cpu_load_system), "/proc/stat through Shizuku or root (not implemented)", access = Access.Shizuku) {
        FieldValue.Unavailable(context.getString(R.string.cpu_load_system_reason))
    },
    field("cpu.clk_tck", context.getString(R.string.cpu_clk_tck), "Os.sysconf(OsConstants._SC_CLK_TCK)") {
        FieldValue.Ok(Os.sysconf(OsConstants._SC_CLK_TCK).toString(), "Hz")
    },
)
