// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorDirectChannel
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

internal fun sensorLabel(context: Context, index: Int, sensor: Sensor, row: Int): String =
    context.getString(R.string.sensor_label, index, sensor.name, context.getString(row))

/**
 * The static description of one sensor, one row per property. The newest getters are
 * Sensor.getId, isDynamicSensor and isAdditionalInfoSupported (API 24) and the direct channel
 * getters (API 26), so minSdk 26 needs no guard (api-versions.xml, platform 37.2). No permission
 * is involved.
 * The list is a hardware fingerprint input, so the rows that a firmware update does not change
 * carry PERMANENT_HARDWARE. Version and id are left unmarked: the version changes with firmware,
 * and the reference does not say that the id is stable across boots.
 */
internal fun sensorInfoFields(context: Context, index: Int, s: Sensor): List<Field> {
    fun row(
        key: String, label: Int, api: String, stable: Boolean = true, read: () -> Any?,
    ) = field("sensor.$index.$key", sensorLabel(context, index, s, label), "Sensor.$api",
        // A dynamic sensor belongs to something attached, such as a game controller, so it is not this phone's hardware.
        stability = if (stable && !s.isDynamicSensor) Stability.PERMANENT_HARDWARE else null, read = read)

    val unit = SensorLogic.layout(s.type)?.firstOrNull()?.unit?.takeIf { it.isNotEmpty() }
    fun yesNo(b: Boolean) = if (b) "yes" else "no"
    // minDelay is 0 for a sensor that is not continuous and negative for a one-shot sensor.
    fun delay(us: Int) = if (us > 0) FieldValue.Ok(us.toString(), "µs") else FieldValue.Ok("$us (not a continuous rate)")
    return listOf(
        row("name", R.string.sensor_name, "getName()") { s.name },
        row("vendor", R.string.sensor_vendor, "getVendor()") { s.vendor },
        row("version", R.string.sensor_version, "getVersion()", stable = false) { s.version },
        row("type", R.string.sensor_type, "getType()") { "${s.type}, ${SensorLogic.typeName(s.type)}" },
        row("string_type", R.string.sensor_string_type, "getStringType()") { s.stringType },
        row("id", R.string.sensor_id, "getId()", stable = false) { s.id },
        row("max_range", R.string.sensor_max_range, "getMaximumRange()") { FieldValue.Ok(SensorLogic.number(s.maximumRange), unit) },
        row("resolution", R.string.sensor_resolution, "getResolution()") { FieldValue.Ok(SensorLogic.number(s.resolution), unit) },
        row("power", R.string.sensor_power, "getPower()") { FieldValue.Ok(SensorLogic.number(s.power), "mA") },
        row("min_delay", R.string.sensor_min_delay, "getMinDelay()") { delay(s.minDelay) },
        row("max_delay", R.string.sensor_max_delay, "getMaxDelay()") {
            if (s.maxDelay > 0) FieldValue.Ok(s.maxDelay.toString(), "µs") else FieldValue.Ok("${s.maxDelay} (no maximum given)")
        },
        row("fifo_reserved", R.string.sensor_fifo_reserved, "getFifoReservedEventCount()") { FieldValue.Ok(s.fifoReservedEventCount.toString(), "events") },
        row("fifo_max", R.string.sensor_fifo_max, "getFifoMaxEventCount()") { FieldValue.Ok(s.fifoMaxEventCount.toString(), "events") },
        row("reporting_mode", R.string.sensor_reporting_mode, "getReportingMode()") { SensorLogic.reportingModeName(s.reportingMode) },
        row("wake_up", R.string.sensor_wake_up, "isWakeUpSensor()") { yesNo(s.isWakeUpSensor) },
        row("dynamic", R.string.sensor_dynamic, "isDynamicSensor()") { yesNo(s.isDynamicSensor) },
        row("additional_info", R.string.sensor_additional_info_supported, "isAdditionalInfoSupported()") { yesNo(s.isAdditionalInfoSupported) },
        row("direct_memory_file", R.string.sensor_direct_memory_file, "isDirectChannelTypeSupported(SensorDirectChannel.TYPE_MEMORY_FILE)") {
            yesNo(s.isDirectChannelTypeSupported(SensorDirectChannel.TYPE_MEMORY_FILE))
        },
        row("direct_hardware_buffer", R.string.sensor_direct_hardware_buffer, "isDirectChannelTypeSupported(SensorDirectChannel.TYPE_HARDWARE_BUFFER)") {
            yesNo(s.isDirectChannelTypeSupported(SensorDirectChannel.TYPE_HARDWARE_BUFFER))
        },
        row("direct_max_rate", R.string.sensor_direct_max_rate, "getHighestDirectReportRateLevel()") {
            SensorLogic.directRateName(s.highestDirectReportRateLevel)
        },
    )
}
