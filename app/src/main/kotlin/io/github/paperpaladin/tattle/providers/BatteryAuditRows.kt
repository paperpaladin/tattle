// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.DropBoxManager
import android.os.HardwarePropertiesManager
import android.os.OutcomeReceiver
import android.os.PowerMonitor
import android.os.PowerMonitorReadings
import android.os.health.HealthStats
import android.os.health.SystemHealthManager
import android.os.health.UidHealthStats
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

// Audit rows 25, 26 and 84 (docs/audit-status.md). One line adds this to batteryFields():
//     ... + powerSupplyFields() + thermalZoneFields() + batteryAuditRows(context)
//
// SystemHealthManager.takeMyUidSnapshot() (API 24) is the app's own record and has no permission.
// getSupportedPowerMonitors and getPowerMonitorReadings (API 35) are asynchronous: the second call is made from
// the first one's callback, and the two share one wait of at most 500 ms. The reference states no permission.
// HardwarePropertiesManager (API 24) answers only to a device owner or the current VR listener, and
// DropBoxManager.getNextEntry needs READ_DROPBOX_DATA and PACKAGE_USAGE_STATS (annotations.zip). Both are
// attempted so that the refusal is shown.

private const val POWER_WAIT_MS = 500L
private val powerExecutor = Executor { it.run() }

private class PowerAnswers {
    val latch = CountDownLatch(1)
    val supported = AtomicReference<Result<String>?>(null)
    val readings = AtomicReference<Result<String>?>(null)
}

@RequiresApi(35)
private fun powerMonitorText(list: List<PowerMonitor>, readings: PowerMonitorReadings?): String =
    list.joinToString("; ") { m ->
        val kind = if (m.type == PowerMonitor.POWER_MONITOR_TYPE_CONSUMER) "consumer" else "measurement"
        val energy = readings?.let { auditEnergyText(it.getConsumedEnergy(m)) ?: "unavailable" }
        "${m.name} ($kind)" + (energy?.let { ": $it" } ?: "")
    }

@RequiresApi(35)
private fun startPowerMonitors(context: Context, a: PowerAnswers) {
    try {
        val manager = context.getSystemService(SystemHealthManager::class.java)
        manager.getSupportedPowerMonitors(powerExecutor) { list ->
            a.supported.set(runCatching { if (list.isEmpty()) "none" else powerMonitorText(list, null) })
            if (list.isEmpty()) {
                a.readings.set(Result.success("none"))
                a.latch.countDown()
                return@getSupportedPowerMonitors
            }
            try {
                manager.getPowerMonitorReadings(
                    list, powerExecutor,
                    object : OutcomeReceiver<PowerMonitorReadings, RuntimeException> {
                        override fun onResult(result: PowerMonitorReadings) {
                            a.readings.set(runCatching { powerMonitorText(list, result) })
                            a.latch.countDown()
                        }

                        override fun onError(error: RuntimeException) {
                            a.readings.set(Result.failure(error))
                            a.latch.countDown()
                        }
                    },
                )
            } catch (t: Throwable) {
                a.readings.set(Result.failure(t))
                a.latch.countDown()
            }
        }
    } catch (t: Throwable) {
        a.supported.set(Result.failure(t))
        a.readings.set(Result.failure(t))
        a.latch.countDown()
    }
}

private fun HealthStats.measure(key: Int): Long? = if (hasMeasurement(key)) getMeasurement(key) else null

private fun uidStatsText(stats: HealthStats, vararg parts: Pair<String, Int>): String =
    parts.joinToString(", ") { (name, key) -> "$name ${stats.measure(key) ?: "not recorded"}" }

