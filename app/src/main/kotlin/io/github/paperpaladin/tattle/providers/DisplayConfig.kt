// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the newer constants are plain values and are safe to pass on older releases.
// DiscouragedApi: config_foldedDeviceStates is a framework-internal resource with no public constant.
@file:Suppress("InlinedApi", "DiscouragedApi")

package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.hardware.Sensor
import android.hardware.SensorManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * What the platform alone says about folding. The posture itself (flat or half opened, the hinge
 * bounds and orientation, whether the fold separates the window) is only published through
 * androidx.window's WindowInfoTracker, which is not a dependency of this app.
 */
internal fun foldFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        row(
            context, "fold.hinge_feature", R.string.dp_fold_feature,
            "PackageManager.hasSystemFeature(FEATURE_SENSOR_HINGE_ANGLE)", stability = Stability.PERMANENT_HARDWARE,
        ) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_SENSOR_HINGE_ANGLE) },
        // Sensor.TYPE_HINGE_ANGLE was added in API 30. It needs no permission.
        row(
            context, "fold.hinge_sensor", R.string.dp_fold_sensor,
            "SensorManager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)", minSdk = 30, stability = Stability.PERMANENT_HARDWARE,
        ) {
            context.getSystemService(SensorManager::class.java).getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
                ?.let { "${it.name}, ${it.vendor}, up to ${trimNumber(it.maximumRange)}°" }
                ?: FieldValue.Unavailable(s(R.string.dp_fold_no_sensor))
        },
        // A sensor only reports through a listener, and this tab takes one snapshot with no listener.
        row(context, "fold.hinge_angle", R.string.dp_fold_angle, "SensorEvent of Sensor.TYPE_HINGE_ANGLE") {
            FieldValue.Unavailable(s(R.string.dp_fold_needs_listener))
        },
        // Attempt. The framework lists the device states that count as folded in an internal resource.
        // An empty array on a device that folds would mean the OEM configures this elsewhere.
        row(
            context, "fold.folded_states", R.string.dp_fold_states,
            "Resources.getSystem() array android:config_foldedDeviceStates, internal resource",
            stability = Stability.PERMANENT_HARDWARE,
        ) {
            val id = Resources.getSystem().getIdentifier("config_foldedDeviceStates", "array", "android")
            if (id == 0) FieldValue.Unavailable(s(R.string.dp_resource_missing))
            else Resources.getSystem().getIntArray(id).toList().ifEmpty { FieldValue.Unavailable(s(R.string.dp_fold_no_states)) }
        },
        row(context, "fold.posture", R.string.dp_fold_posture, "androidx.window WindowInfoTracker.windowLayoutInfo()") {
            FieldValue.Unavailable(s(R.string.dp_fold_needs_library))
        },
    )
}

/**
 * Configuration of the application context. Every value is readable with no permission, which is why
 * several of them (font scale, bold text, density, night mode, mcc and mnc) are used for fingerprinting.
 * The application's Configuration describes the default display. Other displays are not covered here.
 */
internal fun configurationFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val c = context.resources.configuration
    val changeable = Stability.USER_CHANGEABLE
    fun config(name: String, label: Int, member: String, stability: Stability? = null, read: () -> Any?): Field =
        row(context, "config.$name", label, "Resources.getConfiguration().$member, application context", stability = stability, read = read)
    // The mobile country and network codes of the SIM operator. The reference confirms both are plain
    // Configuration fields, so any app learns the user's country and carrier with no permission.
    fun operator(name: String, label: Int, read: () -> Any?): Field = field(
        "display.config.$name", s(label), "Resources.getConfiguration().$name, application context",
        stability = changeable, sensitive = true, read = read,
    )
    val dp = "dp"
    return listOf(
        config("screen_size", R.string.dp_config_screen_size, "screenLayout") { screenSizeClass(c.screenLayout) },
        config("screen_long", R.string.dp_config_screen_long, "screenLayout") { screenLongName(c.screenLayout) },
        config("screen_round", R.string.dp_config_screen_round, "screenLayout") { screenRoundName(c.screenLayout) },
        config("layout_direction", R.string.dp_config_layout_direction, "screenLayout", changeable) {
            layoutDirectionName(c.screenLayout)
        },
        config("smallest_screen_width_dp", R.string.dp_config_smallest_width, "smallestScreenWidthDp", changeable) {
            FieldValue.Ok(c.smallestScreenWidthDp.toString(), dp)
        },
        config("screen_width_dp", R.string.dp_config_width, "screenWidthDp", changeable) {
            FieldValue.Ok(c.screenWidthDp.toString(), dp)
        },
        config("screen_height_dp", R.string.dp_config_height, "screenHeightDp", changeable) {
            FieldValue.Ok(c.screenHeightDp.toString(), dp)
        },
        config("density_dpi", R.string.dp_config_density, "densityDpi", changeable) {
            FieldValue.Ok(c.densityDpi.toString(), "dpi")
        },
        config("font_scale", R.string.dp_config_font_scale, "fontScale", changeable) { trimNumber(c.fontScale, 3) },
        // Added in API 31. 300 when the user turns on bold text, 0 otherwise.
        row(
            context, "config.font_weight_adjustment", R.string.dp_config_font_weight,
            "Resources.getConfiguration().fontWeightAdjustment, application context", minSdk = 31, stability = changeable,
        ) {
            if (c.fontWeightAdjustment == Configuration.FONT_WEIGHT_ADJUSTMENT_UNDEFINED) "undefined" else c.fontWeightAdjustment
        },
        config("ui_mode_night", R.string.dp_config_night, "uiMode", changeable) { uiModeNightName(c.uiMode) },
        config("ui_mode_type", R.string.dp_config_ui_type, "uiMode") {
            uiModeTypeName(c.uiMode and Configuration.UI_MODE_TYPE_MASK)
        },
        config("color_mode_wide_gamut", R.string.dp_config_wide_gamut, "colorMode") { colorModeWideGamutName(c.colorMode) },
        config("color_mode_hdr", R.string.dp_config_hdr, "colorMode") { colorModeHdrName(c.colorMode) },
        config("touchscreen", R.string.dp_config_touchscreen, "touchscreen") { touchscreenName(c.touchscreen) },
        config("keyboard", R.string.dp_config_keyboard, "keyboard") { keyboardName(c.keyboard) },
        config("keyboard_hidden", R.string.dp_config_keyboard_hidden, "keyboardHidden") { hiddenName(c.keyboardHidden) },
        config("hard_keyboard_hidden", R.string.dp_config_hard_keyboard_hidden, "hardKeyboardHidden") {
            hiddenName(c.hardKeyboardHidden)
        },
        config("navigation", R.string.dp_config_navigation, "navigation") { navigationName(c.navigation) },
        config("navigation_hidden", R.string.dp_config_navigation_hidden, "navigationHidden") {
            hiddenName(c.navigationHidden)
        },
        config("orientation", R.string.dp_config_orientation, "orientation") { orientationName(c.orientation) },
        operator("mcc", R.string.dp_config_mcc) {
            if (c.mcc == 0) FieldValue.Unavailable(s(R.string.dp_config_no_operator)) else c.mcc
        },
        // 0 means undefined. A real network code of zero is stored as MNC_ZERO.
        operator("mnc", R.string.dp_config_mnc) {
            when (c.mnc) {
                Configuration.MNC_ZERO -> 0
                0 -> FieldValue.Unavailable(s(R.string.dp_config_no_operator))
                else -> c.mnc
            }
        },
    )
}
