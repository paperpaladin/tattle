// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import android.content.Context
import java.io.File
import java.io.IOException
import io.github.paperpaladin.tattle.R

// Kernel files an ordinary app may or may not read. Each path is its own attempted read, and
// the row shows the content or the exact exception. On most current devices SELinux denies
// these to apps and the same files are readable with root or through Shizuku; which paths
// open differs by Android version and OEM, so the result on this device is the finding.
// None of these reads is tied to a permission.

private const val POWER_SUPPLY = "/sys/class/power_supply"
private const val THERMAL = "/sys/class/thermal"

private fun names(path: String): List<String> =
    File(path).list()?.sorted() ?: throw IOException("list() returned null: not a directory, or not readable")

private fun listingRow(context: Context, id: String, path: String, listing: Result<List<String>>): Field =
    field(id, "$path/", "File(\"$path\").list()") {
        listing.getOrThrow().let { SystemParsers.truncate("${entryCount(context, it.size)}: ${it.joinToString(", ")}") }
    }

// A file that holds one number gets its unit. Anything else is shown as text.
private fun fileRow(
    id: String, path: String, unit: String? = null, stability: Stability? = null, sensitive: Boolean = false,
): Field = field(id, path, path, stability = stability, sensitive = sensitive) {
    val text = File(path).readText().trim()
    if (unit != null && text.toLongOrNull() != null) FieldValue.Ok(text, unit) else SystemParsers.truncate(text)
}

// Units are the kernel's (Documentation/power/power_supply_class): microampere-hours,
// microamperes, microvolts and tenths of a degree Celsius. Vendors do not all keep to them.
private val BATTERY_FILES = listOf(
    "status" to null, "health" to null, "technology" to null, "capacity" to "%",
    "voltage_now" to "µV", "current_now" to "µA", "temp" to "tenths of °C", "charge_full" to "µAh",
)

/** `/sys/class/power_supply`: the listing, each supply's uevent, and the battery's own files. */
internal fun powerSupplyFields(context: Context): List<Field> {
    val listing = runCatching { names(POWER_SUPPLY) }
    // "battery" is tried by name even when the listing is refused, since a directory can be
    // closed to listing while a file inside it is still readable.
    val supplies = (listing.getOrDefault(emptyList()) + "battery").distinct()
    val battery = "$POWER_SUPPLY/battery"
    return listOf(listingRow(context, "battery.sysfs.power_supply", POWER_SUPPLY, listing)) +
        // uevent carries every attribute of a supply in one file. A battery's can include its serial number.
        supplies.map { fileRow("battery.sysfs.$it.uevent", "$POWER_SUPPLY/$it/uevent", sensitive = true) } +
        BATTERY_FILES.map { (name, unit) -> fileRow("battery.sysfs.battery.$name", "$battery/$name", unit) } +
        fileRow("battery.sysfs.battery.charge_full_design", "$battery/charge_full_design", "µAh", Stability.PERMANENT_HARDWARE) +
        // Rises with every charge, so no Stability value fits, and it stays out of the hardware hash.
        fileRow("battery.sysfs.battery.cycle_count", "$battery/cycle_count")
}

/** `/sys/class/thermal`: the listing, then one row per thermal zone with its type and temperature. */
// Later milestone: `dumpsys thermalservice` through Shizuku, for the zones closed to apps.
internal fun thermalZoneFields(context: Context): List<Field> {
    val listing = runCatching { names(THERMAL) }
    // Zone 0 is tried by name when the listing is refused, so there is always one direct attempt.
    val zones = listing.getOrDefault(emptyList()).mapNotNull(BatteryLogic::thermalZoneIndex).sorted().ifEmpty { listOf(0) }
    return listOf(listingRow(context, "thermal.sysfs", THERMAL, listing)) + zones.map { index ->
        val zone = "$THERMAL/thermal_zone$index"
        // The label is the zone's type (for example "battery" or "cpu-0-0-usr") when that file opens.
        val type = runCatching { File("$zone/type").readText().trim() }.getOrNull().orEmpty().ifEmpty { "thermal_zone$index" }
        field("thermal.zone.$index", type, "$zone/type, $zone/temp") {
            val text = File("$zone/temp").readText().trim()
            BatteryLogic.thermalZoneCelsius(text)?.let { FieldValue.Ok(BatteryLogic.oneDecimal(it), "°C (raw $text)") }
                ?: FieldValue.Unavailable(context.getString(R.string.na_not_a_temperature, text))
        }
    }
}
