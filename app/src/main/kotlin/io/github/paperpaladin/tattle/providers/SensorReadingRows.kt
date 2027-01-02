// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

private const val ACTIVITY_RECOGNITION = "android.permission.ACTIVITY_RECOGNITION"
private const val BODY_SENSORS = "android.permission.BODY_SENSORS"

// The health permission is a constant of android.health.connect.HealthPermissions (API 34), and is
// spelled out here so no newer class is loaded on an older device.
private const val READ_HEART_RATE = "android.permission.health.READ_HEART_RATE"

/**
 * The runtime permission a sensor type needs, or null. Step counter and detector need
 * ACTIVITY_RECOGNITION from API 29. Heart rate needs BODY_SENSORS up to Android 15 and
 * READ_HEART_RATE from Android 16, for an app that targets 36 or later (this app targets 37).
 * The specification names only BODY_SENSORS; the Android 16 behaviour-change page and the sensor
 * HAL page (docs/android-docs-audit.md, inventory row 2) say otherwise, so the audit is followed.
 */
internal fun sensorPermissionFor(type: Int): String? = when {
    (type == 18 || type == 19) && Build.VERSION.SDK_INT >= 29 -> ACTIVITY_RECOGNITION
    type == 21 -> if (Build.VERSION.SDK_INT >= 36) READ_HEART_RATE else BODY_SENSORS
    else -> null
}

private fun sensorGranted(context: Context, permission: String) =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private const val SOURCE_EVENTS = "SensorEventCallback.onSensorChanged(SensorEvent), after SensorManager.registerListener(listener, sensor, SENSOR_DELAY_FASTEST, handler)"

/**
 * The one-shot readings of one sensor: last values, event count, measured and requested rate, and
 * additional-info frames. `snapshot` failing gives Blocked on every row, with the exception text.
 */
internal fun sensorReadingFields(
    context: Context, index: Int, s: Sensor, snapshot: Result<SensorSnapshot>,
): List<Field> {
    val permission = sensorPermissionFor(s.type)
    val access = if (permission == null) Access.None else Access.RuntimePermission(permission)
    fun label(row: Int) = sensorLabel(context, index, s, row)
    fun id(key: String) = "sensor.$index.$key"

    // Why a sensor has no reading at all, or null when it was registered.
    fun blocker(snap: SensorSnapshot): FieldValue? = when {
        permission != null && !sensorGranted(context, permission) -> FieldValue.NeedsPermission(permission)
        else -> snap.refused[s]?.let { FieldValue.Unavailable(it) }
    }

    fun quiet(snap: SensorSnapshot): FieldValue = FieldValue.Unavailable(
        when (s.reportingMode) {
            Sensor.REPORTING_MODE_ON_CHANGE ->
                "no event in ${snap.windowMs} ms: an on-change sensor reports only when its value changes"
            Sensor.REPORTING_MODE_SPECIAL_TRIGGER -> "no event in ${snap.windowMs} ms: a special-trigger sensor reports only on its trigger"
            else -> "no event in ${snap.windowMs} ms from a continuous sensor"
        },
    )

    return listOf(
        field(id("values"), label(R.string.sensor_values), SOURCE_EVENTS + ", SensorEvent.values", access) {
            val snap = snapshot.getOrThrow()
            blocker(snap) ?: snap.samples[s]?.last?.let { v ->
                SensorLogic.formatValues(s.type, v).let { (text, unit) -> FieldValue.Ok(text, unit) }
            } ?: quiet(snap)
        },
        field(id("events"), label(R.string.sensor_events), SOURCE_EVENTS, access) {
            val snap = snapshot.getOrThrow()
            blocker(snap) ?: FieldValue.Ok((snap.samples[s]?.count ?: 0).toString(), "events in ${snap.windowMs} ms")
        },
        field(id("rate"), label(R.string.sensor_measured_rate), "$SOURCE_EVENTS, SensorEvent.timestamp of the first and last event", access) {
            val snap = snapshot.getOrThrow()
            blocker(snap) ?: run {
                val sample = snap.samples[s] ?: return@run quiet(snap)
                SensorLogic.measuredHz(sample.count, sample.firstNs, sample.lastNs)
                    ?.let { FieldValue.Ok(SensorLogic.oneDecimal(it), "Hz") }
                    ?: FieldValue.Unavailable(context.getString(R.string.na_event_in_ms_so_no, sample.count.toString(), snap.windowMs.toString()))
            }
        },
        field(id("requested_rate"), label(R.string.sensor_requested_rate), "SensorManager.SENSOR_DELAY_FASTEST, Sensor.getMinDelay()") {
            val max = SensorLogic.maxHz(s.minDelay)?.let { ", the sensor's minimum delay allows ${SensorLogic.oneDecimal(it)} Hz" } ?: ""
            "SENSOR_DELAY_FASTEST (0 µs between events), or 200 Hz where Android refuses that$max"
        },
        field(id("additional_info_frames"), label(R.string.sensor_additional_info_frames), "SensorEventCallback.onSensorAdditionalInfo(SensorAdditionalInfo)", access) {
            val snap = snapshot.getOrThrow()
            blocker(snap) ?: run {
                val sample = snap.samples[s]
                when {
                    !s.isAdditionalInfoSupported && (sample?.frameCount ?: 0) == 0 ->
                        FieldValue.Unavailable(context.getString(R.string.na_the_sensor_does_not_report))
                    sample == null || sample.frameCount == 0 ->
                        FieldValue.Unavailable(context.getString(R.string.na_the_sensor_supports_additional_info, snap.windowMs.toString()))
                    else -> {
                        val more = sample.frameCount - sample.frames.size
                        FieldValue.Ok(sample.frames.joinToString("\n") + if (more > 0) "\n+$more more frames" else "")
                    }
                }
            }
        },
    )
}

