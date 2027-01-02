// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

import android.content.Context
import android.hardware.display.DisplayManager
import android.net.TrafficStats
import android.system.Os
import android.system.OsConstants
import android.view.Display
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.CpuLogic
import io.github.paperpaladin.tattle.providers.MemoryLogic
import io.github.paperpaladin.tattle.providers.cpuCoreIndexes
import java.io.File

/**
 * Produces one [Sample] per call to [sample]. It keeps the previous counters, so it must be used
 * from one thread at a time. Every read is wrapped: a failure is a null and a reason, never a throw.
 */
internal class Sampler(context: Context) {
    private val app = context.applicationContext
    private val hardware = HardwareReads(app)

    private fun s(id: Int, vararg args: Any) = app.getString(id, *args)

    private var previousNanos = 0L
    private var previousTicks: Long? = null
    private var previousNet: LongArray? = null

    private val coreIndexes: List<Int> by lazy { runCatching { cpuCoreIndexes() }.getOrDefault(emptyList()) }
    private val coreMax = HashMap<Int, Long>()

    // The refusal is read once and kept: it does not change while the app runs.
    private val systemLoadReason: String by lazy {
        try {
            File("/proc/stat").bufferedReader().use { it.readLine() }
            s(R.string.monitor_reason_system_readable)
        } catch (e: Exception) {
            s(R.string.monitor_reason_system_refused, "${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun readKhz(path: String): Long = File(path).readText().trim().toLong()

    fun sample(): Sample {
        val log = ReadLog()
        val nowNanos = System.nanoTime()
        val elapsed = nowNanos - previousNanos
        val first = previousNanos == 0L

        var coreError: Exception? = null
        val khz = coreIndexes.map { n ->
            try {
                readKhz("/sys/devices/system/cpu/cpu$n/cpufreq/scaling_cur_freq")
            } catch (e: Exception) {
                if (coreError == null) coreError = e
                null
            }
        }
        val maxes = coreIndexes.map { n ->
            coreMax[n] ?: try {
                MonitorLogic.plausibleMax(readKhz("/sys/devices/system/cpu/cpu$n/cpufreq/cpuinfo_max_freq"))?.also { coreMax[n] = it }
            } catch (e: Exception) {
                null
            }
        }
        if (khz.all { it == null }) log.fail(SampleKey.CORES, coreError ?: Unreadable(s(R.string.monitor_reason_no_path)))

        val ticks = log.read(SampleKey.SELF_LOAD) {
            CpuLogic.selfCpuTicks(File("/proc/self/stat").readText()) ?: throw Unreadable(s(R.string.monitor_reason_parse))
        }
        val load = log.read(SampleKey.SELF_LOAD) {
            val before = previousTicks
            if (ticks == null) throw Unreadable(log.reasons()[SampleKey.SELF_LOAD].orEmpty())
            if (before == null || first) throw Unreadable(s(R.string.monitor_reason_first_reading))
            MonitorLogic.loadFraction(before, ticks, Os.sysconf(OsConstants._SC_CLK_TCK), elapsed)
                ?: throw Unreadable(s(R.string.monitor_reason_first_reading))
        }
        previousTicks = ticks
        log.note(SampleKey.SYSTEM_LOAD, systemLoadReason)

        val mem = log.read(SampleKey.RAM) {
            MemoryLogic.parseMeminfo(File("/proc/meminfo").readText()).associate { it.name to it.value }
        }
        fun line(key: String, name: String): Long? = log.read(key) {
            mem?.get(name) ?: throw Unreadable(log.reasons()[SampleKey.RAM] ?: s(R.string.monitor_reason_no_line, name))
        }
        val total = line(SampleKey.RAM, "MemTotal")
        val available = line(SampleKey.RAM, "MemAvailable")
        val swapTotal = line(SampleKey.SWAP, "SwapTotal")
        val swapFree = line(SampleKey.SWAP, "SwapFree")
        if (swapTotal == 0L) log.note(SampleKey.SWAP, s(R.string.monitor_reason_no_swap))

        val battery = hardware.battery(log)

        val net = log.read(SampleKey.NET) {
            longArrayOf(
                TrafficStats.getTotalRxBytes(), TrafficStats.getTotalTxBytes(),
                TrafficStats.getMobileRxBytes(), TrafficStats.getMobileTxBytes(),
            )
        }
        val before = previousNet
        fun rate(i: Int, key: String): Double? = log.read(key) {
            val now = net?.get(i) ?: throw Unreadable(log.reasons()[SampleKey.NET].orEmpty())
            if (before == null) throw Unreadable(s(R.string.monitor_reason_first_reading))
            MonitorLogic.bytesPerSecond(before[i], now, elapsed) ?: throw Unreadable(s(R.string.monitor_reason_unsupported))
        }
        val rx = rate(0, SampleKey.NET)
        val tx = rate(1, SampleKey.NET)
        val mobileRx = rate(2, SampleKey.MOBILE)
        val mobileTx = rate(3, SampleKey.MOBILE)
        previousNet = net

        val refresh = log.read(SampleKey.REFRESH) {
            val manager = app.getSystemService(DisplayManager::class.java) ?: throw Unreadable(s(R.string.monitor_reason_no_service, "DisplayManager"))
            (manager.getDisplay(Display.DEFAULT_DISPLAY) ?: throw Unreadable(s(R.string.monitor_reason_no_display))).refreshRate
        }

        previousNanos = nowNanos
        return Sample(
            timeMillis = System.currentTimeMillis(),
            coreKhz = khz, coreMaxKhz = maxes,
            selfLoad = load, systemLoad = null,
            ramTotal = total, ramAvailable = available, ramUsed = if (total != null && available != null) total - available else null,
            swapTotal = swapTotal, swapFree = swapFree,
            currentRaw = battery.currentRaw, currentMa = battery.currentMa, voltageMv = battery.voltageMv, powerW = battery.powerW,
            batteryC = battery.celsius, batteryPercent = battery.percent, charging = battery.charging,
            thermalStatus = hardware.thermalStatus(log), thermalHeadroom = hardware.thermalHeadroom(log), zones = hardware.zones(log),
            rxBps = rx, txBps = tx, mobileRxBps = mobileRx, mobileTxBps = mobileTx,
            gpuHz = hardware.gpuHz(log), refreshHz = refresh,
            reasons = log.reasons(),
        )
    }
}
