// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the newer constants are plain values and are safe to pass on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.app.UiModeManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.view.Display
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

private fun onOff(value: String): String = when (value) {
    "0" -> "off (0)"
    "1" -> "on (1)"
    else -> value
}

/**
 * One settings key, read as a string. `hidden` marks a key with no public constant.
 *
 * Hidden keys are attempts. Since Android 12 the Settings class itself refuses a hidden key that AOSP
 * has not annotated @Readable, with a SecurityException that is shown as the row's value. The AOSP
 * source read in December 2026 applies that check to every app that is not a system or test-only app.
 * Some @Readable keys also carry a maximum targetSdk. Below Android 12 every key is readable.
 * An OEM may rename or drop any hidden key, so "not set" is a normal outcome.
 */
private fun settingRow(
    context: Context, id: String, label: Int, table: String, key: String,
    hidden: Boolean = true, decode: (String) -> Any = { it },
): Field = row(
    context, id, label,
    "Settings.$table.getString(\"$key\")" + if (hidden) ", hidden key" else "",
    stability = Stability.USER_CHANGEABLE,
) {
    val resolver = context.contentResolver
    val value = when (table) {
        "System" -> Settings.System.getString(resolver, key)
        "Secure" -> Settings.Secure.getString(resolver, key)
        else -> Settings.Global.getString(resolver, key)
    }
    value?.let(decode) ?: FieldValue.Unavailable(context.getString(R.string.dp_setting_not_set))
}

/** Display settings the user controls. None needs a permission to read. */
internal fun displaySettingFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val changeable = Stability.USER_CHANGEABLE
    return listOf(
        // Nominally 0 to 255, but the range differs between OEMs and it does not track the slider linearly.
        settingRow(context, "settings.brightness", R.string.dp_set_brightness, "System", Settings.System.SCREEN_BRIGHTNESS, false),
        // Added in API 36.1. The reference lists a permission for setBrightness() and none for this getter.
        row(
            context, "settings.brightness_percent", R.string.dp_set_brightness_percent,
            "DisplayManager.getBrightness(DEFAULT_DISPLAY, BRIGHTNESS_UNIT_PERCENTAGE)", stability = changeable,
        ) {
            if (!isAtLeast36_1()) return@row FieldValue.Unavailable(s(R.string.dp_needs_36_1))
            val brightness = context.getSystemService(DisplayManager::class.java)
                .getBrightness(Display.DEFAULT_DISPLAY, DisplayManager.BRIGHTNESS_UNIT_PERCENTAGE)
            FieldValue.Ok(trimNumber(brightness), "%")
        },
        settingRow(
            context, "settings.brightness_mode", R.string.dp_set_brightness_mode, "System",
            Settings.System.SCREEN_BRIGHTNESS_MODE, false,
        ) { if (it == "1") "automatic (1)" else if (it == "0") "manual (0)" else it },
        settingRow(
            context, "settings.screen_off_timeout", R.string.dp_set_screen_off_timeout, "System",
            Settings.System.SCREEN_OFF_TIMEOUT, false,
        ) { FieldValue.Ok(it, "ms") },
        settingRow(
            context, "settings.auto_rotate", R.string.dp_set_auto_rotate, "System",
            Settings.System.ACCELEROMETER_ROTATION, false, ::onOff,
        ),
        // The dark theme setting. Configuration.uiMode above says whether night mode is active right now.
        row(context, "settings.night_mode", R.string.dp_set_night_mode, "UiModeManager.getNightMode()", stability = changeable) {
            context.getSystemService(UiModeManager::class.java).nightMode.let { "${nightModeName(it)} ($it)" }
        },
        // -1 to 1, where 0 is the default contrast and 1 the highest.
        row(
            context, "settings.contrast", R.string.dp_set_contrast, "UiModeManager.getContrast()",
            minSdk = 34, stability = changeable,
        ) { trimNumber(context.getSystemService(UiModeManager::class.java).contrast, 3) },
        row(
            context, "settings.match_content_frame_rate", R.string.dp_set_match_frame_rate,
            "DisplayManager.getMatchContentFrameRateUserPreference()", minSdk = 31, stability = changeable,
        ) {
            context.getSystemService(DisplayManager::class.java).matchContentFrameRateUserPreference
                .let { "${matchContentFrameRateName(it)} ($it)" }
        },
        row(
            context, "settings.hdr_conversion", R.string.dp_set_hdr_conversion,
            "DisplayManager.getHdrConversionMode()", minSdk = 34, stability = changeable,
        ) {
            val mode = context.getSystemService(DisplayManager::class.java).hdrConversionMode
            val name = hdrConversionName(mode.conversionMode)
            if (mode.preferredHdrOutputType == Display.HdrCapabilities.HDR_TYPE_INVALID) name
            else "$name, preferred output ${hdrTypeName(mode.preferredHdrOutputType)}"
        },
        // The attempts. AOSP marks night_display_activated, night_display_auto_mode, doze_always_on,
        // peak_refresh_rate, min_refresh_rate, display_color_mode and navigation_mode as @Readable.
        // reduce_bright_colors_activated (extra dim) is not, so a refusal is expected on Android 12+.
        settingRow(context, "settings.night_light", R.string.dp_set_night_light, "Secure", "night_display_activated", decode = ::onOff),
        settingRow(context, "settings.night_light_schedule", R.string.dp_set_night_light_schedule, "Secure", "night_display_auto_mode") {
            when (it) {
                "0" -> "no schedule (0)"
                "1" -> "custom times (1)"
                "2" -> "sunset to sunrise (2)"
                else -> it
            }
        },
        settingRow(context, "settings.extra_dim", R.string.dp_set_extra_dim, "Secure", "reduce_bright_colors_activated", decode = ::onOff),
        settingRow(context, "settings.always_on_display", R.string.dp_set_always_on, "Secure", "doze_always_on", decode = ::onOff),
        // Both are floats in Hz. An unlimited peak is stored as Infinity.
        settingRow(context, "settings.peak_refresh_rate", R.string.dp_set_peak_refresh_rate, "System", "peak_refresh_rate") {
            FieldValue.Ok(it, "Hz")
        },
        settingRow(context, "settings.min_refresh_rate", R.string.dp_set_min_refresh_rate, "System", "min_refresh_rate") {
            FieldValue.Ok(it, "Hz")
        },
        // The colour profile chosen in display settings. The numbers are OEM specific above 3.
        settingRow(context, "settings.color_mode", R.string.dp_set_color_mode, "System", "display_color_mode") {
            when (it) {
                "0" -> "natural (0)"
                "1" -> "boosted (1)"
                "2" -> "saturated (2)"
                "3" -> "automatic (3)"
                else -> it
            }
        },
        settingRow(context, "navigation.mode.setting", R.string.dp_nav_mode_setting, "Secure", "navigation_mode") {
            it.toIntOrNull()?.let { mode -> "${navBarModeName(mode)} ($mode)" } ?: it
        },
    )
}
