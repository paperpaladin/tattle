// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.PowerManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

/** PowerManager state. The reference lists no permission for any method read here. */
internal fun powerManagerFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val manager = runCatching { context.getSystemService(PowerManager::class.java) ?: throw IllegalStateException("no PowerManager") }
    fun pm() = manager.getOrThrow()
    return listOf(
        field("power.save_mode", s(R.string.pow_save_mode), "PowerManager.isPowerSaveMode()") { pm().isPowerSaveMode },
        field("power.interactive", s(R.string.pow_interactive), "PowerManager.isInteractive()") { pm().isInteractive },
        // Both idle rows read false during a maintenance window, and in practice always read
        // false here, because the app is in the foreground with the screen on when it asks.
        field("power.device_idle", s(R.string.pow_idle), "PowerManager.isDeviceIdleMode()") { pm().isDeviceIdleMode },
        // The inventory calls this isLightDeviceIdleMode. The method is isDeviceLightIdleMode (API 33).
        field("power.device_light_idle", s(R.string.pow_light_idle), "PowerManager.isDeviceLightIdleMode()", minSdk = 33) {
            pm().isDeviceLightIdleMode
        },
        field(
            "power.ignoring_battery_optimisations", s(R.string.pow_ignoring_optimisations),
            "PowerManager.isIgnoringBatteryOptimizations(own package)",
        ) { pm().isIgnoringBatteryOptimizations(context.packageName) },
        // LOCATION_MODE_NO_CHANGE whenever battery saver is off. API 28; mode 4 was added in 29.
        field("power.location_power_save_mode", s(R.string.pow_location_mode), "PowerManager.getLocationPowerSaveMode()", minSdk = 28) {
            BatteryLogic.locationModeName(pm().locationPowerSaveMode)
        },
        // The next three are not in the inventory.
        field("power.low_power_standby", s(R.string.pow_low_power_standby), "PowerManager.isLowPowerStandbyEnabled()", minSdk = 33) {
            pm().isLowPowerStandbyEnabled
        },
        field("power.exempt_from_low_power_standby", s(R.string.pow_exempt_standby), "PowerManager.isExemptFromLowPowerStandby()", minSdk = 34) {
            pm().isExemptFromLowPowerStandby
        },
        field("power.sustained_performance", s(R.string.pow_sustained_performance), "PowerManager.isSustainedPerformanceModeSupported()") {
            pm().isSustainedPerformanceModeSupported
        },
        // The inventory marks this "attempt". The reference lists no permission for it; null
        // means the device is powered or charging, or the system has no prediction.
        field("power.discharge_prediction", s(R.string.pow_discharge_prediction), "PowerManager.getBatteryDischargePrediction()", minSdk = 31) {
            pm().batteryDischargePrediction?.let { SystemParsers.formatDuration(it.toMillis()) }
                ?: FieldValue.Unavailable(context.getString(R.string.na_null_powered_charging_or_no))
        },
        // Not in the inventory.
        field(
            "power.discharge_prediction_personalised", s(R.string.pow_prediction_personalised),
            "PowerManager.isBatteryDischargePredictionPersonalized()", minSdk = 31,
        ) { pm().isBatteryDischargePredictionPersonalized },
        field("thermal.status", s(R.string.pow_thermal_status), "PowerManager.getCurrentThermalStatus()", minSdk = 29) {
            BatteryLogic.thermalStatusName(pm().currentThermalStatus)
        },
        // 1.0 means throttling at THERMAL_STATUS_SEVERE. The call returns NaN when the device
        // has no support, and also when it is called much more often than once a second, so a
        // quick refresh of this section can show NaN on a device that does support it.
        field("thermal.headroom", s(R.string.pow_thermal_headroom), "PowerManager.getThermalHeadroom(0)", minSdk = 30) {
            val headroom = pm().getThermalHeadroom(0)
            if (headroom.isNaN()) FieldValue.Unavailable(context.getString(R.string.na_nan_not_supported_or_asked))
            else FieldValue.Ok(headroom.toString(), "of the severe throttling point")
        },
        // Not in the inventory. API 35. Throws UnsupportedOperationException where the feature is off.
        field(
            "thermal.headroom_thresholds", s(R.string.pow_headroom_thresholds),
            "PowerManager.getThermalHeadroomThresholds()", minSdk = 35,
        ) {
            pm().thermalHeadroomThresholds.toSortedMap().map { "${BatteryLogic.thermalStatusName(it.key)}=${it.value}" }
        },
    )
}
