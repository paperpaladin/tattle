// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue

/**
 * The pure part of the fingerprint tab: which Field ids go into each combined hash, and how
 * a list of values becomes one SHA-256. Nothing here touches Android, so it runs in plain JUnit.
 *
 * The levels follow the way fingerprinting SDKs group their signals by how long they last.
 * Each level contains the one before it, so a higher level is more distinctive and changes
 * more often.
 */
object FingerprintHash {
    /** Hardware only. Expected to survive an app reinstall, an OS update and a factory reset. */
    val HARDWARE = listOf(
        "build.manufacturer", "build.model", "build.abis", "id.other.total_storage_bytes",
        "fp.memory.total_ram", "fp.cpu.cores", "fp.cpu.max_freqs", "fp.display.resolution", "fp.display.xdpi_ydpi",
        "fp.sensors", "fp.cameras", "fp.input.devices", "fp.gl.vendor", "fp.gl.renderer",
    )

    /** Adds the OS build and the settings a user rarely touches. Survives a reinstall, not an OS update. */
    val REINSTALL = HARDWARE + listOf(
        "build.fingerprint", "build.version.release", "build.version.sdk", "build.version.security_patch", "kernel.os_version",
        "fp.gl.version", "fp.gl.extensions", "fp.codecs", "fp.fonts", "fp.apps.system", "fp.display.density_dpi",
        "fp.locale.list", "fp.locale.available", "fp.time.zone", "fp.time.hour_format",
        "fp.ringtone.default.ringtone.uri", "fp.ringtone.default.notification.uri", "fp.ringtone.default.alarm.uri",
        "fp.ringtone.list", "fp.ime.default", "fp.ime.enabled", "fp.ime.subtype_locales",
        "fp.accessibility.enabled_services", "fp.tts.engines", "fp.tts.default", "fp.storage.volumes",
        "fp.security.device_secure", "fp.security.fingerprint", "fp.security.encryption_status",
        "fp.settings.global.adb_enabled", "fp.settings.global.development_settings_enabled",
        "fp.settings.global.transition_animation_scale", "fp.settings.global.window_animation_scale",
        "fp.settings.global.animator_duration_scale", "fp.settings.secure.accessibility_enabled",
        "fp.settings.secure.touch_exploration_enabled", "fp.settings.system.font_scale",
        "fp.settings.system.screen_off_timeout", "fp.settings.system.time_12_24", "fp.settings.system.date_format",
        "fp.settings.system.end_button_behavior",
    )

    /** Adds the values that change with daily use: user apps, wallpaper, SIM, proxy, battery, audio devices. */
    val EVERYTHING = REINSTALL + listOf(
        "fp.apps.user", "fp.wallpaper.id.system", "fp.wallpaper.colours.system", "fp.settings.global.http_proxy",
        "fp.settings.global.data_roaming", "fp.locale.mcc_mnc", "fp.telephony.sim_operator",
        "fp.telephony.network_operator", "fp.battery.health", "fp.audio.devices", "fp.accounts.authenticator_types",
    )

    /** SHA-256 over the sorted entries, one per line. Sorting makes the order the system returns them in irrelevant. */
    fun listHash(entries: Collection<String>): String = sha256Hex(entries.sorted().joinToString("\n").toByteArray())

    /** The text of a list summary row: the count, then the hash a tracker would keep. */
    fun listSummary(context: Context, entries: Collection<String>): String =
        context.getString(R.string.list_summary_hash, entryCount(context, entries.size), listHash(entries))

    /**
     * One "id=value" line per input id, in the given order. An id with no field, or a field
     * whose read failed, contributes an empty value, so a blocked read does not shift the others.
     */
    fun canonical(inputIds: List<String>, fields: Collection<Field>): String {
        val byId = fields.associateBy { it.id }
        return inputIds.joinToString("\n") { id -> "$id=${(byId[id]?.value as? FieldValue.Ok)?.text.orEmpty()}" }
    }

    fun fingerprint(inputIds: List<String>, fields: Collection<Field>): String =
        sha256Hex(canonical(inputIds, fields).toByteArray())

    /** How many of the input ids have a value in fields. */
    fun present(inputIds: List<String>, fields: Collection<Field>): Int {
        val ok = fields.filter { it.value is FieldValue.Ok }.mapTo(HashSet()) { it.id }
        return inputIds.count { it in ok }
    }

    /**
     * Field ids for the rows of a list: the prefix plus the name with every character outside
     * [A-Za-z0-9_-] replaced. A repeated name gets ".2", ".3" and so on, so no two rows share an id.
     */
    fun uniqueIds(prefix: String, names: List<String>): List<String> {
        val seen = HashMap<String, Int>()
        return names.map { name ->
            val id = "$prefix." + name.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "unnamed" }
            val n = seen.merge(id, 1, Int::plus)!!
            if (n == 1) id else "$id.$n"
        }
    }
}
