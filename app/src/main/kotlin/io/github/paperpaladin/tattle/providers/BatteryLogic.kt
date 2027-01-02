// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.os.BatteryManager
import android.os.Build
import java.util.Locale
import kotlin.math.abs

/** [BatteryLogic.intProperty] for this device. */
internal fun BatteryManager.intPropertyOrNull(id: Int): Int? = BatteryLogic.intProperty(getIntProperty(id), Build.VERSION.SDK_INT)

/** Pure logic for the battery section, kept free of Android calls so plain JUnit can test it. */
internal object BatteryLogic {

    /**
     * A BatteryManager.getIntProperty() result, or null when the property is not supported. From Android 9 that is
     * Int.MIN_VALUE. Before it, the platform cast its Long.MIN_VALUE "unknown" to an int, which gives 0, so a 0 there
     * means not supported; a real 0 is lost with it.
     */
    fun intProperty(raw: Int, sdk: Int): Int? = raw.takeUnless { it == Int.MIN_VALUE || (it == 0 && sdk < 28) }

    /** The unit a device reports a current in. The reference says microamperes; some OEMs report milliamperes. */
    enum class CurrentScale(val perMilliamp: Double) { MICROAMPS(1000.0), MILLIAMPS(1.0) }

    // BatteryManager.BATTERY_STATUS_* values, repeated here so this file needs no Android class.
    private const val STATUS_CHARGING = 2
    private const val STATUS_DISCHARGING = 3
    private const val STATUS_NOT_CHARGING = 4
    private const val STATUS_FULL = 5

    /**
     * The one conversion every current row goes through: raw reading to milliamperes, positive
     * while charging. The user's choices in the app settings arrive here through scaleFor and invertFor.
     */
    fun currentMilliamps(raw: Int, scale: CurrentScale, invert: Boolean): Double =
        raw / scale.perMilliamp * if (invert) -1 else 1

    /**
     * Guesses the unit from the size of the reading. A phone with its screen on draws well over
     * 20 mA and never 20 A, so a magnitude of 20000 or more is read as microamperes and anything
     * smaller as milliamperes.
     */
    // A plugged-in battery that is full or holding its charge (a Pixel stopping at 80%, a Samsung at 85%) passes
    // almost no current, so a microampere reading is small too: a Pixel 7a read as milliamperes showed +57 W
    // while not charging. In those two states the reference unit, microamperes, is taken whatever the size.
    // ponytail: still wrong for a microampere device that is nearly idle while discharging or charging; the
    // manual unit switch in App settings is the fix.
    fun guessScale(raw: Int, status: Int): CurrentScale =
        if (abs(raw.toLong()) >= 20_000 || holdingCharge(status)) CurrentScale.MICROAMPS else CurrentScale.MILLIAMPS

    /** Not charging or full: plugged in, with next to no current through the battery. */
    fun holdingCharge(status: Int): Boolean = status == STATUS_NOT_CHARGING || status == STATUS_FULL

    /**
     * Guesses whether the OEM reports the sign the wrong way round. The reference says positive
     * means current entering the battery. So a positive reading while the status is discharging,
     * or a negative one while charging, is taken as inverted. Any other status gives no evidence.
     */
    // ponytail: a phone that draws more than its charger supplies is "charging" with a truly
    // negative current, and this guess then inverts it wrongly. The manual invert switch is the fix.
    fun guessInvert(raw: Int, status: Int): Boolean =
        (status == STATUS_DISCHARGING && raw > 0) || (status == STATUS_CHARGING && raw < 0)

    /** What the user chose for the unit and the sign of the current. AUTO keeps the guess. */
    enum class UnitChoice { AUTO, MICROAMPS, MILLIAMPS }

    enum class SignChoice { AUTO, AS_REPORTED, INVERTED }

    fun scaleFor(choice: UnitChoice, raw: Int, status: Int): CurrentScale = when (choice) {
        UnitChoice.AUTO -> guessScale(raw, status)
        UnitChoice.MICROAMPS -> CurrentScale.MICROAMPS
        UnitChoice.MILLIAMPS -> CurrentScale.MILLIAMPS
    }

    fun invertFor(choice: SignChoice, raw: Int, status: Int): Boolean = when (choice) {
        SignChoice.AUTO -> guessInvert(raw, status)
        SignChoice.AS_REPORTED -> false
        SignChoice.INVERTED -> true
    }

    /** Raw reading to milliamperes, positive while charging, with the user's choices applied. */
    fun milliamps(raw: Int, status: Int, unit: UnitChoice, sign: SignChoice): Double =
        currentMilliamps(raw, scaleFor(unit, raw, status), invertFor(sign, raw, status))

    /**
     * EXTRA_VOLTAGE is millivolts in AOSP, but some vendor builds pass the kernel's microvolts through. No phone
     * battery is 100 V, so a reading of 100000 or more is microvolts.
     */
    fun millivolts(raw: Int): Int = if (raw >= 100_000) raw / 1000 else raw

    fun watts(milliamps: Double, millivolts: Int): Double = milliamps / 1000 * millivolts / 1000

