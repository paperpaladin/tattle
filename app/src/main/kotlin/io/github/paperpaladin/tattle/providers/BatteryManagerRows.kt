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
// support on Android 9 and later (for an app targeting 28 or later), and 0 on Android 8; see
// BatteryLogic.intProperty. Either is shown as "not supported". getLongProperty() returns
// Long.MIN_VALUE whatever the target. A fuel gauge that reports a real 0 cannot be told apart
// from one that fills in 0 for a value it does not have.
private const val UNSUPPORTED = "not supported on this device (the call returned MIN_VALUE, or 0 before Android 9)"

private fun BatteryManager.intOrNull(id: Int): Int? = intPropertyOrNull(id)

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
            if (millis < 0) FieldValue.Unavailable(context.getString(R.string.na_1_discharging_or_not_enough)) else SystemParsers.formatDuration(millis)
        },
    ) + currentFields(context, manager, sticky) + privilegedFields(context, manager)
}

/**
 * The reference says CURRENT_NOW and CURRENT_AVERAGE are in microamperes and positive while
 * charging. Devices differ on both points, so each current gets three rows: the raw number,
 * how it was read, and the result in milliamperes.
 */
// The unit and sign are guessed unless the user has set them under Tools, App settings.
private fun currentFields(context: Context, manager: Result<BatteryManager>, sticky: Result<Intent>): List<Field> {
    fun s(id: Int) = context.getString(id)
    // The status and the voltage come from the broadcast. Without them the sign is left as
    // read and the power row says why it has no value.
    val status = sticky.getOrNull()?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val millivolts = BatteryLogic.millivolts(sticky.getOrNull()?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1)

    val unitChoice = BatterySettings.unit(context)
    val signChoice = BatterySettings.sign(context)

    fun milliamps(raw: Int): Double = BatteryLogic.milliamps(raw, status, unitChoice, signChoice)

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
                val unit = when (unitChoice) {
                    BatteryLogic.UnitChoice.MICROAMPS -> "unit µA, set by you"
                    BatteryLogic.UnitChoice.MILLIAMPS -> "unit mA, set by you"
                    BatteryLogic.UnitChoice.AUTO -> when (BatteryLogic.guessScale(value, status)) {
                        BatteryLogic.CurrentScale.MICROAMPS ->
                            if (kotlin.math.abs(value.toLong()) >= 20_000) "unit taken as µA, because the magnitude is 20000 or more"
                            else "unit taken as µA, because the battery is full or holding its charge"
                        BatteryLogic.CurrentScale.MILLIAMPS -> "unit taken as mA, because the magnitude is under 20000"
                    }
                }
                val sign = when (signChoice) {
                    BatteryLogic.SignChoice.AS_REPORTED -> "sign kept, set by you"
                    BatteryLogic.SignChoice.INVERTED -> "sign inverted, set by you"
                    BatteryLogic.SignChoice.AUTO -> if (BatteryLogic.guessInvert(value, status)) {
                        "sign inverted, because it disagrees with the status ${BatteryLogic.statusName(status)}"
                    } else {
                        "sign kept"
                    }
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
        if (millivolts <= 0) return@field FieldValue.Unavailable(context.getString(R.string.na_no_voltage_in_the_battery))
        // Negative while the battery is draining, positive while it is being charged.
        FieldValue.Ok(BatteryLogic.threeDecimals(BatteryLogic.watts(milliamps(raw), millivolts)), "W")
    }
}

// Property ids that are system API in AOSP's BatteryManager and absent from the public
// reference and from api-versions.xml. The inventory lists the first four as "on 34+"; they
// exist from API 34 but are not public. The numbers are AOSP's and could not be checked
// against the SDK, which does not carry them. AOSP guards them with BATTERY_STATS, which is
// a signature, privileged or development permission: adb or Shizuku can grant it, a normal
// install cannot. An ordinary app is expected to get a SecurityException here, and that
// refusal is the finding.
private const val PROPERTY_MANUFACTURING_DATE = 7
private const val PROPERTY_FIRST_USAGE_DATE = 8
private const val PROPERTY_CHARGING_POLICY = 9
private const val PROPERTY_STATE_OF_HEALTH = 10
private const val PROPERTY_SERIAL_NUMBER = 11
private const val PROPERTY_PART_STATUS = 12

private fun privilegedFields(context: Context, manager: Result<BatteryManager>): List<Field> {
    fun s(id: Int) = context.getString(id)

    // Dates are seconds since 1970 in AOSP. The raw number is kept beside the date.
    fun date(id: String, label: Int, name: String, property: Int): Field = field(
        id, s(label), "BatteryManager.getLongProperty($property), hidden $name",
        Access.Shizuku, Stability.PERMANENT_HARDWARE, sensitive = true, minSdk = 34,
    ) {
        manager.getOrThrow().longOrNull(property)?.let { "${Instant.ofEpochSecond(it)} (raw $it)" } ?: FieldValue.Unavailable(UNSUPPORTED)
    }

    fun int(id: String, label: Int, name: String, property: Int, minSdk: Int, show: (Int) -> Any?): Field = field(
        id, s(label), "BatteryManager.getIntProperty($property), hidden $name", Access.Shizuku, minSdk = minSdk,
    ) {
        manager.getOrThrow().intOrNull(property)?.let(show) ?: FieldValue.Unavailable(UNSUPPORTED)
    }

    return listOf(
        date("battery.manufacturing_date", R.string.bat_manufacturing_date, "BATTERY_PROPERTY_MANUFACTURING_DATE", PROPERTY_MANUFACTURING_DATE),
        date("battery.first_usage_date", R.string.bat_first_usage_date, "BATTERY_PROPERTY_FIRST_USAGE_DATE", PROPERTY_FIRST_USAGE_DATE),
        int("battery.charging_policy", R.string.bat_charging_policy, "BATTERY_PROPERTY_CHARGING_POLICY", PROPERTY_CHARGING_POLICY, 34) {
            BatteryLogic.chargingPolicyName(it)
        },
        int("battery.state_of_health", R.string.bat_state_of_health, "BATTERY_PROPERTY_STATE_OF_HEALTH", PROPERTY_STATE_OF_HEALTH, 34) {
            FieldValue.Ok(it.toString(), "%")
        },
        // Not in the inventory. getStringProperty() is public from API 35, but the reference
        // names no id an app may pass. The serial number is the only string id in AOSP.
        field(
            "battery.serial_number", s(R.string.bat_serial_number),
            "BatteryManager.getStringProperty($PROPERTY_SERIAL_NUMBER), hidden BATTERY_PROPERTY_SERIAL_NUMBER",
            Access.Shizuku, Stability.PERMANENT_HARDWARE, sensitive = true, minSdk = 35,
        ) { manager.getOrThrow().getStringProperty(PROPERTY_SERIAL_NUMBER) ?: FieldValue.Unavailable(context.getString(R.string.na_null_not_supported_on_this)) },
        // Not in the inventory. Says whether the battery is the original part or a replacement.
        int("battery.part_status", R.string.bat_part_status, "BATTERY_PROPERTY_PART_STATUS", PROPERTY_PART_STATUS, 35) {
            when (it) {
                0 -> "unsupported (0)"
                1 -> "original (1)"
                2 -> "replaced (2)"
                else -> "unrecognised ($it)"
            }
        },
    )
}
