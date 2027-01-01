// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.pow
import kotlin.math.sqrt

/** Pure logic for the sensors section, kept free of Android calls so plain JUnit can test it. */
internal object SensorLogic {

    private const val TYPE_PRIVATE_BASE = 65536
    private const val PRESSURE_STANDARD = 1013.25

    // Sensor.TYPE_* values, checked against android.jar of platform 37.2. 22 to 27, 32 and 33 are
    // hidden types that appear on some builds; their names come from the AOSP sensor HAL.
    private val typeNames = mapOf(
        1 to "Accelerometer", 2 to "Magnetic field", 3 to "Orientation (deprecated)", 4 to "Gyroscope",
        5 to "Light", 6 to "Pressure", 7 to "Temperature (deprecated)", 8 to "Proximity", 9 to "Gravity",
        10 to "Linear acceleration", 11 to "Rotation vector", 12 to "Relative humidity",
        13 to "Ambient temperature", 14 to "Magnetic field (uncalibrated)", 15 to "Game rotation vector",
        16 to "Gyroscope (uncalibrated)", 17 to "Significant motion", 18 to "Step detector",
        19 to "Step counter", 20 to "Geomagnetic rotation vector", 21 to "Heart rate",
        22 to "Tilt detector (hidden)", 23 to "Wake gesture (hidden)", 24 to "Glance gesture (hidden)",
        25 to "Pick-up gesture (hidden)", 26 to "Wrist tilt gesture (hidden)", 27 to "Device orientation (hidden)",
        28 to "Pose 6DOF", 29 to "Stationary detect", 30 to "Motion detect", 31 to "Heart beat",
        32 to "Dynamic sensor meta (hidden)", 33 to "Additional info (hidden)", 34 to "Low-latency off-body detect",
        35 to "Accelerometer (uncalibrated)", 36 to "Hinge angle", 37 to "Head tracker",
        38 to "Accelerometer (limited axes)", 39 to "Gyroscope (limited axes)",
        40 to "Accelerometer (limited axes, uncalibrated)", 41 to "Gyroscope (limited axes, uncalibrated)",
        42 to "Heading",
    )

    /** Name of a Sensor.TYPE_* value. Vendor types from 65536 up are named by number. */
    fun typeName(type: Int): String = typeNames[type]
        ?: if (type >= TYPE_PRIVATE_BASE) "Vendor type $type (private base + ${type - TYPE_PRIVATE_BASE})" else "Unknown type $type"

    fun reportingModeName(mode: Int): String = when (mode) {
        0 -> "Continuous"
        1 -> "On change"
        2 -> "One-shot"
        3 -> "Special trigger"
        else -> "Unknown ($mode)"
    }

    /** Rate level of a direct channel, with the nominal rate the reference gives. */
    fun directRateName(level: Int): String = when (level) {
        0 -> "RATE_STOP (no direct reports)"
        1 -> "RATE_NORMAL (nominal 50 Hz)"
        2 -> "RATE_FAST (nominal 200 Hz)"
        3 -> "RATE_VERY_FAST (nominal 800 Hz)"
        else -> "Unknown level $level"
    }

    /** SensorAdditionalInfo.TYPE_* values. */
    fun additionalInfoName(type: Int): String = when (type) {
        0 -> "frame begin"
        1 -> "frame end"
        65536 -> "untracked delay"
        65537 -> "internal temperature"
        65538 -> "vec3 calibration"
        65539 -> "sensor placement"
        65540 -> "sampling"
        else -> "type $type"
    }

    /** One value of an event: its axis name and unit (empty when unitless). */
    data class Slot(val axis: String, val unit: String)

    private fun xyz(unit: String) = listOf(Slot("x", unit), Slot("y", unit), Slot("z", unit))
    private fun bias(unit: String) = listOf(Slot("bias x", unit), Slot("bias y", unit), Slot("bias z", unit))
    private fun supported() = listOf(Slot("x supported", ""), Slot("y supported", ""), Slot("z supported", ""))
    private fun one(axis: String, unit: String) = listOf(Slot(axis, unit))
    private val rotation = listOf(Slot("x*sin", ""), Slot("y*sin", ""), Slot("z*sin", ""), Slot("cos", ""), Slot("accuracy", "rad"))

    /** Axis names and units of SensorEvent.values for a type, or null when the type has no documented layout. */
    fun layout(type: Int): List<Slot>? = when (type) {
        1, 9, 10 -> xyz("m/s²")
        2 -> xyz("µT")
        3 -> listOf(Slot("azimuth", "°"), Slot("pitch", "°"), Slot("roll", "°"))
        4 -> xyz("rad/s")
        5 -> one("illuminance", "lx")
        6 -> one("pressure", "hPa")
        7, 13 -> one("temperature", "°C")
        8 -> one("distance", "cm")
        11, 20 -> rotation
        12 -> one("humidity", "%")
        14 -> xyz("µT") + bias("µT")
        15 -> rotation.take(4)
        16 -> xyz("rad/s") + bias("rad/s")
        17, 18, 29, 30 -> one("event", "")
        19 -> one("steps", "steps")
        21 -> one("rate", "bpm")
        31 -> one("confidence", "")
        34 -> one("on body", "")
        35 -> xyz("m/s²") + bias("m/s²")
        36 -> one("angle", "°")
        38 -> xyz("m/s²") + supported()
        39 -> xyz("rad/s") + supported()
        40 -> xyz("m/s²") + bias("m/s²") + supported()
        41 -> xyz("rad/s") + bias("rad/s") + supported()
        42 -> listOf(Slot("heading", "°"), Slot("accuracy", "°"))
        else -> null
    }

