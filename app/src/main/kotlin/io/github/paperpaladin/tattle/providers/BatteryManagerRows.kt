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
    )
}
