// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.provider.Settings
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private class A11ySetting(val secure: Boolean, val key: String, val label: Int, val decode: ((String) -> String)? = null)

/**
 * Accessibility settings read as hidden Settings keys. None of these has a public constant (checked against the
 * Settings.Secure and Settings.System fields of platform 37.2). What happens depends on the Android release and the
 * target, as observed on emulators: on Android 13 and later a hidden key throws SecurityException "Settings key: <x>
 * is only readable to apps with targetSdkVersion lower than or equal to: N" for an app above that target, and on
 * Android 12 and earlier the value came back. This app targets 37, so the refusal is the expected answer on a
 * recent device, and it is shown as it is.
 *
 * Skipped because FingerprintSettings.kt already reads them (fp.settings.*): accessibility_enabled,
 * touch_exploration_enabled, accessibility_display_inversion_enabled (colour inversion), the three animation scales,
 * haptic_feedback_enabled, vibrate_on, vibrate_when_ringing, font scale and bold text (font weight adjustment).
 * The haptic intensity keys below are different keys from haptic_feedback_enabled.
 */
private val SETTINGS = listOf(
    A11ySetting(true, "accessibility_display_daltonizer_enabled", R.string.a11y_set_daltonizer_enabled),
    A11ySetting(true, "accessibility_display_daltonizer", R.string.a11y_set_daltonizer_mode, ::a11yDaltonizerName),
    A11ySetting(true, "accessibility_display_magnification_enabled", R.string.a11y_set_magnification_enabled),
    A11ySetting(true, "accessibility_display_magnification_scale", R.string.a11y_set_magnification_scale),
    A11ySetting(true, "high_text_contrast_enabled", R.string.a11y_set_high_contrast_text),
    A11ySetting(false, "master_mono", R.string.a11y_set_mono_audio),
    A11ySetting(false, "master_balance", R.string.a11y_set_audio_balance),
    A11ySetting(true, "reduce_bright_colors_activated", R.string.a11y_set_extra_dim),
    A11ySetting(true, "reduce_bright_colors_level", R.string.a11y_set_extra_dim_level),
    A11ySetting(true, "long_press_timeout", R.string.a11y_set_long_press),
    A11ySetting(true, "accessibility_interactive_ui_timeout_ms", R.string.a11y_set_interactive_timeout),
    A11ySetting(true, "accessibility_non_interactive_ui_timeout_ms", R.string.a11y_set_non_interactive_timeout),
    A11ySetting(true, "accessibility_autoclick_enabled", R.string.a11y_set_autoclick),
    A11ySetting(true, "accessibility_autoclick_delay", R.string.a11y_set_autoclick_delay),
    A11ySetting(true, "accessibility_button_targets", R.string.a11y_set_button_targets),
    A11ySetting(true, "accessibility_button_mode", R.string.a11y_set_button_mode),
    A11ySetting(true, "accessibility_shortcut_target_service", R.string.a11y_set_shortcut_service),
    A11ySetting(true, "accessibility_shortcut_enabled", R.string.a11y_set_shortcut_enabled),
    A11ySetting(true, "accessibility_sticky_keys", R.string.a11y_set_sticky_keys),
    A11ySetting(true, "accessibility_slow_keys", R.string.a11y_set_slow_keys),
    A11ySetting(true, "accessibility_bounce_keys", R.string.a11y_set_bounce_keys),
    A11ySetting(false, "haptic_feedback_intensity", R.string.a11y_set_haptic_intensity),
    A11ySetting(false, "notification_vibration_intensity", R.string.a11y_set_notification_vibration),
    A11ySetting(false, "ring_vibration_intensity", R.string.a11y_set_ring_vibration),
    A11ySetting(false, "alarm_vibration_intensity", R.string.a11y_set_alarm_vibration),
    A11ySetting(false, "media_vibration_intensity", R.string.a11y_set_media_vibration),
    A11ySetting(false, "hardware_haptic_feedback_intensity", R.string.a11y_set_hardware_haptic),
)

internal fun a11ySettingFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val resolver = context.contentResolver
    return SETTINGS.map { set ->
        val namespace = if (set.secure) "Secure" else "System"
        field(
            "a11y.setting.${namespace.lowercase()}.${set.key}", s(set.label),
            "Settings.$namespace.getString(\"${set.key}\"), hidden key, refused for targetSdk 31+ on Android 13 and later",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) {
            val raw = (if (set.secure) Settings.Secure.getString(resolver, set.key) else Settings.System.getString(resolver, set.key))
                ?: return@field FieldValue.Unavailable(s(R.string.security_not_set))
            set.decode?.invoke(raw) ?: raw
        }
    }
}
