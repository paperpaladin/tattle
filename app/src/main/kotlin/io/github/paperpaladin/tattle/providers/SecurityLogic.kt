// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import java.util.Locale

// Pure decoding for the users, security and accessibility section. No Android objects are used,
// only the integer values the platform documents, so each table can be tested on the JVM.

/** DevicePolicyManager.getPasswordComplexity(): PASSWORD_COMPLEXITY_NONE, LOW, MEDIUM and HIGH. */
internal fun policyPasswordComplexityName(value: Int): String = when (value) {
    0 -> "none: no screen lock, or a swipe"
    0x10000 -> "low: a pattern or a PIN or password that may be repeating or ordered"
    0x30000 -> "medium: a PIN with no repeating or ordered digits, 4 or more long, or a password of 4 or more"
    0x50000 -> "high: a PIN of 8 or more with no repeating or ordered digits, or a password of 6 or more"
    else -> "unknown (0x${Integer.toHexString(value)})"
}

/** DevicePolicyManager.getMinimumRequiredWifiSecurityLevel(): WIFI_SECURITY_*. */
internal fun policyWifiSecurityName(value: Int): String = when (value) {
    0 -> "open networks allowed"
    1 -> "personal (WPA2 or WPA3 with a password) or better"
    2 -> "enterprise (EAP) or better"
    3 -> "enterprise 192-bit only"
    4 -> "personal WPA only"
    else -> "unknown ($value)"
}

/** BiometricManager.canAuthenticate() results, including the two added in Android 16. */
internal fun securityBiometricResultName(value: Int): String = when (value) {
    0 -> "can authenticate (BIOMETRIC_SUCCESS)"
    1 -> "hardware unavailable (BIOMETRIC_ERROR_HW_UNAVAILABLE)"
    11 -> "nothing enrolled (BIOMETRIC_ERROR_NONE_ENROLLED)"
    12 -> "no hardware (BIOMETRIC_ERROR_NO_HARDWARE)"
    15 -> "security update required (BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED)"
    20 -> "identity check not active (BIOMETRIC_ERROR_IDENTITY_CHECK_NOT_ACTIVE)"
    21 -> "not enabled for apps (BIOMETRIC_ERROR_NOT_ENABLED_FOR_APPS)"
    else -> "unknown result ($value)"
}

/** ActivityManager.getLockTaskModeState(). */
internal fun userLockTaskName(value: Int): String = when (value) {
    0 -> "not locked (LOCK_TASK_MODE_NONE)"
    1 -> "locked by a device policy controller (LOCK_TASK_MODE_LOCKED)"
    2 -> "screen pinned by the user (LOCK_TASK_MODE_PINNED)"
    else -> "unknown ($value)"
}

/** CaptioningManager.CaptionStyle.edgeType. */
internal fun a11yCaptionEdgeName(value: Int): String = when (value) {
    -1 -> "unspecified, the app decides"
    0 -> "none"
    1 -> "outline"
    2 -> "drop shadow"
    3 -> "raised"
    4 -> "depressed"
    else -> "unknown ($value)"
}

/** CaptionStyle colours use 0x00FFFFFE for "not set". */
internal fun a11yCaptionColourName(argb: Int): String =
    if (argb == 0x00FFFFFE) "not set" else String.format(Locale.ROOT, "#%08x", argb)

/** UiModeManager.getContrast(): 0 standard, 0.5 medium, 1 high; below zero is a reduced level on releases that allow it. */
internal fun a11yContrastName(value: Float): String = when {
    value.isNaN() -> "unknown"
    value < 0f -> "reduced ($value)"
    value < 0.25f -> "standard ($value)"
    value < 0.75f -> "medium ($value)"
    else -> "high ($value)"
}

/** Settings.Secure accessibility_display_daltonizer: -1 off, then the colour-correction modes. */
internal fun a11yDaltonizerName(raw: String): String = when (raw.trim().toIntOrNull()) {
    -1 -> "$raw, off"
    0 -> "$raw, greyscale (monochromacy)"
    11 -> "$raw, red-weak (protanomaly)"
    12 -> "$raw, green-weak (deuteranomaly)"
    13 -> "$raw, blue-weak (tritanomaly)"
    else -> "$raw, unknown mode"
}

/** AccessibilityServiceInfo feedback type bits, as separate names. Unknown bits are kept as hex. */
internal val A11Y_FEEDBACK_TYPES: List<Pair<Int, String>> = listOf(
    1 to "spoken", 2 to "haptic", 4 to "audible", 8 to "visual", 16 to "generic", 32 to "braille",
)

internal fun a11yFeedbackNames(mask: Int): String {
    val known = A11Y_FEEDBACK_TYPES.filter { mask and it.first != 0 }.map { it.second }
    val rest = mask and A11Y_FEEDBACK_TYPES.fold(0) { acc, p -> acc or p.first }.inv()
    val all = if (rest != 0) known + "0x${Integer.toHexString(rest)}" else known
    return if (all.isEmpty()) "none" else all.joinToString(" + ")
}

/** The restrictions that are set in a Bundle turned into a Map: only entries whose value is true, sorted. */
internal fun userRestrictionList(restrictions: Map<String, Any?>): List<String> =
    restrictions.filter { it.value == true }.keys.sorted()

internal fun userRestrictionText(restrictions: Map<String, Any?>): String {
    val set = userRestrictionList(restrictions)
    return if (set.isEmpty()) "none set" else "${set.size} set: ${set.joinToString(", ")}"
}

/** "3 h 5 min", "42 s", "2 d 1 h": the two largest non-zero units. */
internal fun securityDuration(ms: Long): String {
    if (ms < 0) return "in the future"
    val s = ms / 1000
    val parts = listOf(s / 86400 to "d", s % 86400 / 3600 to "h", s % 3600 / 60 to "min", s % 60 to "s").filter { it.first > 0 }
    return if (parts.isEmpty()) "under a second" else parts.take(2).joinToString(" ") { "${it.first} ${it.second}" }
}

/**
 * BiometricManager.getLastAuthenticationTime() is in the SystemClock.elapsedRealtime() time base, and
 * BIOMETRIC_NO_AUTHENTICATION (-1) means none since boot.
 */
internal fun securityLastAuthText(value: Long, nowElapsed: Long): String =
    if (value < 0) "no successful authentication since boot"
    else "${securityDuration(nowElapsed - value)} ago (${value} ms after boot)"
