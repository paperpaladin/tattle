// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * Tab 7, battery and power. Nothing here needs a permission an ordinary app can hold; the
 * rows that need a privileged one are attempted and show the refusal. The API levels were
 * checked against the developer.android.com reference and the SDK's api-versions.xml in
 * December 2026.
 */
// Later milestone: `dumpsys thermalservice` through Shizuku. No Shizuku code is here yet.
fun batteryFields(context: Context): List<Field> {
    // One sticky broadcast serves every extra row. If the read fails, each row shows that failure.
    // A null receiver only fetches the sticky intent, so no RECEIVER_EXPORTED flag is needed
    // (the flag requirement for targetSdk 34 or later applies to real receivers).
    val sticky = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: throw IllegalStateException("no sticky ACTION_BATTERY_CHANGED broadcast")
    }
    return stickyFields(context, sticky) +
        batteryManagerFields(context, sticky) +
        batteryCapacityFields(context, sticky) +
        powerManagerFields(context) +
        powerSupplyFields(context) +
        thermalZoneFields(context) + batteryAuditRows(context)
}

private const val CHANGED = "Intent.ACTION_BATTERY_CHANGED"

// An int extra, or a plain statement that this device's broadcast does not carry it.
private fun intExtra(
    context: Context, sticky: Result<Intent>, id: String, label: String, name: String, key: String,
    minSdk: Int = 0, stability: Stability? = null, show: (Int) -> Any?,
): Field = field(id, label, "$CHANGED, BatteryManager.$name", stability = stability, minSdk = minSdk) {
    val intent = sticky.getOrThrow()
    if (intent.hasExtra(key)) show(intent.getIntExtra(key, -1)) else FieldValue.Unavailable(context.getString(R.string.na_extra_is_not_in_the, key))
}

// The newer EXTRA_ names are compile-time strings, and each read is held back by minSdk.
@SuppressLint("InlinedApi")
private fun stickyFields(context: Context, sticky: Result<Intent>): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        field("battery.percent", s(R.string.bat_percent), "$CHANGED, EXTRA_LEVEL * 100 / EXTRA_SCALE") {
            val intent = sticky.getOrThrow()
            val percent = BatteryLogic.percent(
                intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1),
            )
            if (percent == null) FieldValue.Unavailable(context.getString(R.string.na_level_or_scale_missing_or)) else FieldValue.Ok(BatteryLogic.oneDecimal(percent), "%")
        },
        intExtra(context, sticky, "battery.level", s(R.string.bat_level), "EXTRA_LEVEL", BatteryManager.EXTRA_LEVEL) { it },
        intExtra(context, sticky, "battery.scale", s(R.string.bat_scale), "EXTRA_SCALE", BatteryManager.EXTRA_SCALE) { it },
        intExtra(context, sticky, "battery.status", s(R.string.bat_status), "EXTRA_STATUS", BatteryManager.EXTRA_STATUS) {
            BatteryLogic.statusName(it)
        },
        intExtra(context, sticky, "battery.health", s(R.string.bat_health), "EXTRA_HEALTH", BatteryManager.EXTRA_HEALTH) {
            BatteryLogic.healthName(it)
        },
        // BATTERY_PLUGGED_WIRELESS is API 17 and BATTERY_PLUGGED_DOCK is API 33.
        intExtra(context, sticky, "battery.plugged", s(R.string.bat_plugged), "EXTRA_PLUGGED", BatteryManager.EXTRA_PLUGGED) {
            BatteryLogic.pluggedName(it)
        },
        // The reference gives no unit for the voltage or the temperature. Millivolts and tenths
        // of a degree Celsius are what AOSP's BatteryService sends.
        intExtra(context, sticky, "battery.voltage", s(R.string.bat_voltage), "EXTRA_VOLTAGE", BatteryManager.EXTRA_VOLTAGE) {
            FieldValue.Ok(BatteryLogic.millivolts(it).toString(), "mV")
        },
        intExtra(context, sticky, "battery.temperature", s(R.string.bat_temperature), "EXTRA_TEMPERATURE", BatteryManager.EXTRA_TEMPERATURE) {
            FieldValue.Ok(BatteryLogic.oneDecimal(BatteryLogic.tenthsToCelsius(it)), "°C")
        },
        field("battery.technology", s(R.string.bat_technology), "$CHANGED, BatteryManager.EXTRA_TECHNOLOGY") {
            sticky.getOrThrow().getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)
        },
        field("battery.present", s(R.string.bat_present), "$CHANGED, BatteryManager.EXTRA_PRESENT") {
            val intent = sticky.getOrThrow()
            if (intent.hasExtra(BatteryManager.EXTRA_PRESENT)) intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false) else null
        },
        field("battery.low", s(R.string.bat_low), "$CHANGED, BatteryManager.EXTRA_BATTERY_LOW", minSdk = 28) {
            val intent = sticky.getOrThrow()
            if (intent.hasExtra(BatteryManager.EXTRA_BATTERY_LOW)) intent.getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false) else null
        },
        // The count never goes down and survives a factory reset, so together with the design
        // capacity it helps to tell one handset from another of the same model. But it rises with
        // every charge, so it has no Stability value: as PERMANENT_HARDWARE it changed the hardware hash.
        intExtra(
            context, sticky, "battery.cycle_count", s(R.string.bat_cycle_count), "EXTRA_CYCLE_COUNT", BatteryManager.EXTRA_CYCLE_COUNT,
            minSdk = 34,
        ) { it },
        // Not in the inventory. The reference lists the extra (API 34) without its values.
        intExtra(
            context, sticky, "battery.charging_status", s(R.string.bat_charging_status), "EXTRA_CHARGING_STATUS",
            BatteryManager.EXTRA_CHARGING_STATUS, minSdk = 34,
        ) { BatteryLogic.chargingPolicyName(it) },
        // Not in the inventory. API 36.
        intExtra(
            context, sticky, "battery.capacity_level", s(R.string.bat_capacity_level), "EXTRA_CAPACITY_LEVEL",
            BatteryManager.EXTRA_CAPACITY_LEVEL, minSdk = 36,
        ) { BatteryLogic.capacityLevelName(it) },
        // The broadcast also carries extras with no public constant (max_charging_current,
        // charge_counter, invalid_charger and OEM additions). This row shows whatever is there.
        field("battery.extras", s(R.string.bat_extras), "$CHANGED, Intent.getExtras()") {
            val extras = sticky.getOrThrow().extras ?: return@field null
            @Suppress("DEPRECATION") // Bundle.get(key) is the only way to read a value of unknown type.
            extras.keySet().sorted().map { "$it=${extras.get(it)}" }
        },
    )
}
