// SPDX-License-Identifier: GPL-3.0-or-later
// DEPRECATION: several Settings constants are deprecated and are still read by fingerprinting code.
// InlinedApi: the newer constants are plain strings and are safe to pass on older releases.
@file:Suppress("DEPRECATION", "InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.content.ContentResolver
import android.content.Context
import android.provider.Settings
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.lang.reflect.Modifier

// Every public String constant of Settings.Global, Settings.Secure and Settings.System, one row per
// key, then a few well-known hidden keys as attempts. Each key is read once.
//
// Which restriction depends on what (observed on emulators, not stated by the reference):
// - targetSdk: on Android 13 and later a hidden key is refused with a SecurityException, "only readable
//   to apps with targetSdkVersion lower than or equal to: N", N varying per key. Tattle targets 37, so
//   such a key is refused whatever the device runs.
// - Android version: the same hidden key was readable on Android 12 and earlier.
// - A public constant never needs a permission to read. Writing needs WRITE_SETTINGS or a signature
//   permission; nothing here writes.
// Which constants a device lists by reflection depends on its Android version; the SDK 37.2 lists 46 in
// Global, 68 in Secure and 111 in System. A hidden constant that the runtime exposes is read like the rest.
//
// The fingerprint tab already reads about 50 of these keys as fp.settings.*. Those keys are skipped here
// and counted in each table's summary, so no key is read or shown twice.

private class SettingsTable(
    val name: String,
    val cls: Class<*>,
    val covered: Set<String>,
    val hidden: List<String>,
    val read: (ContentResolver, String) -> String?,
)

// The keys behind the fp.settings.* ids in FingerprintSettings.kt. Written as constants so a rename breaks the build.
private val GLOBAL_COVERED = setOf(
    Settings.Global.ADB_ENABLED, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, Settings.Global.HTTP_PROXY,
    Settings.Global.TRANSITION_ANIMATION_SCALE, Settings.Global.WINDOW_ANIMATION_SCALE,
    Settings.Global.ANIMATOR_DURATION_SCALE, Settings.Global.DATA_ROAMING, Settings.Global.AIRPLANE_MODE_ON,
    Settings.Global.AUTO_TIME, Settings.Global.AUTO_TIME_ZONE, Settings.Global.STAY_ON_WHILE_PLUGGED_IN,
    Settings.Global.DEVICE_PROVISIONED, Settings.Global.BLUETOOTH_ON, Settings.Global.WIFI_ON,
    Settings.Global.USB_MASS_STORAGE_ENABLED, Settings.Global.WAIT_FOR_DEBUGGER, Settings.Global.DEBUG_APP,
    Settings.Global.ALWAYS_FINISH_ACTIVITIES, "adb_wifi_enabled", "private_dns_mode", "private_dns_specifier",
)

private val SECURE_COVERED = setOf(
    Settings.Secure.ACCESSIBILITY_ENABLED, Settings.Secure.TOUCH_EXPLORATION_ENABLED,
    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, Settings.Secure.ACCESSIBILITY_DISPLAY_INVERSION_ENABLED,
    Settings.Secure.ENABLED_INPUT_METHODS, Settings.Secure.SELECTED_INPUT_METHOD_SUBTYPE,
    Settings.Secure.ALLOW_MOCK_LOCATION, Settings.Secure.INSTALL_NON_MARKET_APPS, Settings.Secure.LOCATION_MODE,
    Settings.Secure.RTT_CALLING_MODE, Settings.Secure.SKIP_FIRST_USE_HINTS,
)

private val SYSTEM_COVERED = setOf(
    Settings.System.FONT_SCALE, Settings.System.SCREEN_OFF_TIMEOUT, Settings.System.SCREEN_BRIGHTNESS,
    Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.TIME_12_24, Settings.System.DATE_FORMAT,
    Settings.System.END_BUTTON_BEHAVIOR, Settings.System.ACCELEROMETER_ROTATION,
    Settings.System.HAPTIC_FEEDBACK_ENABLED, Settings.System.SOUND_EFFECTS_ENABLED,
    Settings.System.DTMF_TONE_WHEN_DIALING, Settings.System.VIBRATE_ON, Settings.System.VIBRATE_WHEN_RINGING,
    Settings.System.TEXT_AUTO_CAPS, Settings.System.TEXT_AUTO_REPLACE, Settings.System.TEXT_AUTO_PUNCTUATE,
    Settings.System.TEXT_SHOW_PASSWORD,
)

// Hidden keys named from memory of AOSP's Settings.java. Whether each exists on a given release is
// unverified: an unknown key returns null, which is shown as such. Left out on purpose: bluetooth_name
// (device.bluetooth_name.settings), adb_wifi_enabled and the private DNS keys (fp.settings.global.*),
// selected_spell_checker and autofill_service (role.default.*).
private val GLOBAL_HIDDEN = listOf(
    "ble_scan_always_enabled", "wifi_scan_always_enabled", "mobile_data", "zen_mode", "low_power_mode",
    "heads_up_notifications_enabled", "package_verifier_enable",
)
private val SECURE_HIDDEN = listOf(
    "bluetooth_address", "enabled_notification_listeners", "enabled_notification_policy_access_packages",
    "spell_checker_enabled", "assistant", "voice_interaction_service", "sms_default_application",
    "dialer_default_application", "user_setup_complete", "doze_enabled", "lock_screen_show_notifications",
)
private val SYSTEM_HIDDEN = listOf(
    "screen_brightness_float", "show_touches", "pointer_location", "peak_refresh_rate", "min_refresh_rate",
    "lockscreen_sounds_enabled", "notification_light_pulse",
)

private val TABLES = listOf(
    SettingsTable("Global", Settings.Global::class.java, GLOBAL_COVERED, GLOBAL_HIDDEN) { r, k -> Settings.Global.getString(r, k) },
    SettingsTable("Secure", Settings.Secure::class.java, SECURE_COVERED, SECURE_HIDDEN) { r, k -> Settings.Secure.getString(r, k) },
    SettingsTable("System", Settings.System::class.java, SYSTEM_COVERED, SYSTEM_HIDDEN) { r, k -> Settings.System.getString(r, k) },
)

fun settingsTableFields(context: Context): List<Field> = TABLES.flatMap { tableRows(context, it) }

/** The key and constant name of every public String constant that holds a key, sorted by key, first constant wins. */
private fun constantsOf(cls: Class<*>): List<Pair<String, String>> =
    cls.fields.mapNotNull { f ->
        if (f.type != String::class.java || !Modifier.isStatic(f.modifiers) || !Modifier.isFinal(f.modifiers)) return@mapNotNull null
        val value = try { f.get(null) as? String } catch (t: Throwable) { null }
        if (settingsIsKey(f.name, value)) value!! to f.name else null
    }.sortedBy { it.second }.distinctBy { it.first }.sortedBy { it.first }

private fun tableRows(context: Context, table: SettingsTable): List<Field> {
    val lower = table.name.lowercase()
    val resolver = context.contentResolver
    val constants = try {
        constantsOf(table.cls)
    } catch (t: Throwable) {
        return listOf(
            field("settings.$lower.summary", context.getString(R.string.settings_table_summary_label, table.name), "Settings.${table.name}.class.getFields()") { throw t },
        )
    }
    val skipped = constants.count { it.first in table.covered }
    // One entry per key to read: key, the constant's name or null for a hidden attempt.
    val entries = constants.filter { it.first !in table.covered }.map { it.first to (it.second as String?) } +
        table.hidden.filter { h -> h !in table.covered && constants.none { it.first == h } }.map { it to null }
    // "summary" goes first so that no key can take the summary row's id.
    val ids = FingerprintHash.uniqueIds("settings.$lower", listOf("summary") + entries.map { it.first }).drop(1)
    val rows = entries.mapIndexed { i, (key, constant) ->
        field(
            ids[i], context.getString(R.string.settings_key_label, table.name, key),
            if (constant != null) "Settings.${table.name}.getString($constant), constant found by reflection"
            else "Settings.${table.name}.getString(\"$key\"), hidden key, an attempt",
            stability = when (key) {
                "android_id" -> Stability.PER_APP_SIGNING_KEY
                "boot_count" -> Stability.PER_BOOT // rises on every boot
                else -> Stability.USER_CHANGEABLE
            },
            sensitive = settingsIsSensitive(key),
        ) {
            table.read(resolver, key)?.ifEmpty { context.getString(R.string.settings_empty_value) }
                ?: FieldValue.Unavailable(context.getString(R.string.settings_null_value))
        }
    }
    val tally = settingsTally(
        rows.map { r ->
            when (val v = r.value) {
                is FieldValue.Ok -> SettingsKind.READABLE to null
                is FieldValue.Unavailable -> SettingsKind.NULL to null
                is FieldValue.Blocked -> settingsClassify(false, v.exceptionText) to v.exceptionText
                else -> SettingsKind.OTHER_ERROR to null
            }
        },
    )
    val hiddenCount = entries.count { it.second == null }
    val summary = field("settings.$lower.summary", context.getString(R.string.settings_table_summary_label, table.name), "Settings.${table.name}.getString(key) for every key") {
        val base = context.getString(
            R.string.settings_table_summary, entries.size, entries.size - hiddenCount, hiddenCount,
            tally.readable, tally.nulls, tally.refused, tally.otherErrors, skipped,
        )
        if (tally.refused == 0) base else base + " " + context.getString(R.string.settings_table_refused, settingsThresholdList(tally))
    }
    return listOf(summary) + rows
}
