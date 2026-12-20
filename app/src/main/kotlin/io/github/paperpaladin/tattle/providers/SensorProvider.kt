// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorDirectChannel
import android.hardware.SensorManager
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

private const val HIGH_SAMPLING_RATE_SENSORS = "android.permission.HIGH_SAMPLING_RATE_SENSORS"

/**
 * Tab 11, sensors. The list, the privacy toggles and the manager facts need no permission. The
 * readings come from one shared 400 ms window (see sensorTakeSnapshot), so the whole tab takes a
 * little over that. Step counter, step detector and heart rate need a runtime permission and show
 * it instead of a value. API levels were checked against the developer.android.com reference and
 * api-versions.xml of platform 37.2 in December 2026.
 *
 * Later milestone: live graphs. None here.
 */
fun sensorFields(context: Context): List<Field> {
    val manager = runCatching {
        context.getSystemService(SensorManager::class.java) ?: throw IllegalStateException("SensorManager is not available")
    }
    // Dynamic sensors (API 24) are not in the TYPE_ALL list, so they are appended with later indexes.
    val lists = runCatching {
        val m = manager.getOrThrow()
        m.getSensorList(Sensor.TYPE_ALL) to m.getDynamicSensorList(Sensor.TYPE_ALL)
    }
    val sensors = lists.getOrNull()?.let { it.first + it.second }.orEmpty()

    val snapshot = runCatching {
        val m = manager.getOrThrow()
        // A sensor that needs a runtime permission is not registered until it is granted.
        val skip = sensors.mapNotNull { s ->
            sensorPermissionFor(s.type)?.takeIf { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                ?.let { s to "permission $it is not granted" }
        }.toMap()
        sensorTakeSnapshot(m, sensors, skip)
    }

    val perSensor = sensors.flatMapIndexed { i, s ->
        sensorInfoFields(context, i, s) + sensorReadingFields(context, i, s, snapshot)
    }
    return sensorSummaryFields(context, manager, lists, sensors) +
        sensorRateCapFields(context) +
        sensorPrivacyFields(context) +
        sensorDerivedFields(context, sensors, snapshot) +
        field("sensor.calibration_note", context.getString(R.string.sensor_calibration_label), "docs/fingerprint-coverage.md, source Z") {
            context.getString(R.string.sensor_calibration_note)
        } +
        sensorAuditRows(context) +
        perSensor
}

private fun sensorSummaryFields(
    context: Context, manager: Result<SensorManager>, lists: Result<Pair<List<Sensor>, List<Sensor>>>, sensors: List<Sensor>,
): List<Field> = listOf(
    field("sensor.count", context.getString(R.string.sensor_count), "SensorManager.getSensorList(TYPE_ALL), getDynamicSensorList(TYPE_ALL)") {
        val (fixed, dynamic) = lists.getOrThrow()
        FieldValue.Ok("${fixed.size + dynamic.size}", "sensors (${fixed.size} built in, ${dynamic.size} dynamic)")
    },
    field("sensor.dynamic_discovery", context.getString(R.string.sensor_dynamic_discovery), "SensorManager.isDynamicSensorDiscoverySupported()") {
        if (manager.getOrThrow().isDynamicSensorDiscoverySupported) "yes" else "no"
    },
    field(
        "sensor.direct_summary", context.getString(R.string.sensor_direct_summary),
        "Sensor.isDirectChannelTypeSupported(), Sensor.getHighestDirectReportRateLevel()",
    ) {
        lists.getOrThrow()
        val file = sensors.count { it.isDirectChannelTypeSupported(SensorDirectChannel.TYPE_MEMORY_FILE) }
        val buffer = sensors.count { it.isDirectChannelTypeSupported(SensorDirectChannel.TYPE_HARDWARE_BUFFER) }
        val top = sensors.maxOfOrNull { it.highestDirectReportRateLevel } ?: 0
        "$file sensors support a MemoryFile channel, $buffer a HardwareBuffer channel. Highest rate level: ${SensorLogic.directRateName(top)}"
    },
)

// The 200 Hz cap. It follows the target SDK, not only the device, so the row shows both inputs.
// Without the permission and with the microphone toggle off the cap also applies even with the
// permission granted (sensors_overview, quoted in docs/android-docs-audit.md, inventory row 1).
private fun sensorRateCapFields(context: Context): List<Field> = listOf(
    field(
        "sensor.rate_cap", context.getString(R.string.sensor_rate_cap),
        "ApplicationInfo.targetSdkVersion, Build.VERSION.SDK_INT, Context.checkSelfPermission(HIGH_SAMPLING_RATE_SENSORS)",
        Access.NormalPermission(HIGH_SAMPLING_RATE_SENSORS),
    ) {
        val granted = context.checkSelfPermission(HIGH_SAMPLING_RATE_SENSORS) == PackageManager.PERMISSION_GRANTED
        val target = context.applicationInfo.targetSdkVersion
        val capped = SensorLogic.rateCapApplies(target, Build.VERSION.SDK_INT, granted)
        "Target SDK $target, device SDK ${Build.VERSION.SDK_INT}, HIGH_SAMPLING_RATE_SENSORS " +
            (if (granted) "granted" else "not granted") +
            if (capped) ": motion and position sensors are held to 200 Hz, and asking for the fastest rate is refused with a SecurityException" else ": no 200 Hz cap from these three inputs"
    },
)