internal fun batteryAuditRows(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val snapshot = runCatching { context.getSystemService(SystemHealthManager::class.java).takeMyUidSnapshot() }
    fun uid(id: String, label: Int, vararg parts: Pair<String, Int>) =
        field("battery.uid_stats.$id", s(label), "SystemHealthManager.takeMyUidSnapshot(), UidHealthStats") {
            uidStatsText(snapshot.getOrThrow(), *parts)
        }

    val rows = mutableListOf<Field>()
    rows += uid(
        "cpu_time", R.string.audit_uid_cpu,
        "user ms" to UidHealthStats.MEASUREMENT_USER_CPU_TIME_MS, "system ms" to UidHealthStats.MEASUREMENT_SYSTEM_CPU_TIME_MS,
    )
    rows += uid(
        "network_bytes", R.string.audit_uid_network,
        "Wi-Fi received" to UidHealthStats.MEASUREMENT_WIFI_RX_BYTES, "Wi-Fi sent" to UidHealthStats.MEASUREMENT_WIFI_TX_BYTES,
        "mobile received" to UidHealthStats.MEASUREMENT_MOBILE_RX_BYTES, "mobile sent" to UidHealthStats.MEASUREMENT_MOBILE_TX_BYTES,
        "Bluetooth received" to UidHealthStats.MEASUREMENT_BLUETOOTH_RX_BYTES, "Bluetooth sent" to UidHealthStats.MEASUREMENT_BLUETOOTH_TX_BYTES,
    )
    rows += uid(
        "radio_time", R.string.audit_uid_radio,
        "Wi-Fi running ms" to UidHealthStats.MEASUREMENT_WIFI_RUNNING_MS, "mobile received ms" to UidHealthStats.MEASUREMENT_MOBILE_RX_MS,
        "mobile sent ms" to UidHealthStats.MEASUREMENT_MOBILE_TX_MS, "Bluetooth received ms" to UidHealthStats.MEASUREMENT_BLUETOOTH_RX_MS,
    )
    rows += field("battery.uid_stats.wakelocks", s(R.string.audit_uid_wakelocks), "SystemHealthManager.takeMyUidSnapshot(), TIMERS_WAKELOCKS_PARTIAL") {
        // getTimers throws for a key the snapshot does not hold, which is the case when no wakelock was taken.
        val stats = snapshot.getOrThrow()
        val key = UidHealthStats.TIMERS_WAKELOCKS_PARTIAL
        val timers = if (stats.hasTimers(key)) stats.getTimers(key) else emptyMap()
        if (timers.isEmpty()) "none held" else timers.entries.joinToString(", ") { "${it.key} ${it.value.time} ms" }
    }

    val power = PowerAnswers()
    var powerFailure: Throwable? = null
    if (android.os.Build.VERSION.SDK_INT >= 35) {
        try {
            startPowerMonitors(context, power)
            power.latch.await(POWER_WAIT_MS, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            powerFailure = t
        }
    }
    fun powerAnswer(slot: AtomicReference<Result<String>?>): Any {
        powerFailure?.let { throw it }
        return slot.get()?.getOrThrow() ?: FieldValue.Unavailable(s(R.string.audit_power_no_answer))
    }
    rows += field(
        "battery.power_monitors.supported", s(R.string.audit_power_supported),
        "SystemHealthManager.getSupportedPowerMonitors(Executor, Consumer), API 35", minSdk = 35,
    ) { powerAnswer(power.supported) }
    rows += field(
        "battery.power_monitors.readings", s(R.string.audit_power_readings),
        "SystemHealthManager.getPowerMonitorReadings(List, Executor, OutcomeReceiver), API 35", minSdk = 35,
    ) { powerAnswer(power.readings) }

    rows += field(
        "battery.hardware_properties.cpu_temperatures", s(R.string.audit_hw_temperatures),
        "HardwarePropertiesManager.getDeviceTemperatures(DEVICE_TEMPERATURE_CPU, TEMPERATURE_CURRENT)", access = Access.Shizuku,
    ) {
        context.getSystemService(HardwarePropertiesManager::class.java)
            .getDeviceTemperatures(HardwarePropertiesManager.DEVICE_TEMPERATURE_CPU, HardwarePropertiesManager.TEMPERATURE_CURRENT)
            .joinToString(", ")
    }
    rows += field(
        "battery.hardware_properties.fan_speeds", s(R.string.audit_hw_fans), "HardwarePropertiesManager.getFanSpeeds()", access = Access.Shizuku,
    ) { context.getSystemService(HardwarePropertiesManager::class.java).fanSpeeds.joinToString(", ") }
    rows += field(
        "battery.dropbox.next_entry", s(R.string.audit_dropbox), "DropBoxManager.getNextEntry(\"system_app_crash\", 0)", access = Access.Shizuku,
    ) {
        val entry = context.getSystemService(DropBoxManager::class.java).getNextEntry("system_app_crash", 0)
        try {
            if (entry == null) FieldValue.Unavailable(s(R.string.audit_dropbox_none)) else "entry at ${entry.timeMillis}"
        } finally {
            entry?.close()
        }
    }
    return rows
}
