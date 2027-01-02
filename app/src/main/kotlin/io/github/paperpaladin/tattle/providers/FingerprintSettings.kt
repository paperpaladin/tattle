// SPDX-License-Identifier: GPL-3.0-or-later
// DEPRECATION: several of these constants are deprecated and are still read by fingerprinting code.
// InlinedApi: the newer constants are plain strings and are safe to pass on older releases.
@file:Suppress("DEPRECATION", "InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import android.provider.Settings
import android.text.format.DateFormat
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.util.Currency
import java.util.Locale
import java.util.TimeZone

// Settings, locale and time. Reading a public Settings constant needs no permission.
//
// targetSdk: on Android 12 and later the settings provider is expected to refuse a key that is
// not a public constant to an app targeting API 31 or later. The reference does not state
// this. DeviceProvider relies on the same behaviour for "bluetooth_name". The three hidden
// keys at the end of the Global list are attempts, and whatever comes back is shown.

private const val GLOBAL = "Global"
private const val SECURE = "Secure"
private const val SYSTEM = "System"

/** Namespace, key, and the constant name, or null for a hidden key. */
private val SETTINGS: List<Triple<String, String, String?>> = listOf(
    Triple(GLOBAL, Settings.Global.ADB_ENABLED, "ADB_ENABLED"),
    Triple(GLOBAL, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, "DEVELOPMENT_SETTINGS_ENABLED"),
    Triple(GLOBAL, Settings.Global.HTTP_PROXY, "HTTP_PROXY"),
    Triple(GLOBAL, Settings.Global.TRANSITION_ANIMATION_SCALE, "TRANSITION_ANIMATION_SCALE"),
    Triple(GLOBAL, Settings.Global.WINDOW_ANIMATION_SCALE, "WINDOW_ANIMATION_SCALE"),
    Triple(GLOBAL, Settings.Global.ANIMATOR_DURATION_SCALE, "ANIMATOR_DURATION_SCALE"),
    Triple(GLOBAL, Settings.Global.DATA_ROAMING, "DATA_ROAMING"),
    Triple(GLOBAL, Settings.Global.AIRPLANE_MODE_ON, "AIRPLANE_MODE_ON"),
    Triple(GLOBAL, Settings.Global.AUTO_TIME, "AUTO_TIME"),
    Triple(GLOBAL, Settings.Global.AUTO_TIME_ZONE, "AUTO_TIME_ZONE"),
    Triple(GLOBAL, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "STAY_ON_WHILE_PLUGGED_IN"),
    Triple(GLOBAL, Settings.Global.DEVICE_PROVISIONED, "DEVICE_PROVISIONED"),
    Triple(GLOBAL, Settings.Global.BLUETOOTH_ON, "BLUETOOTH_ON"),
    Triple(GLOBAL, Settings.Global.WIFI_ON, "WIFI_ON"),
    Triple(GLOBAL, Settings.Global.USB_MASS_STORAGE_ENABLED, "USB_MASS_STORAGE_ENABLED"),
    Triple(GLOBAL, Settings.Global.WAIT_FOR_DEBUGGER, "WAIT_FOR_DEBUGGER"),
    Triple(GLOBAL, Settings.Global.DEBUG_APP, "DEBUG_APP"),
    Triple(GLOBAL, Settings.Global.ALWAYS_FINISH_ACTIVITIES, "ALWAYS_FINISH_ACTIVITIES"),
    Triple(GLOBAL, "adb_wifi_enabled", null),
    Triple(GLOBAL, "private_dns_mode", null),
    Triple(GLOBAL, "private_dns_specifier", null),
    Triple(SECURE, Settings.Secure.ACCESSIBILITY_ENABLED, "ACCESSIBILITY_ENABLED"),
    Triple(SECURE, Settings.Secure.TOUCH_EXPLORATION_ENABLED, "TOUCH_EXPLORATION_ENABLED"),
    Triple(SECURE, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "ENABLED_ACCESSIBILITY_SERVICES"),
    Triple(SECURE, Settings.Secure.ACCESSIBILITY_DISPLAY_INVERSION_ENABLED, "ACCESSIBILITY_DISPLAY_INVERSION_ENABLED"),
    Triple(SECURE, Settings.Secure.ENABLED_INPUT_METHODS, "ENABLED_INPUT_METHODS"),
    Triple(SECURE, Settings.Secure.SELECTED_INPUT_METHOD_SUBTYPE, "SELECTED_INPUT_METHOD_SUBTYPE"),
    // Deprecated in API 23, when mock locations became a per-app setting.
    Triple(SECURE, Settings.Secure.ALLOW_MOCK_LOCATION, "ALLOW_MOCK_LOCATION"),
    // Deprecated in API 26, when installing from unknown sources became a per-app permission.
    Triple(SECURE, Settings.Secure.INSTALL_NON_MARKET_APPS, "INSTALL_NON_MARKET_APPS"),
    Triple(SECURE, Settings.Secure.LOCATION_MODE, "LOCATION_MODE"),
    Triple(SECURE, Settings.Secure.RTT_CALLING_MODE, "RTT_CALLING_MODE"), // API 28
    Triple(SECURE, Settings.Secure.SKIP_FIRST_USE_HINTS, "SKIP_FIRST_USE_HINTS"),
    Triple(SYSTEM, Settings.System.FONT_SCALE, "FONT_SCALE"),
    Triple(SYSTEM, Settings.System.SCREEN_OFF_TIMEOUT, "SCREEN_OFF_TIMEOUT"),
    Triple(SYSTEM, Settings.System.SCREEN_BRIGHTNESS, "SCREEN_BRIGHTNESS"),
    Triple(SYSTEM, Settings.System.SCREEN_BRIGHTNESS_MODE, "SCREEN_BRIGHTNESS_MODE"),
    Triple(SYSTEM, Settings.System.TIME_12_24, "TIME_12_24"),
    Triple(SYSTEM, Settings.System.DATE_FORMAT, "DATE_FORMAT"),
    Triple(SYSTEM, Settings.System.END_BUTTON_BEHAVIOR, "END_BUTTON_BEHAVIOR"),
    Triple(SYSTEM, Settings.System.ACCELEROMETER_ROTATION, "ACCELEROMETER_ROTATION"),
    Triple(SYSTEM, Settings.System.HAPTIC_FEEDBACK_ENABLED, "HAPTIC_FEEDBACK_ENABLED"),
    Triple(SYSTEM, Settings.System.SOUND_EFFECTS_ENABLED, "SOUND_EFFECTS_ENABLED"),
    Triple(SYSTEM, Settings.System.DTMF_TONE_WHEN_DIALING, "DTMF_TONE_WHEN_DIALING"),
    Triple(SYSTEM, Settings.System.VIBRATE_ON, "VIBRATE_ON"),
    Triple(SYSTEM, Settings.System.VIBRATE_WHEN_RINGING, "VIBRATE_WHEN_RINGING"),
    Triple(SYSTEM, Settings.System.TEXT_AUTO_CAPS, "TEXT_AUTO_CAPS"),
    Triple(SYSTEM, Settings.System.TEXT_AUTO_REPLACE, "TEXT_AUTO_REPLACE"),
    Triple(SYSTEM, Settings.System.TEXT_AUTO_PUNCTUATE, "TEXT_AUTO_PUNCTUATE"),
    Triple(SYSTEM, Settings.System.TEXT_SHOW_PASSWORD, "TEXT_SHOW_PASSWORD"),
)

internal fun settingsFields(context: Context): List<Field> = localeFields(context) + timeFields(context) + settingRows(context)

private fun settingRows(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val resolver = context.contentResolver
    val rows = SETTINGS.map { (namespace, key, constant) ->
        field(
            "fp.settings.${namespace.lowercase()}.$key", context.getString(R.string.fp_setting, namespace, key),
            if (constant != null) "Settings.$namespace.$constant" else "Settings.$namespace.getString(\"$key\"), hidden key, refused for targetSdk 31+",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) {
            when (namespace) {
                GLOBAL -> Settings.Global.getString(resolver, key)
                SECURE -> Settings.Secure.getString(resolver, key)
                else -> Settings.System.getString(resolver, key)
            } ?: FieldValue.Unavailable(s(R.string.fp_not_set))
        }
    }
    return rows + listOf(
        // What replaced the "unknown sources" switch: a per-app permission. The reference says an
        // app targeting API 26 or later must declare REQUEST_INSTALL_PACKAGES to ask. This app
        // does not declare it, so the refusal is expected and shown.
        field(
            "fp.settings.can_install_packages", s(R.string.fp_setting_can_install), "PackageManager.canRequestPackageInstalls()",
            stability = Stability.USER_CHANGEABLE,
        ) { context.packageManager.canRequestPackageInstalls() },
        field(
            "fp.settings.night_mode", s(R.string.fp_setting_night_mode), "UiModeManager.getNightMode(), Configuration.uiMode & UI_MODE_NIGHT_MASK",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) {
            val setting = when (val mode = context.getSystemService(UiModeManager::class.java).nightMode) {
                UiModeManager.MODE_NIGHT_NO -> "off"
                UiModeManager.MODE_NIGHT_YES -> "on"
                UiModeManager.MODE_NIGHT_AUTO -> "automatic"
                UiModeManager.MODE_NIGHT_CUSTOM -> "scheduled"
                else -> "mode $mode"
            }
            val now = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            "setting $setting, dark now $now"
        },
        // The font scale in effect, and the bold text setting as a weight adjustment.
        field(
            "fp.settings.font_scale", s(R.string.fp_setting_font_scale), "Configuration.fontScale",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { context.resources.configuration.fontScale },
        field(
            "fp.settings.font_weight_adjustment", s(R.string.fp_setting_font_weight), "Configuration.fontWeightAdjustment",
            stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 31,
        ) { context.resources.configuration.fontWeightAdjustment },
    )
}

private fun localeFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val config = context.resources.configuration
    return listOf(
        field("fp.locale.default", s(R.string.fp_locale_default), "Locale.getDefault()", stability = Stability.USER_CHANGEABLE, sensitive = true) {
            Locale.getDefault().toLanguageTag()
        },
        // Every language the user has added, in order of preference.
        field("fp.locale.list", s(R.string.fp_locale_list), "LocaleList.getDefault()", stability = Stability.USER_CHANGEABLE, sensitive = true) {
            LocaleList.getDefault().toLanguageTags()
        },
        // The locales the system image ships resources for. The same on every unit with this build.
        field("fp.locale.available", s(R.string.fp_locale_available), "Resources.getSystem().getAssets().getLocales()") {
            FingerprintHash.listSummary(context, Resources.getSystem().assets.locales.toList())
        },
        field("fp.locale.currency", s(R.string.fp_locale_currency), "Currency.getInstance(Locale.getDefault())", stability = Stability.USER_CHANGEABLE) {
            // Throws for a region that is not a two-letter country, such as es-419 (Latin America) or en-001.
            val locale = Locale.getDefault()
            if (locale.country.length != 2) FieldValue.Unavailable(context.getString(R.string.na_no_country_in_the_locale)) else Currency.getInstance(locale).currencyCode
        },
        // The country and network code of the SIM, with no permission. Zero when there is no SIM.
        field(
            "fp.locale.mcc_mnc", s(R.string.fp_locale_mcc_mnc), "Configuration.mcc, Configuration.mnc",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { "mcc ${config.mcc}, mnc ${config.mnc}" },
    )
}

private fun timeFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val zone = TimeZone.getDefault()
    return listOf(
        field("fp.time.zone", s(R.string.fp_time_zone), "TimeZone.getDefault().getID()", stability = Stability.USER_CHANGEABLE, sensitive = true) {
            zone.id
        },
        field(
            "fp.time.zone_name", s(R.string.fp_time_zone_name), "TimeZone.getDefault().getDisplayName(), getOffset(now)",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { "${zone.displayName}, ${zone.getOffset(System.currentTimeMillis()) / 60000} minutes from UTC now" },
        field(
            "fp.time.hour_format", s(R.string.fp_time_hour_format), "DateFormat.is24HourFormat()",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { s(if (DateFormat.is24HourFormat(context)) R.string.fp_time_24_hour else R.string.fp_time_12_hour) },
    )
}
