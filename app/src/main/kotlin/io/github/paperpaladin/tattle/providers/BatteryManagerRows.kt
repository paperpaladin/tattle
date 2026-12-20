// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.time.Instant

// BatteryManager.getIntProperty() returns Integer.MIN_VALUE for a property the device does not
// support when the app targets API 28 or later, and 0 when it targets an earlier one. This app
// targets a later one, so MIN_VALUE is shown as "not supported". getLongProperty() returns
// Long.MIN_VALUE whatever the target. A fuel gauge that reports a real 0 cannot be told apart
// from one that fills in 0 for a value it does not have.
private const val UNSUPPORTED = "not supported on this device (the call returned MIN_VALUE)"

private fun BatteryManager.intOrNull(id: Int): Int? = getIntProperty(id).takeIf { it != Int.MIN_VALUE }

private fun BatteryManager.longOrNull(id: Int): Long? = getLongProperty(id).takeIf { it != Long.MIN_VALUE }

internal fun batteryManagerFields(context: Context, sticky: Result<Intent>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val manager = runCatching { context.getSystemService(BatteryManager::class.java) ?: throw IllegalStateException("no BatteryManager") }

    fun intProperty(id: String, label: Int, name: String, property: Int, show: (Int) -> Any?): Field =
        field(id, s(label), "BatteryManager.getIntProperty($name)") {
            manager.getOrThrow().intOrNull(property)?.let(show) ?: FieldValue.Unavailable(UNSUPPORTED)
        }

    return listOf(
        intProperty("battery.property.capacity", R.string.bat_prop_capacity, "BATTERY_PROPERTY_CAPACITY", BatteryManager.BATTERY_PROPERTY_CAPACITY) {
            FieldValue.Ok(it.toString(), "%")
        },
        intProperty(
            "battery.property.charge_counter", R.string.bat_prop_charge_counter, "BATTERY_PROPERTY_CHARGE_COUNTER",
            BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER,
        ) { FieldValue.Ok(it.toString(), "µAh") },
        field("battery.property.energy_counter", s(R.string.bat_prop_energy_counter), "BatteryManager.getLongProperty(BATTERY_PROPERTY_ENERGY_COUNTER)") {
            manager.getOrThrow().longOrNull(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER)?.let { FieldValue.Ok(it.toString(), "nWh") }
                ?: FieldValue.Unavailable(UNSUPPORTED)
        },
        // BATTERY_PROPERTY_STATUS is API 26, the same as minSdk.
        intProperty("battery.property.status", R.string.bat_prop_status, "BATTERY_PROPERTY_STATUS", BatteryManager.BATTERY_PROPERTY_STATUS) {
            BatteryLogic.statusName(it)
        },
        // Not in the inventory. API 23.
        field("battery.is_charging", s(R.string.bat_is_charging), "BatteryManager.isCharging()") { manager.getOrThrow().isCharging },
        field("battery.charge_time_remaining", s(R.string.bat_charge_time), "BatteryManager.computeChargeTimeRemaining()", minSdk = 28) {
            val millis = manager.getOrThrow().computeChargeTimeRemaining()
            if (millis < 0) FieldValue.Unavailable("-1: discharging, or not enough data yet") else SystemParsers.formatDuration(millis)
        },
    ) + currentFields(context, manager, sticky)
}

/**
 * The reference says CURRENT_NOW and CURRENT_AVERAGE are in microamperes and positive while
 * charging. Devices differ on both points, so each current gets three rows: the raw number,
 * how it was read, and the result in milliamperes.
 */
// UI hook still to build: a per-device setting holding a CurrentScale and an invert flag. When
// the user has set it, pass those to BatteryLogic.currentMilliamps() here in place of the two
// guesses, and say "set by you" in the "how it was read" row.
private fun currentFields(context: Context, manager: Result<BatteryManager>, sticky: Result<Intent>): List<Field> {
    fun s(id: Int) = context.getString(id)
    // The status and the voltage come from the broadcast. Without them the sign is left as
    // read and the power row says why it has no value.
    val status = sticky.getOrNull()?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val millivolts = sticky.getOrNull()?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1

    fun milliamps(raw: Int): Double =
        BatteryLogic.currentMilliamps(raw, BatteryLogic.guessScale(raw), BatteryLogic.guessInvert(raw, status))

    fun rows(id: String, name: String, property: Int, rawLabel: Int, guessLabel: Int, label: Int): List<Field> {
        val source = "BatteryManager.getIntProperty($name)"
        val raw = runCatching { manager.getOrThrow().intOrNull(property) }
        return listOf(
            field("$id.raw", s(rawLabel), source) {
                raw.getOrThrow()?.let { FieldValue.Ok(it.toString(), "µA if the device follows the reference") }
                    ?: FieldValue.Unavailable(UNSUPPORTED)
            },
            field("$id.guess", s(guessLabel), "$source, EXTRA_STATUS") {
                val value = raw.getOrThrow() ?: return@field FieldValue.Unavailable(UNSUPPORTED)
                val unit = when (BatteryLogic.guessScale(value)) {
                    BatteryLogic.CurrentScale.MICROAMPS -> "unit taken as µA, because the magnitude is 20000 or more"
                    BatteryLogic.CurrentScale.MILLIAMPS -> "unit taken as mA, because the magnitude is under 20000"
                }
                val sign = if (BatteryLogic.guessInvert(value, status)) {
                    "sign inverted, because it disagrees with the status ${BatteryLogic.statusName(status)}"
                } else {
                    "sign kept"
                }
                "$unit; $sign; positive means charging"
            },
            field(id, s(label), "$source, normalised") {
                raw.getOrThrow()?.let { FieldValue.Ok(BatteryLogic.oneDecimal(milliamps(it)), "mA") } ?: FieldValue.Unavailable(UNSUPPORTED)
            },
        )
    }

    return rows(
        "battery.current_now", "BATTERY_PROPERTY_CURRENT_NOW", BatteryManager.BATTERY_PROPERTY_CURRENT_NOW,
        R.string.bat_current_now_raw, R.string.bat_current_now_guess, R.string.bat_current_now,
    ) + rows(
        "battery.current_average", "BATTERY_PROPERTY_CURRENT_AVERAGE", BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE,
        R.string.bat_current_avg_raw, R.string.bat_current_avg_guess, R.string.bat_current_avg,
    ) + field("power.draw", s(R.string.bat_power), "normalised CURRENT_NOW * EXTRA_VOLTAGE") {
        val raw = manager.getOrThrow().intOrNull(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
            ?: return@field FieldValue.Unavailable(UNSUPPORTED)
        if (millivolts <= 0) return@field FieldValue.Unavailable("no voltage in the battery broadcast")
        // Negative while the battery is draining, positive while it is being charged.
        FieldValue.Ok(BatteryLogic.threeDecimals(BatteryLogic.watts(milliamps(raw), millivolts)), "W")
    }
}
