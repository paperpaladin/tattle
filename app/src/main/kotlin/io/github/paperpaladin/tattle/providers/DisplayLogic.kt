// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the newer constants are plain ints and are safe to compare on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.app.UiModeManager
import android.content.res.Configuration
import android.hardware.display.DeviceProductInfo
import android.hardware.display.DisplayManager
import android.hardware.display.HdrConversionMode
import android.view.Display
import java.util.Locale
import kotlin.math.hypot

// Pure decoding and arithmetic for the display tab. Nothing here touches a device, so it is unit tested.
// Decoded names are values, not labels, and stay in English next to the constant they name.

/** A number with at most `places` decimals and no trailing zeros, in ASCII digits. */
fun trimNumber(value: Double, places: Int = 2): String {
    if (value.isNaN() || value.isInfinite()) return value.toString()
    val text = String.format(Locale.ROOT, "%.${places}f", value)
    val trimmed = if ('.' in text) text.trimEnd('0').trimEnd('.') else text
    // A tiny negative rounds to "-0", which reads as a different value from 0.
    return if (trimmed == "-0") "0" else trimmed
}

fun trimNumber(value: Float, places: Int = 2): String = trimNumber(value.toDouble(), places)

/**
 * Physical diagonal in inches from the pixel size and the per-axis pixel density.
 * Null when either density is not positive. xdpi and ydpi come from the display driver and
 * some devices report a nominal value instead of the measured one, so this is only as good as they are.
 */
fun diagonalInches(widthPx: Int, heightPx: Int, xdpi: Float, ydpi: Float): Double? =
    if (xdpi <= 0f || ydpi <= 0f || widthPx <= 0 || heightPx <= 0) null
    else hypot(widthPx / xdpi.toDouble(), heightPx / ydpi.toDouble())

/** Long side to short side, as "2.22:1 (20:9)". The second form scales the short side to 9, as phone makers do. */
fun aspectRatio(widthPx: Int, heightPx: Int): String? {
    if (widthPx <= 0 || heightPx <= 0) return null
    val ratio = maxOf(widthPx, heightPx).toDouble() / minOf(widthPx, heightPx)
    return "${trimNumber(ratio)}:1 (${trimNumber(ratio * 9, 1)}:9)"
}

/**
 * Names of the public Display.FLAG_ bits. The platform also sets hidden flags (trusted, own focus and
 * others) whose values are not in the reference, so any remaining bits are shown as one hex number.
 */
fun displayFlagNames(flags: Int, none: String): List<String> {
    val public = listOf(
        Display.FLAG_SUPPORTS_PROTECTED_BUFFERS to "supports protected buffers",
        Display.FLAG_SECURE to "secure",
        Display.FLAG_PRIVATE to "private",
        Display.FLAG_PRESENTATION to "presentation",
        Display.FLAG_ROUND to "round",
    )
    val names = public.filter { flags and it.first != 0 }.map { it.second }
    val rest = public.fold(flags) { left, (bit, _) -> left and bit.inv() }
    return (if (rest == 0) names else names + "0x${Integer.toHexString(rest)}").ifEmpty { listOf(none) }
}

private fun named(value: Int, vararg names: Pair<Int, String>): String =
    names.firstOrNull { it.first == value }?.second ?: "unknown ($value)"

fun displayStateName(state: Int): String = named(
    state,
    Display.STATE_UNKNOWN to "unknown",
    Display.STATE_OFF to "off",
    Display.STATE_ON to "on",
    Display.STATE_DOZE to "doze",
    Display.STATE_DOZE_SUSPEND to "doze, suspended",
    Display.STATE_VR to "VR",
    Display.STATE_ON_SUSPEND to "on, suspended",
)

/** Surface.ROTATION_0 to ROTATION_270 are 0 to 3, counted in quarter turns. */
fun rotationName(rotation: Int): String = if (rotation in 0..3) "${rotation * 90}°" else "unknown ($rotation)"

fun hdrTypeName(type: Int): String = named(
    type,
    Display.HdrCapabilities.HDR_TYPE_INVALID to "invalid",
    Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION to "Dolby Vision",
    Display.HdrCapabilities.HDR_TYPE_HDR10 to "HDR10",
    Display.HdrCapabilities.HDR_TYPE_HLG to "HLG",
    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS to "HDR10+",
    Display.HdrCapabilities.HDR_TYPE_HLG_PLUS to "HLG+",
)