    /**
     * Text for the last values of a sensor, and the unit when every value shares one. With a mixed
     * layout each number carries its own unit. A type without a layout (vendor sensors, pose 6DOF,
     * head tracker) is shown raw.
     */
    fun formatValues(type: Int, values: FloatArray): Pair<String, String?> {
        val slots = layout(type) ?: return values.joinToString(", ") { number(it) } to null
        val n = minOf(slots.size, values.size)
        val used = slots.take(n)
        val common = used.map { it.unit }.distinct().singleOrNull()?.takeIf { it.isNotEmpty() }
        val text = used.indices.joinToString(", ") { i ->
            val s = used[i]
            val u = if (common == null && s.unit.isNotEmpty()) " ${s.unit}" else ""
            "${s.axis} ${number(values[i])}$u"
        }
        val extra = if (values.size > n) ", +${values.size - n} more: " + values.drop(n).joinToString(", ") { number(it) } else ""
        return (text + extra) to common
    }

    /** Four significant digits without trailing zeros: 9.80665 gives 9.807. */
    fun number(v: Float): String = when {
        v.isNaN() || v.isInfinite() -> v.toString()
        v == 0f -> "0"
        // %g switches to an exponent from 10000 and keeps four digits, so 65535 lx became "6.554e+04" and a step count lost its units.
        Math.abs(v) >= 10000f && Math.abs(v) < 1e9f -> trimZeros(String.format(Locale.ROOT, "%.2f", v))
        else -> String.format(Locale.ROOT, "%.4g", v).let { if (it.contains('e')) it else trimZeros(it) }
    }

    private fun trimZeros(s: String) = if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s

    /**
     * Event rate from the sensor's own timestamps: the intervals between the first and last event.
     * Null with fewer than two events or no elapsed time.
     */
    fun measuredHz(count: Int, firstNs: Long, lastNs: Long): Double? {
        val span = lastNs - firstNs
        return if (count < 2 || span <= 0) null else (count - 1) * 1e9 / span
    }

    /** Highest rate a sensor's minDelay (microseconds between events) allows. Null for 0 or negative (not continuous). */
    fun maxHz(minDelayUs: Int): Double? = if (minDelayUs > 0) 1e6 / minDelayUs else null

    fun oneDecimal(v: Double): String = String.format(Locale.ROOT, "%.1f", v)

    /**
     * Azimuth in degrees, 0 to 360 and 0 for magnetic north, from a rotation vector (x, y, z, optional w).
     * The same steps as SensorManager.getRotationMatrixFromVector then getOrientation.
     */
    fun headingFromRotationVector(v: FloatArray): Double? {
        if (v.size < 3) return null
        val x = v[0].toDouble()
        val y = v[1].toDouble()
        val z = v[2].toDouble()
        val w = if (v.size >= 4) v[3].toDouble() else sqrt(maxOf(0.0, 1 - x * x - y * y - z * z))
        return degrees(atan2(2 * (x * y - z * w), 1 - 2 * (x * x + z * z)))
    }

    /**
     * Azimuth in degrees from the gravity (accelerometer) and magnetic field vectors, as
     * SensorManager.getRotationMatrix does. Null when the device is in free fall or the field is
     * nearly parallel to gravity, where the answer is meaningless.
     */
    fun headingFromAccelMagnet(accel: FloatArray, magnet: FloatArray): Double? {
        if (accel.size < 3 || magnet.size < 3) return null
        val a = unit(accel[0].toDouble(), accel[1].toDouble(), accel[2].toDouble()) ?: return null
        val ex = magnet[0].toDouble()
        val ey = magnet[1].toDouble()
        val ez = magnet[2].toDouble()
        // H = E x A, the direction of magnetic east.
        val hx = ey * a[2] - ez * a[1]
        val hy = ez * a[0] - ex * a[2]
        val hz = ex * a[1] - ey * a[0]
        val eNorm = sqrt(ex * ex + ey * ey + ez * ez)
        val hNorm = sqrt(hx * hx + hy * hy + hz * hz)
        // The framework refuses when this is below 0.1.
        if (eNorm == 0.0 || hNorm / eNorm < 0.1) return null
        val h = unit(hx, hy, hz) ?: return null
        // The y component of M = A x H, the direction of magnetic north in the device frame.
        val my = a[2] * h[0] - a[0] * h[2]
        return degrees(atan2(h[1], my))
    }

    private fun unit(x: Double, y: Double, z: Double): DoubleArray? {
        val n = sqrt(x * x + y * y + z * z)
        return if (n == 0.0) null else doubleArrayOf(x / n, y / n, z / n)
    }

    private fun degrees(radians: Double): Double = ((radians * 180 / PI) % 360 + 360) % 360

    /** The barometric formula SensorManager.getAltitude uses, in metres above the pressure given as p0. */
    fun altitudeMetres(pressureHpa: Double, p0: Double = PRESSURE_STANDARD): Double =
        44330.0 * (1 - (pressureHpa / p0).pow(1 / 5.255))

    /** True when a motion or position sensor is held to 200 Hz: target 31 or later, on Android 12 or later, without the permission. */
    fun rateCapApplies(targetSdk: Int, deviceSdk: Int, permissionGranted: Boolean): Boolean =
        targetSdk >= 31 && deviceSdk >= 31 && !permissionGranted
}
