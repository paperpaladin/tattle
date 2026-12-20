// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import java.util.Locale
import kotlin.math.abs

/** Pure logic for the battery section, kept free of Android calls so plain JUnit can test it. */
internal object BatteryLogic {

    /** The unit a device reports a current in. The reference says microamperes; some OEMs report milliamperes. */
    enum class CurrentScale(val perMilliamp: Double) { MICROAMPS(1000.0), MILLIAMPS(1.0) }

    // BatteryManager.BATTERY_STATUS_* values, repeated here so this file needs no Android class.
    private const val STATUS_CHARGING = 2
    private const val STATUS_DISCHARGING = 3

    /**
     * The one conversion every current row goes through: raw reading to milliamperes, positive
     * while charging. The user's manual switch (not built yet) passes its own scale and invert.
     */
    fun currentMilliamps(raw: Int, scale: CurrentScale, invert: Boolean): Double =
        raw / scale.perMilliamp * if (invert) -1 else 1

    /**
     * Guesses the unit from the size of the reading. A phone with its screen on draws well over
     * 20 mA and never 20 A, so a magnitude of 20000 or more is read as microamperes and anything
     * smaller as milliamperes.
     */
    // ponytail: wrong for a true reading under 20 mA reported in microamperes (a device that is
    // nearly idle). The manual scale switch is the fix; a better guess would need several samples.
    fun guessScale(raw: Int): CurrentScale =
        if (abs(raw.toLong()) >= 20_000) CurrentScale.MICROAMPS else CurrentScale.MILLIAMPS

    /**
     * Guesses whether the OEM reports the sign the wrong way round. The reference says positive
     * means current entering the battery. So a positive reading while the status is discharging,
     * or a negative one while charging, is taken as inverted. Any other status gives no evidence.
     */
    // ponytail: a phone that draws more than its charger supplies is "charging" with a truly
    // negative current, and this guess then inverts it wrongly. The manual invert switch is the fix.
    fun guessInvert(raw: Int, status: Int): Boolean =
        (status == STATUS_DISCHARGING && raw > 0) || (status == STATUS_CHARGING && raw < 0)

    fun watts(milliamps: Double, millivolts: Int): Double = milliamps / 1000 * millivolts / 1000

    /**
     * Full capacity implied by the charge counter and the level: what is in the battery now,
     * divided by the fraction it is said to be full. Null when the inputs cannot give an answer.
     */
    // ponytail: takes the counter as microampere-hours, as the reference says. An OEM that
    // reports another unit gives a wrong figure here; the raw counter has its own row to compare.
    fun estimatedFullCapacityMah(chargeCounterMicroAh: Int, level: Int, scale: Int): Double? =
        if (chargeCounterMicroAh <= 0 || level <= 0 || scale <= 0) null
        else chargeCounterMicroAh / 1000.0 * scale / level

    fun percent(level: Int, scale: Int): Double? = if (level < 0 || scale <= 0) null else level * 100.0 / scale

    /** EXTRA_TEMPERATURE is in tenths of a degree Celsius: 305 is 30.5. */
    fun tenthsToCelsius(tenths: Int): Double = tenths / 10.0

    fun oneDecimal(value: Double): String = String.format(Locale.ROOT, "%.1f", value)

    fun threeDecimals(value: Double): String = String.format(Locale.ROOT, "%.3f", value)
}