fun hdrTypeNames(types: IntArray?, none: String): String =
    if (types == null || types.isEmpty()) none else types.joinToString(", ") { hdrTypeName(it) }

/** A luminance in cd/m², or null for the platform's "not reported" values (negative or NaN). */
fun luminance(value: Float): String? = if (value.isNaN() || value < 0f) null else trimNumber(value, 4)

/**
 * One display mode on one line, for example "#2 1080 x 2400 at 120 Hz, also 60, 90 Hz, HDR: HDR10, HLG".
 * alternativeRates (API 31) and hdrTypes (API 34) are null on releases that lack them.
 */
fun formatMode(
    id: Int, width: Int, height: Int, refreshRate: Float,
    alternativeRates: FloatArray? = null, hdrTypes: IntArray? = null,
): String = buildString {
    append("#$id $width x $height at ${trimNumber(refreshRate)} Hz")
    if (alternativeRates != null && alternativeRates.isNotEmpty()) {
        append(", also ${alternativeRates.sorted().joinToString(", ") { trimNumber(it) }} Hz")
    }
    if (hdrTypes != null) append(", HDR: ${hdrTypeNames(hdrTypes, "none")}")
}

fun screenSizeClass(screenLayout: Int): String = named(
    screenLayout and Configuration.SCREENLAYOUT_SIZE_MASK,
    Configuration.SCREENLAYOUT_SIZE_UNDEFINED to "undefined",
    Configuration.SCREENLAYOUT_SIZE_SMALL to "small",
    Configuration.SCREENLAYOUT_SIZE_NORMAL to "normal",
    Configuration.SCREENLAYOUT_SIZE_LARGE to "large",
    Configuration.SCREENLAYOUT_SIZE_XLARGE to "xlarge",
)

fun screenLongName(screenLayout: Int): String = named(
    screenLayout and Configuration.SCREENLAYOUT_LONG_MASK,
    Configuration.SCREENLAYOUT_LONG_UNDEFINED to "undefined",
    Configuration.SCREENLAYOUT_LONG_NO to "no",
    Configuration.SCREENLAYOUT_LONG_YES to "yes",
)

fun screenRoundName(screenLayout: Int): String = named(
    screenLayout and Configuration.SCREENLAYOUT_ROUND_MASK,
    Configuration.SCREENLAYOUT_ROUND_UNDEFINED to "undefined",
    Configuration.SCREENLAYOUT_ROUND_NO to "no",
    Configuration.SCREENLAYOUT_ROUND_YES to "yes",
)

fun layoutDirectionName(screenLayout: Int): String = named(
    screenLayout and Configuration.SCREENLAYOUT_LAYOUTDIR_MASK,
    Configuration.SCREENLAYOUT_LAYOUTDIR_UNDEFINED to "undefined",
    Configuration.SCREENLAYOUT_LAYOUTDIR_LTR to "left to right",
    Configuration.SCREENLAYOUT_LAYOUTDIR_RTL to "right to left",
)

fun colorModeWideGamutName(colorMode: Int): String = named(
    colorMode and Configuration.COLOR_MODE_WIDE_COLOR_GAMUT_MASK,
    Configuration.COLOR_MODE_WIDE_COLOR_GAMUT_UNDEFINED to "undefined",
    Configuration.COLOR_MODE_WIDE_COLOR_GAMUT_NO to "no",
    Configuration.COLOR_MODE_WIDE_COLOR_GAMUT_YES to "yes",
)

fun colorModeHdrName(colorMode: Int): String = named(
    colorMode and Configuration.COLOR_MODE_HDR_MASK,
    Configuration.COLOR_MODE_HDR_UNDEFINED to "undefined",
    Configuration.COLOR_MODE_HDR_NO to "no",
    Configuration.COLOR_MODE_HDR_YES to "yes",
)

// The UI mode type is decoded by uiModeTypeName in DeviceLogic.kt.

