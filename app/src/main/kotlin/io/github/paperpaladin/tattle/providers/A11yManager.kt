// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiModeManager
import android.content.Context
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.CaptioningManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private val U = Stability.USER_CHANGEABLE

/**
 * Accessibility preferences. Every row here is sensitive: a large font, a long timeout, captions, a screen reader or
 * colour correction can each show that the user has a disability. All of them need no permission.
 *
 * Already `fp.accessibility.*` (FingerprintPersonal.kt), so not repeated: AccessibilityManager.isEnabled() and
 * isTouchExplorationEnabled() (fp.accessibility.enabled), and the installed and enabled service lists with their
 * feedback type (fp.accessibility.installed_services, .enabled_services). This file adds the counts by feedback type,
 * which the per-service rows do not give. Already `fp.settings.*`: colour inversion, bold text, font scale, the three
 * animation scales and haptic feedback (A11ySettings.kt skips those keys).
 *
 * Documentation against the specification: isHighContrastTextEnabled() is public from API 36 only, so earlier releases
 * use the hidden setting (A11ySettings.kt); getAccessibilityShortcutTargets() and the sticky, slow and bounce keys
 * getters are system APIs or hidden (android.hardware.input.InputSettings is not in the public android.jar), so
 * they are shown as unavailable with the reason, and the hidden settings behind them are attempted instead.
 * isRequestFromAccessibilityTool() (34) reports on the calling app, so for this app it is false by definition.
 * UiModeManager.getContrast() is API 34. targetSdk: none of the manager reads depends on the target.
 */
internal fun a11yManagerFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val am = context.getSystemService(AccessibilityManager::class.java)
    val rows = mutableListOf<Field>()
    rows += field("a11y.explanation.privacy", s(R.string.a11y_explain_label), "AccessibilityManager") { s(R.string.explain_a11y) }
    rows += field("a11y.manager.audio_description", s(R.string.a11y_audio_description), "AccessibilityManager.isAudioDescriptionRequested(), API 33", stability = U, sensitive = true, minSdk = 33) {
        am.isAudioDescriptionRequested
    }
    rows += field("a11y.manager.high_contrast_text", s(R.string.a11y_high_contrast_manager), "AccessibilityManager.isHighContrastTextEnabled(), API 36", stability = U, sensitive = true, minSdk = 36) {
        am.isHighContrastTextEnabled
    }
    rows += field("a11y.manager.request_from_tool", s(R.string.a11y_request_from_tool), "AccessibilityManager.isRequestFromAccessibilityTool(), API 34", stability = U, sensitive = true, minSdk = 34) {
        am.isRequestFromAccessibilityTool
    }
    rows += field("a11y.manager.button_supported", s(R.string.a11y_button_supported), "AccessibilityManager.isAccessibilityButtonSupported(), API 27", sensitive = true, minSdk = 27) {
        AccessibilityManager.isAccessibilityButtonSupported()
    }
    rows += field("a11y.manager.focus_colour", s(R.string.a11y_focus_colour), "AccessibilityManager.getAccessibilityFocusColor(), API 31", stability = U, sensitive = true, minSdk = 31) {
        a11yCaptionColourName(am.accessibilityFocusColor)
    }
    rows += field("a11y.manager.shortcut_targets", s(R.string.a11y_shortcut_targets), "AccessibilityManager.getAccessibilityShortcutTargets(int), system API", sensitive = true) {
        FieldValue.Unavailable(s(R.string.a11y_system_api_reason))
    }
    // The recommended timeout for each kind of content, from a base of 3000 ms. The answer grows with the user's
    // "time to take action" setting, so a longer value than the base means that setting is in use.
    val base = 3000
    val timeouts = listOf(
        Triple("icons", R.string.a11y_timeout_icons, AccessibilityManager.FLAG_CONTENT_ICONS),
        Triple("text", R.string.a11y_timeout_text, AccessibilityManager.FLAG_CONTENT_TEXT),
        Triple("controls", R.string.a11y_timeout_controls, AccessibilityManager.FLAG_CONTENT_CONTROLS),
        Triple(
            "all", R.string.a11y_timeout_all,
            AccessibilityManager.FLAG_CONTENT_ICONS or AccessibilityManager.FLAG_CONTENT_TEXT or AccessibilityManager.FLAG_CONTENT_CONTROLS,
        ),
    )
    for ((key, label, flags) in timeouts) {
        rows += field(
            "a11y.timeout.$key", s(label, base), "AccessibilityManager.getRecommendedTimeoutMillis($base, flags $flags), API 29",
            stability = U, sensitive = true, minSdk = 29,
        ) { FieldValue.Ok(am.getRecommendedTimeoutMillis(base, flags).toString(), "ms") }
    }
    rows += field("a11y.display.contrast", s(R.string.a11y_contrast), "UiModeManager.getContrast(), API 34", stability = U, sensitive = true, minSdk = 34) {
        a11yContrastName(context.getSystemService(UiModeManager::class.java).contrast)
    }
    rows += field("a11y.input.sticky_slow_bounce_keys", s(R.string.a11y_keyboard_keys), "android.hardware.input.InputSettings, hidden", sensitive = true) {
        FieldValue.Unavailable(s(R.string.a11y_hidden_input_reason))
    }
    return rows + a11yServiceCounts(context, am)
}

