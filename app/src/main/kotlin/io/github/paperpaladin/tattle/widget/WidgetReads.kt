// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.view.Display
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.BatteryLogic
import io.github.paperpaladin.tattle.providers.BatterySettings
import io.github.paperpaladin.tattle.providers.MemoryLogic
import java.io.File

/** What the small widget shows: the battery line, its state, and two more lines. Null means not readable. */
internal class SmallData(
    val battery: String?, val state: String, val ram: String?, val storage: String?,
    // Battery temperature and power, whichever could be read, for example "29.0 °C  +8.8 W".
    val detail: String,
    // For the bars: how full the battery, the RAM and the storage are, from 0 to 1.
    val batteryFraction: Float?, val ramFraction: Float?, val storageUsedFraction: Float?,
)

/**
 * The reads behind the widgets. Each is taken once, at update time, and never held: a widget does
 * not keep the monitor service alive. Every read is guarded, so a value that cannot be read is
 * null and shows as unavailable instead of failing the update.
 */
internal object WidgetReads {

    private inline fun <T> guarded(block: () -> T?): T? = try {
        block()
    } catch (e: Exception) {
        // SecurityException, a missing service or a refused file all mean the same here: not readable.
        null
    }

    /** The sticky battery broadcast, or null when the system gives none. */
    private fun sticky(context: Context): Intent? =
        guarded { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }

    private fun batteryPercent(context: Context): Double? = guarded {
        val i = sticky(context) ?: return null
        BatteryLogic.percent(i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), i.getIntExtra(BatteryManager.EXTRA_SCALE, -1))
    }

    private fun batteryCelsius(context: Context): Double? = guarded {
        val tenths = sticky(context)?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: return null
        if (tenths == Int.MIN_VALUE) null else BatteryLogic.tenthsToCelsius(tenths)
    }

    private fun batteryWatts(context: Context): Double? = guarded {
        val i = sticky(context) ?: return null
        val volts = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1).takeIf { it > 0 } ?: return null
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val manager = context.getSystemService(BatteryManager::class.java) ?: return null
        // MIN_VALUE is how a target of API 28 or later is told "not supported".
        val raw = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).takeIf { it != Int.MIN_VALUE } ?: return null
        BatteryLogic.watts(BatterySettings.milliamps(context, raw, status), volts)
    }

    private fun batteryState(context: Context): BatteryState =
        guarded { sticky(context)?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)?.let(WidgetLogic::batteryState) } ?: BatteryState.UNKNOWN

    /** RAM in use and its total, in bytes, from /proc/meminfo. */
    private fun ram(): Pair<Long, Long>? = guarded {
        val mem = MemoryLogic.parseMeminfo(File("/proc/meminfo").readText()).associate { it.name to it.value }
        val total = mem["MemTotal"] ?: return null
        val available = mem["MemAvailable"] ?: return null
        (total - available) to total
    }

    /** Free and total bytes of the data partition. */
    private fun storage(): Pair<Long, Long>? = guarded {
        val stat = StatFs(Environment.getDataDirectory().path)
        stat.availableBytes to stat.totalBytes
    }

    private fun thermal(context: Context): String? = guarded {
        if (Build.VERSION.SDK_INT < 29) return null
        val status = context.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: return null
        // The shared name carries its code, "none (0)". The widget has no room for it.
        BatteryLogic.thermalStatusName(status).substringBefore(" (")
    }

    private fun network(context: Context): String? = guarded {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val caps = manager.activeNetwork?.let { manager.getNetworkCapabilities(it) }
        val kind = WidgetLogic.networkKind(
            wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
            cellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true,
            ethernet = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true,
            bluetooth = caps?.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) == true,
            vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true,
            connected = caps != null,
        )
        context.getString(
            when (kind) {
                NetworkKind.WIFI -> R.string.widget_net_wifi
                NetworkKind.MOBILE -> R.string.widget_net_mobile
                NetworkKind.ETHERNET -> R.string.widget_net_ethernet
                NetworkKind.BLUETOOTH -> R.string.widget_net_bluetooth
                NetworkKind.VPN -> R.string.widget_net_vpn
                NetworkKind.OTHER -> R.string.widget_net_other
                NetworkKind.NONE -> R.string.widget_net_none
            },
        )
    }

    private fun refreshHz(context: Context): Float? = guarded {
        context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
    }

    /** One value as text, or null when it could not be read. */
    fun read(context: Context, value: WidgetValue): String? = when (value) {
        WidgetValue.BATTERY_LEVEL -> WidgetLogic.percent(batteryPercent(context))
        WidgetValue.BATTERY_TEMP -> WidgetLogic.celsius(batteryCelsius(context))
        WidgetValue.BATTERY_POWER -> WidgetLogic.watts(batteryWatts(context))
        WidgetValue.RAM_USED -> ram()?.let { WidgetLogic.partOfWhole(it.first, it.second, binary = true) }
        WidgetValue.STORAGE_FREE -> storage()?.let { WidgetLogic.partOfWhole(it.first, it.second, binary = false) }
        WidgetValue.THERMAL_STATUS -> thermal(context)
        WidgetValue.UPTIME -> WidgetLogic.uptime(SystemClock.elapsedRealtime())
        WidgetValue.NETWORK_TYPE -> network(context)
        WidgetValue.REFRESH_RATE -> WidgetLogic.hertz(refreshHz(context))
    }

    /** The label of a value, from the strings file. */
    fun label(context: Context, value: WidgetValue): String = context.getString(labelRes(value))

    fun labelRes(value: WidgetValue): Int = when (value) {
        WidgetValue.BATTERY_LEVEL -> R.string.widget_value_battery_level
        WidgetValue.BATTERY_TEMP -> R.string.widget_value_battery_temp
        WidgetValue.BATTERY_POWER -> R.string.widget_value_battery_power
        WidgetValue.RAM_USED -> R.string.widget_value_ram_used
        WidgetValue.STORAGE_FREE -> R.string.widget_value_storage_free
        WidgetValue.THERMAL_STATUS -> R.string.widget_value_thermal_status
        WidgetValue.UPTIME -> R.string.widget_value_uptime
        WidgetValue.NETWORK_TYPE -> R.string.widget_value_network_type
        WidgetValue.REFRESH_RATE -> R.string.widget_value_refresh_rate
    }

    fun small(context: Context): SmallData = SmallData(
        battery = read(context, WidgetValue.BATTERY_LEVEL),
        state = context.getString(
            when (batteryState(context)) {
                BatteryState.CHARGING -> R.string.widget_state_charging
                BatteryState.DISCHARGING -> R.string.widget_state_discharging
                BatteryState.NOT_CHARGING -> R.string.widget_state_not_charging
                BatteryState.FULL -> R.string.widget_state_full
                BatteryState.UNKNOWN -> R.string.widget_state_unknown
            },
        ),
        ram = read(context, WidgetValue.RAM_USED),
        storage = read(context, WidgetValue.STORAGE_FREE),
        detail = listOfNotNull(read(context, WidgetValue.BATTERY_TEMP), read(context, WidgetValue.BATTERY_POWER)).joinToString("  "),
        batteryFraction = batteryPercent(context)?.let { (it / 100).toFloat() },
        ramFraction = ram()?.let { WidgetLogic.fraction(it.first, it.second) },
        // The text says how much is free. The bar fills as the storage does, as storage bars usually do.
        storageUsedFraction = storage()?.let { WidgetLogic.fraction(it.second - it.first, it.second) },
    )
}