fun uiModeNightName(uiMode: Int): String = named(
    uiMode and Configuration.UI_MODE_NIGHT_MASK,
    Configuration.UI_MODE_NIGHT_UNDEFINED to "undefined",
    Configuration.UI_MODE_NIGHT_NO to "no",
    Configuration.UI_MODE_NIGHT_YES to "yes",
)

fun touchscreenName(value: Int): String = named(
    value,
    Configuration.TOUCHSCREEN_UNDEFINED to "undefined",
    Configuration.TOUCHSCREEN_NOTOUCH to "none",
    2 to "stylus (deprecated value)", // Configuration.TOUCHSCREEN_STYLUS, deprecated in API 16
    Configuration.TOUCHSCREEN_FINGER to "finger",
)

fun keyboardName(value: Int): String = named(
    value,
    Configuration.KEYBOARD_UNDEFINED to "undefined",
    Configuration.KEYBOARD_NOKEYS to "no keys",
    Configuration.KEYBOARD_QWERTY to "QWERTY",
    Configuration.KEYBOARD_12KEY to "12 key",
)

fun navigationName(value: Int): String = named(
    value,
    Configuration.NAVIGATION_UNDEFINED to "undefined",
    Configuration.NAVIGATION_NONAV to "none",
    Configuration.NAVIGATION_DPAD to "D-pad",
    Configuration.NAVIGATION_TRACKBALL to "trackball",
    Configuration.NAVIGATION_WHEEL to "wheel",
)

/** keyboardHidden, hardKeyboardHidden and navigationHidden share the values 0 undefined, 1 no, 2 yes. */
fun hiddenName(value: Int): String = named(value, 0 to "undefined", 1 to "exposed", 2 to "hidden")

fun orientationName(value: Int): String = named(
    value,
    Configuration.ORIENTATION_UNDEFINED to "undefined",
    Configuration.ORIENTATION_PORTRAIT to "portrait",
    Configuration.ORIENTATION_LANDSCAPE to "landscape",
    3 to "square (deprecated value)", // Configuration.ORIENTATION_SQUARE, deprecated in API 16
)

/** config_navBarInteractionMode and Settings.Secure "navigation_mode" use the same three values. */
fun navBarModeName(mode: Int): String = named(mode, 0 to "three buttons", 1 to "two buttons", 2 to "gestures")

fun nightModeName(mode: Int): String = named(
    mode,
    UiModeManager.MODE_NIGHT_AUTO to "automatic",
    UiModeManager.MODE_NIGHT_NO to "off",
    UiModeManager.MODE_NIGHT_YES to "on",
    UiModeManager.MODE_NIGHT_CUSTOM to "custom schedule",
)

fun matchContentFrameRateName(value: Int): String = named(
    value,
    DisplayManager.MATCH_CONTENT_FRAMERATE_UNKNOWN to "unknown",
    DisplayManager.MATCH_CONTENT_FRAMERATE_NEVER to "never",
    DisplayManager.MATCH_CONTENT_FRAMERATE_SEAMLESSS_ONLY to "seamless only",
    DisplayManager.MATCH_CONTENT_FRAMERATE_ALWAYS to "always",
)

fun hdrConversionName(mode: Int): String = named(
    mode,
    HdrConversionMode.HDR_CONVERSION_UNSUPPORTED to "unsupported",
    HdrConversionMode.HDR_CONVERSION_PASSTHROUGH to "passthrough",
    HdrConversionMode.HDR_CONVERSION_SYSTEM to "system",
    HdrConversionMode.HDR_CONVERSION_FORCE to "force",
)

fun connectionToSinkName(value: Int): String = named(
    value,
    DeviceProductInfo.CONNECTION_TO_SINK_UNKNOWN to "unknown",
    DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN to "built in",
    DeviceProductInfo.CONNECTION_TO_SINK_DIRECT to "direct",
    DeviceProductInfo.CONNECTION_TO_SINK_TRANSITIVE to "transitive",
)

fun videoInputTypeName(value: Int): String = named(
    value,
    DeviceProductInfo.VIDEO_INPUT_TYPE_UNKNOWN to "unknown",
    DeviceProductInfo.VIDEO_INPUT_TYPE_ANALOG to "analogue",
    DeviceProductInfo.VIDEO_INPUT_TYPE_DIGITAL to "digital",
)