    /**
     * Full capacity implied by the charge counter and the level: what is in the battery now,
     * divided by the fraction it is said to be full. Null when the inputs cannot give an answer.
     */
    // Takes the counter as microampere-hours, as the reference says. A result under 100 mAh is no phone, tablet or
    // watch battery, so it is taken as a counter already in milliampere-hours (uncertain which makers do that).
    fun estimatedFullCapacityMah(chargeCounterMicroAh: Int, level: Int, scale: Int): Double? {
        if (chargeCounterMicroAh <= 0 || level <= 0 || scale <= 0) return null
        val asMicro = chargeCounterMicroAh / 1000.0 * scale / level
        return if (asMicro < 100) asMicro * 1000 else asMicro
    }

    /** Null when the level is missing (-1), the scale is not positive, or the level is above the scale: no battery is over 100%. */
    fun percent(level: Int, scale: Int): Double? = if (level < 0 || scale <= 0 || level > scale) null else level * 100.0 / scale

    /** EXTRA_TEMPERATURE is in tenths of a degree Celsius: 305 is 30.5. */
    fun tenthsToCelsius(tenths: Int): Double = tenths / 10.0

    /** The estimate can pass 100 (rough charge counter, or a battery above its rated size); say so rather than imply health above full. */
    fun healthUnit(percent: Double): String = if (percent > 100) "% (over design capacity)" else "%"

    fun oneDecimal(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

    fun threeDecimals(value: Double): String = String.format(Locale.ROOT, "%.3f", value)

    /** EXTRA_PLUGGED is a bit mask, so more than one source can be named. 0 means on battery. */
    fun pluggedName(plugged: Int): String {
        if (plugged == 0) return "not plugged in (0)"
        val names = listOf(1 to "AC", 2 to "USB", 4 to "wireless", 8 to "dock")
            .filter { plugged and it.first != 0 }.map { it.second }
        val rest = plugged and 15.inv()
        return (names + if (rest != 0) listOf("unknown bits $rest") else emptyList()).joinToString(" + ") + " ($plugged)"
    }

    /** BatteryManager.BATTERY_STATUS_*, which start at 1. */
    fun statusName(status: Int): String = named(status, 1, "unknown", "charging", "discharging", "not charging", "full")

    /** BatteryManager.BATTERY_HEALTH_*, which start at 1. */
    fun healthName(health: Int): String =
        named(health, 1, "unknown", "good", "overheat", "dead", "over voltage", "unspecified failure", "cold")

    /** PowerManager.THERMAL_STATUS_*, which start at 0. */
    fun thermalStatusName(status: Int): String =
        named(status, 0, "none", "light", "moderate", "severe", "critical", "emergency", "shutdown")

    /** PowerManager.LOCATION_MODE_*, which start at 0. */
    fun locationModeName(mode: Int): String = named(
        mode, 0, "no change", "GPS disabled when screen off", "all location disabled when screen off",
        "foreground only", "requests throttled when screen off",
    )

    /** BatteryManager.BATTERY_CAPACITY_LEVEL_*: -1 is unsupported, then 0 to 5. */
    fun capacityLevelName(level: Int): String =
        named(level, -1, "unsupported", "unknown", "critical", "low", "normal", "high", "full")

    /**
     * Charging policy codes. These are system API constants in AOSP's BatteryManager
     * (CHARGING_POLICY_*), not in the public reference, so the names are not confirmed there.
     */
    fun chargingPolicyName(policy: Int): String =
        named(policy, 1, "default", "adaptive, always on", "adaptive, on AC", "adaptive, long life")

    // Every code is shown with its number, so a code this list does not know is still readable.
    private fun named(code: Int, first: Int, vararg names: String): String =
        "${names.getOrNull(code - first) ?: "unrecognised"} ($code)"

    /** "thermal_zone12" gives 12. Null for any other directory name. */
    fun thermalZoneIndex(name: String): Int? = name.removePrefix("thermal_zone").takeIf { it != name }?.toIntOrNull()

    /**
     * A thermal zone's temp file as degrees Celsius. The kernel documents millidegrees, so a
     * magnitude of 1000 or more is divided by 1000. Some battery zones on MediaTek and Samsung phones
     * report tenths instead: no working phone is 150 to 999 degrees, so that range is taken as tenths.
     * Anything smaller is whole degrees. Null for placeholders: 0, and anything below absolute zero or above 1000 degrees.
     */
    // ponytail: a zone in tenths below 15 degrees, or in millidegrees below 1 degree, still reads wrong.
    // The row shows the raw number beside the result so this can be seen.
    fun thermalZoneCelsius(text: String): Double? {
        val raw = text.trim().toLongOrNull() ?: return null
        // 0 is what a sensor that has not been read prints, and -273000 or the largest int are the "no sensor" fillers
        // some kernels and vendor drivers use. None of them is a temperature, and below absolute zero cannot be real.
        if (raw == 0L) return null
        val celsius = when {
            abs(raw) >= 1000 -> raw / 1000.0
            abs(raw) >= 150 -> raw / 10.0
            else -> raw.toDouble()
        }
        return celsius.takeIf { it > -273.0 && it <= 1000.0 }
    }
}
