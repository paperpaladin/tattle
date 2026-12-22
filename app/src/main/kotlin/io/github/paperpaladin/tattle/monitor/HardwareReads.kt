// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.BatteryLogic
import io.github.paperpaladin.tattle.providers.BatterySettings
import java.io.File

/** The battery, thermal and GPU reads of one tick. Holds only caches of what was found on the first try. */
internal class HardwareReads(private val app: Context) {

    /** What the battery reads of one tick found. */
    class Battery(
        val currentRaw: Int?, val currentMa: Double?, val voltageMv: Int?, val powerW: Double?,
        val celsius: Double?, val percent: Double?, val charging: Boolean?,
    )

    private fun s(id: Int, vararg args: Any) = app.getString(id, *args)

    fun battery(log: ReadLog): Battery {
        val sticky: Intent? = log.read(SampleKey.BATTERY) {
            app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: throw Unreadable(s(R.string.monitor_reason_no_sticky))
        }
        val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val voltage = log.read(SampleKey.VOLTAGE) {
            val mv = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
            if (mv <= 0) throw Unreadable(s(R.string.monitor_reason_no_voltage))
            mv
        }
        val celsius = log.read(SampleKey.BATTERY_TEMP) {
            val tenths = sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
            if (tenths == Int.MIN_VALUE) throw Unreadable(s(R.string.monitor_reason_no_sticky))
            BatteryLogic.tenthsToCelsius(tenths)
        }
        val percent = log.read(SampleKey.BATTERY) {
            BatteryLogic.percent(sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1, sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1)
        }
        val raw = log.read(SampleKey.CURRENT) {
            val manager = app.getSystemService(BatteryManager::class.java) ?: throw Unreadable(s(R.string.monitor_reason_no_service, "BatteryManager"))
            // MIN_VALUE is how a target of API 28 or later is told "not supported".
            manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).takeIf { it != Int.MIN_VALUE }
                ?: throw Unreadable(s(R.string.monitor_reason_unsupported))
        }
        // Unit and sign are guessed afresh each tick unless the user has set them in the app settings.
        // A guessed reading near the 20 mA threshold can flip unit between ticks; setting it fixes that.
        val ma = raw?.let { BatterySettings.milliamps(app, it, status) }
        val watts = log.read(SampleKey.POWER) {
            if (ma == null) throw Unreadable(log.reasons()[SampleKey.CURRENT].orEmpty())
            if (voltage == null) throw Unreadable(log.reasons()[SampleKey.VOLTAGE].orEmpty())
            BatteryLogic.watts(ma, voltage)
        }
        return Battery(raw, ma, voltage, watts, celsius, percent, if (status < 0) null else status == 2 || status == 5)
    }

    fun thermalStatus(log: ReadLog): Int? = log.read(SampleKey.THERMAL_STATUS) {
        if (Build.VERSION.SDK_INT < 29) throw Unreadable(s(R.string.monitor_reason_api, 29, Build.VERSION.SDK_INT))
        (app.getSystemService(PowerManager::class.java) ?: throw Unreadable(s(R.string.monitor_reason_no_service, "PowerManager"))).currentThermalStatus
    }

    fun thermalHeadroom(log: ReadLog): Float? = log.read(SampleKey.HEADROOM) {
        if (Build.VERSION.SDK_INT < 30) throw Unreadable(s(R.string.monitor_reason_api, 30, Build.VERSION.SDK_INT))
        val pm = app.getSystemService(PowerManager::class.java) ?: throw Unreadable(s(R.string.monitor_reason_no_service, "PowerManager"))
        pm.getThermalHeadroom(0).takeIf { !it.isNaN() } ?: throw Unreadable(s(R.string.monitor_reason_nan))
    }

    private val zoneIndexes: List<Int> by lazy {
        // Zone 0 is tried by name when the listing is refused, as the thermal screen does.
        runCatching { File("/sys/class/thermal").list()?.mapNotNull(BatteryLogic::thermalZoneIndex)?.sorted() }
            .getOrNull().orEmpty().ifEmpty { listOf(0) }
    }
    private val zoneNames = HashMap<Int, String>()

    // A zone the system refuses stays refused, and every further try is one more denial in the system log.
    private val refusedZones = HashSet<Int>()
    private var zoneRefusal: Exception? = null

    fun zones(log: ReadLog): List<ZoneTemp> = log.read(SampleKey.ZONES) {
        var firstFailure: Exception? = null
        val out = zoneIndexes.filter { it !in refusedZones }.mapNotNull { n ->
            try {
                val dir = "/sys/class/thermal/thermal_zone$n"
                val name = zoneNames[n] ?: (runCatching { File("$dir/type").readText().trim() }.getOrNull().orEmpty()
                    .ifEmpty { "thermal_zone$n" }).also { zoneNames[n] = it }
                val text = File("$dir/temp").readText()
                ZoneTemp(name, BatteryLogic.thermalZoneCelsius(text) ?: throw Unreadable(s(R.string.monitor_reason_parse)))
            } catch (e: Exception) {
                if (e.message?.contains("EACCES") == true) {
                    refusedZones += n
                    if (zoneRefusal == null) zoneRefusal = e
                }
                if (firstFailure == null) firstFailure = e
                null
            }
        }
        if (out.isEmpty()) throw firstFailure ?: zoneRefusal ?: Unreadable(s(R.string.monitor_reason_no_path))
        out
    }.orEmpty()

    private val gpuFiles: List<String> by lazy {
        val named = Regex("mali|gpu|kgsl|g3d|pvr|sgpu|adreno|img|rgx", RegexOption.IGNORE_CASE)
        val devfreq = runCatching { File("/sys/class/devfreq").list()?.filter { named.containsMatchIn(it) }?.sorted() }
            .getOrNull().orEmpty().map { "/sys/class/devfreq/$it/cur_freq" }
        listOf("/sys/class/kgsl/kgsl-3d0/gpuclk", "/sys/class/kgsl/kgsl-3d0/devfreq/cur_freq") + devfreq
    }
    private var gpuWorking: String? = null

    /** The GPU clock in Hz from the first file that reads, trying the one that worked last time first. */
    fun gpuHz(log: ReadLog): Long? = log.read(SampleKey.GPU) {
        var firstFailure: Exception? = null
        for (path in listOfNotNull(gpuWorking) + gpuFiles) {
            try {
                val hz = File(path).readText().trim().toLong()
                gpuWorking = path
                return@read hz
            } catch (e: Exception) {
                if (firstFailure == null) firstFailure = e
            }
        }
        gpuWorking = null
        val first = firstFailure
        throw if (first == null) Unreadable(s(R.string.monitor_reason_no_path))
        else Unreadable(s(R.string.monitor_reason_gpu_tried, "${first.javaClass.simpleName}: ${first.message}", gpuFiles.size))
    }
}