/** Compass heading and altitude, worked out from the last values the window collected. */
internal fun sensorDerivedFields(context: Context, sensors: List<Sensor>, snapshot: Result<SensorSnapshot>): List<Field> {
    // The last values of the first sensor of this type that delivered any.
    fun last(snap: SensorSnapshot, type: Int): FloatArray? =
        sensors.firstOrNull { it.type == type && snap.samples[it]?.last != null }?.let { snap.samples[it]?.last }

    return listOf(
        field(
            "sensor.derived.heading", context.getString(R.string.sensor_heading),
            "SensorManager.getRotationMatrixFromVector() and getOrientation() on TYPE_ROTATION_VECTOR, else getRotationMatrix() on TYPE_ACCELEROMETER and TYPE_MAGNETIC_FIELD",
        ) {
            val snap = snapshot.getOrThrow()
            val rotation = last(snap, 11)
            val accel = last(snap, 1)
            val magnet = last(snap, 2)
            val deg: Double?
            val from: String
            if (rotation != null) {
                deg = SensorLogic.headingFromRotationVector(rotation)
                from = "rotation vector"
            } else if (accel != null && magnet != null) {
                deg = SensorLogic.headingFromAccelMagnet(accel, magnet)
                from = "accelerometer and magnetometer"
            } else {
                return@field FieldValue.Unavailable(context.getString(R.string.na_needs_a_rotation_vector_sensor))
            }
            if (deg == null) FieldValue.Unavailable(context.getString(R.string.na_gave_no_usable_direction, from))
            else FieldValue.Ok(SensorLogic.oneDecimal(deg), "° from magnetic north ($from)")
        },
        field(
            "sensor.derived.altitude", context.getString(R.string.sensor_altitude),
            "SensorManager barometric formula (as getAltitude) on TYPE_PRESSURE, reference 1013.25 hPa",
        ) {
            val snap = snapshot.getOrThrow()
            val p = last(snap, 6)?.firstOrNull()
                ?: return@field FieldValue.Unavailable(context.getString(R.string.na_no_pressure_sensor_delivered_an))
            FieldValue.Ok(SensorLogic.oneDecimal(SensorLogic.altitudeMetres(p.toDouble())), "m against 1013.25 hPa, so it moves with the weather")
        },
    )
}
