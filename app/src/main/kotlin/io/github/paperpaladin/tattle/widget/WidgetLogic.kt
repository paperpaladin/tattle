// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import java.util.Locale

/** The live values the configurable widget can show. [key] is what is stored, so never rename one. */
internal enum class WidgetValue(val key: String) {
    BATTERY_LEVEL("battery_level"),
    BATTERY_TEMP("battery_temp"),
    BATTERY_POWER("battery_power"),
    RAM_USED("ram_used"),
    STORAGE_FREE("storage_free"),
    THERMAL_STATUS("thermal_status"),
    UPTIME("uptime"),
    NETWORK_TYPE("network_type"),
    REFRESH_RATE("refresh_rate"),
}

/** How the device is connected, as far as the active network says. */
internal enum class NetworkKind { WIFI, MOBILE, ETHERNET, BLUETOOTH, VPN, OTHER, NONE }

/** What the battery is doing, from BatteryManager.EXTRA_STATUS. */
internal enum class BatteryState { CHARGING, DISCHARGING, NOT_CHARGING, FULL, UNKNOWN }

/** Pure logic for the widgets: the selection, and turning raw numbers into text. Null in, null out. */
internal object WidgetLogic {
    const val MAX_SELECTED = 4

    /** The default choice for a new configurable widget. */
    val DEFAULT_SELECTION = listOf(WidgetValue.BATTERY_LEVEL, WidgetValue.RAM_USED, WidgetValue.STORAGE_FREE)

    /** No repeats, in the order given, at most [MAX_SELECTED]. */
    fun clampSelection(values: List<WidgetValue>): List<WidgetValue> = values.distinct().take(MAX_SELECTED)

    /** Switches one value on or off. Turning a fifth on is ignored, so the list never exceeds [MAX_SELECTED]. */
    fun toggle(selection: List<WidgetValue>, value: WidgetValue, on: Boolean): List<WidgetValue> =
        if (on) clampSelection(selection + value) else selection - value

    /** Stored form: keys joined by commas, in order. */
    fun encode(selection: List<WidgetValue>): String = selection.joinToString(",") { it.key }

    /** Reads [encode]'s output. Unknown keys are dropped, so a value removed in a later version is harmless. */
    fun decode(text: String?): List<WidgetValue> = clampSelection(
        text.orEmpty().split(',').mapNotNull { key -> WidgetValue.entries.firstOrNull { it.key == key.trim() } },
    )

    fun percent(value: Double?): String? = value?.let { String.format(Locale.ROOT, "%.0f%%", it) }

    fun celsius(value: Double?): String? = value?.let { String.format(Locale.ROOT, "%.1f °C", it) }

    /** Signed: positive while charging, negative while discharging. */
    fun watts(value: Double?): String? = value?.let { String.format(Locale.ROOT, "%+.1f W", it) }

    fun hertz(value: Float?): String? = value?.let { String.format(Locale.ROOT, "%.0f Hz", it) }

    fun mhz(khz: Long?): String? = khz?.let { String.format(Locale.ROOT, "%d MHz", it / 1000) }

    /** One figure with its unit: binary (GiB) when [binary], decimal (GB) otherwise. Null for a negative count. */
    fun bytes(count: Long?, binary: Boolean): String? {
        if (count == null || count < 0) return null
        val step = if (binary) 1024.0 else 1000.0
        val units = if (binary) listOf("B", "KiB", "MiB", "GiB", "TiB") else listOf("B", "kB", "MB", "GB", "TB")
        var value = count.toDouble()
        var unit = 0
        while (value >= step && unit < units.lastIndex) { value /= step; unit++ }
        return if (unit == 0) "$count B" else String.format(Locale.ROOT, "%.1f %s", value, units[unit])
    }

    /** "3.1 GiB / 7.4 GiB". Null when either is unknown, or the part is larger than the whole. */
    fun partOfWhole(part: Long?, whole: Long?, binary: Boolean): String? {
        if (part == null || whole == null || whole <= 0 || part < 0 || part > whole) return null
        return "${bytes(part, binary)} / ${bytes(whole, binary)}"
    }

    /**
     * Whether [count] values fit as tiles two across, in dp. A tile needs 56 dp of height (two lines
     * of text and its padding) with 8 dp between rows, and 100 dp of width to hold a value such as "100.0 GiB".
     */
    fun tilesFit(count: Int, width: Float, innerHeight: Float): Boolean {
        val tileRows = (count + 1) / 2
        return width >= 2 * 100 + 8 + 32 && innerHeight >= tileRows * 56 + (tileRows - 1) * 8
    }

    /** The part as a share of the whole, from 0 to 1. Null under the same conditions as [partOfWhole]. */
    fun fraction(part: Long?, whole: Long?): Float? {
        if (part == null || whole == null || whole <= 0 || part < 0 || part > whole) return null
        return (part.toDouble() / whole).toFloat()
    }

    /** "2 d 3 h", "5 h 12 min" or "7 min". Null for a negative time. */
    fun uptime(millis: Long?): String? {
        if (millis == null || millis < 0) return null
        val minutes = millis / 60_000
        val days = minutes / 1440
        val hours = minutes % 1440 / 60
        return when {
            days > 0 -> "$days d $hours h"
            hours > 0 -> "$hours h ${minutes % 60} min"
            else -> "$minutes min"
        }
    }

    /** BatteryManager.BATTERY_STATUS_* values, which start at 1. */
    fun batteryState(status: Int): BatteryState = when (status) {
        2 -> BatteryState.CHARGING
        3 -> BatteryState.DISCHARGING
        4 -> BatteryState.NOT_CHARGING
        5 -> BatteryState.FULL
        else -> BatteryState.UNKNOWN
    }

    /**
     * The network kind from the transport flags of the active network. A VPN reports its
     * underlying transport as well, so it is checked first: the user asked what they are on.
     */
    fun networkKind(wifi: Boolean, cellular: Boolean, ethernet: Boolean, bluetooth: Boolean, vpn: Boolean, connected: Boolean): NetworkKind = when {
        !connected -> NetworkKind.NONE
        vpn -> NetworkKind.VPN
        wifi -> NetworkKind.WIFI
        cellular -> NetworkKind.MOBILE
        ethernet -> NetworkKind.ETHERNET
        bluetooth -> NetworkKind.BLUETOOTH
        else -> NetworkKind.OTHER
    }
}
