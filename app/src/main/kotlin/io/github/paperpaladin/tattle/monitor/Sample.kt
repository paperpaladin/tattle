// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

/** One thermal zone's name and temperature. */
internal data class ZoneTemp(val name: String, val celsius: Double)

/** Keys of [Sample.reasons]: one per metric, so the screen can say why a value is missing. */
internal object SampleKey {
    const val CORES = "cores"
    const val SELF_LOAD = "self_load"
    const val SYSTEM_LOAD = "system_load"
    const val RAM = "ram"
    const val SWAP = "swap"
    const val BATTERY = "battery"
    const val CURRENT = "current"
    const val VOLTAGE = "voltage"
    const val POWER = "power"
    const val BATTERY_TEMP = "battery_temp"
    const val THERMAL_STATUS = "thermal_status"
    const val HEADROOM = "headroom"
    const val ZONES = "zones"
    const val NET = "net"
    const val MOBILE = "mobile"
    const val GPU = "gpu"
    const val REFRESH = "refresh"
}

/**
 * Everything read in one tick. A value that could not be read is null and its [SampleKey] has an
 * entry in [reasons]. Frequencies are kHz except [gpuHz]; memory is bytes; rates are bytes per second.
 */
internal data class Sample(
    val timeMillis: Long,
    val coreKhz: List<Long?>,
    val coreMaxKhz: List<Long?>,
    /** Own process, as a fraction of one core: 1.0 is one core fully busy. */
    val selfLoad: Double?,
    /** Always null in this build: /proc/stat is refused to apps. */
    val systemLoad: Double?,
    val ramTotal: Long?,
    val ramAvailable: Long?,
    val ramUsed: Long?,
    val swapTotal: Long?,
    val swapFree: Long?,
    val currentRaw: Int?,
    /** Normalised: positive while charging. */
    val currentMa: Double?,
    val voltageMv: Int?,
    /** Positive while charging. */
    val powerW: Double?,
    val batteryC: Double?,
    val batteryPercent: Double?,
    val charging: Boolean?,
    val thermalStatus: Int?,
    val thermalHeadroom: Float?,
    val zones: List<ZoneTemp>,
    val rxBps: Double?,
    val txBps: Double?,
    val mobileRxBps: Double?,
    val mobileTxBps: Double?,
    val gpuHz: Long?,
    val refreshHz: Float?,
    val reasons: Map<String, String>,
) {
    val swapUsed: Long? get() = if (swapTotal == null || swapFree == null) null else swapTotal - swapFree
}