/** How many services of each feedback type are enabled and installed. The services themselves are fp.accessibility.*. */
private fun a11yServiceCounts(context: Context, am: AccessibilityManager): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val enabled = runCatching { am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK) }
    val installed = runCatching { am.installedAccessibilityServiceList }
    return A11Y_FEEDBACK_TYPES.map { (bit, name) ->
        field("a11y.services.feedback.$name", s(R.string.a11y_services_feedback, name), "AccessibilityManager.getEnabledAccessibilityServiceList(), getInstalledAccessibilityServiceList(), feedbackType", stability = U, sensitive = true) {
            "enabled ${enabled.getOrThrow().count { it.feedbackType and bit != 0 }}, installed ${installed.getOrThrow().count { it.feedbackType and bit != 0 }}"
        }
    }
}

/** CaptioningManager: the caption switch, language, size and style, each of which is a personal choice. */
internal fun a11yCaptionFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val cm = context.getSystemService(CaptioningManager::class.java)
    val style = runCatching { cm.userStyle }
    fun styleRow(key: String, label: Int, source: String, read: (CaptioningManager.CaptionStyle) -> Any) =
        field("a11y.captions.style.$key", s(label), "CaptioningManager.getUserStyle().$source", stability = U, sensitive = true) { read(style.getOrThrow()) }
    return listOf(
        field("a11y.captions.enabled", s(R.string.a11y_captions_enabled), "CaptioningManager.isEnabled()", stability = U, sensitive = true) { cm.isEnabled },
        field("a11y.captions.locale", s(R.string.a11y_captions_locale), "CaptioningManager.getLocale()", stability = U, sensitive = true) {
            cm.locale?.toLanguageTag() ?: FieldValue.Unavailable(s(R.string.a11y_captions_locale_default))
        },
        field("a11y.captions.font_scale", s(R.string.a11y_captions_font_scale), "CaptioningManager.getFontScale()", stability = U, sensitive = true) { cm.fontScale },
        styleRow("foreground", R.string.a11y_style_foreground, "foregroundColor") { a11yCaptionColourName(it.foregroundColor) },
        styleRow("background", R.string.a11y_style_background, "backgroundColor") { a11yCaptionColourName(it.backgroundColor) },
        styleRow("window", R.string.a11y_style_window, "windowColor") { a11yCaptionColourName(it.windowColor) },
        styleRow("edge_type", R.string.a11y_style_edge, "edgeType") { a11yCaptionEdgeName(it.edgeType) },
        styleRow("edge_colour", R.string.a11y_style_edge_colour, "edgeColor") { a11yCaptionColourName(it.edgeColor) },
        styleRow("typeface", R.string.a11y_style_typeface, "getTypeface()") { if (it.typeface == null) "default" else "custom typeface set" },
        field("a11y.captions.system_audio", s(R.string.a11y_captions_system_audio), "CaptioningManager.isSystemAudioCaptioningEnabled(), API 33", stability = U, sensitive = true, minSdk = 33) {
            cm.isSystemAudioCaptioningEnabled
        },
        field("a11y.captions.system_audio_ui", s(R.string.a11y_captions_system_audio_ui), "CaptioningManager.isSystemAudioCaptioningUiEnabled(), API 33", stability = U, sensitive = true, minSdk = 33) {
            cm.isSystemAudioCaptioningUiEnabled
        },
        field("a11y.captions.call", s(R.string.a11y_captions_call), "CaptioningManager.isCallCaptioningEnabled(), API 33", stability = U, sensitive = true, minSdk = 33) {
            cm.isCallCaptioningEnabled
        },
    )
}
