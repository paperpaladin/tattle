// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.view.InputDevice
import android.view.KeyEvent
import java.util.Locale

// Pure decoding for the input and haptics section. Nothing here touches the system, so it runs in plain JUnit.

/** The characters of a name that are safe in a field id. Dots are removed, so a slug never adds a segment. */
internal fun inputTabSlug(name: String): String =
    name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_-]+"), "_").trim('_').ifEmpty { "unnamed" }

/**
 * An id segment for a named thing in a list: its number, a dot and the slug of its name. The number is the device id
 * or the position in the list, so two names that reduce to the same slug (for example "a.b" and "a_b") still get
 * different keys. The number holds digits only and the slug holds no dot, so two different pairs never join to the
 * same text.
 */
internal fun inputTabKey(number: Int, name: String): String = "$number.${inputTabSlug(name)}"

// More specific sources come first. A stylus that is also a Bluetooth stylus is named once, as the more specific one.
private val inputTabSourceTable = listOf(
    InputDevice.SOURCE_BLUETOOTH_STYLUS to "Bluetooth stylus",
    InputDevice.SOURCE_STYLUS to "stylus",
    InputDevice.SOURCE_TOUCHSCREEN to "touchscreen",
    InputDevice.SOURCE_KEYBOARD to "keyboard",
    InputDevice.SOURCE_DPAD to "D-pad",
    InputDevice.SOURCE_GAMEPAD to "gamepad",
    InputDevice.SOURCE_JOYSTICK to "joystick",
    InputDevice.SOURCE_MOUSE_RELATIVE to "relative mouse",
    InputDevice.SOURCE_MOUSE to "mouse",
    InputDevice.SOURCE_TRACKBALL to "trackball",
    InputDevice.SOURCE_TOUCHPAD to "touchpad",
    InputDevice.SOURCE_TOUCH_NAVIGATION to "touch navigation",
    InputDevice.SOURCE_ROTARY_ENCODER to "rotary encoder",
    InputDevice.SOURCE_SENSOR to "sensor",
    InputDevice.SOURCE_HDMI to "HDMI",
)

/** The names of the sources in a bit mask. Bits that no name covers are shown as hexadecimal, never dropped. */
internal fun inputTabSourceNames(sources: Int): List<String> {
    var left = sources
    val names = ArrayList<String>()
    for ((mask, name) in inputTabSourceTable) {
        if (sources and mask == mask && left and mask != 0) {
            names += name
            left = left and mask.inv()
        }
    }
    if (left != 0) names += "other 0x" + Integer.toHexString(left)
    return names.ifEmpty { listOf("none") }
}

internal fun inputTabKeyboardTypeName(type: Int): String = when (type) {
    InputDevice.KEYBOARD_TYPE_NONE -> "none"
    InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC -> "non-alphabetic"
    InputDevice.KEYBOARD_TYPE_ALPHABETIC -> "alphabetic"
    else -> "unknown ($type)"
}

/** KeyCharacterMap.getKeyboardType(): the kind of key map a device has. -1 is the virtual keyboard map. */
internal fun inputTabKeyMapName(type: Int): String = when (type) {
    -1 -> "virtual keyboard"
    1 -> "numeric"
    2 -> "predictive"
    3 -> "alphabetic"
    4 -> "full"
    5 -> "special function"
    else -> "unknown ($type)"
}

private val inputTabAxisTable = mapOf(
    0 to "X", 1 to "Y", 2 to "pressure", 3 to "size", 4 to "touch major", 5 to "touch minor", 6 to "tool major",
    7 to "tool minor", 8 to "orientation", 9 to "vertical scroll", 10 to "horizontal scroll", 11 to "Z", 12 to "RX",
    13 to "RY", 14 to "RZ", 15 to "hat X", 16 to "hat Y", 17 to "left trigger", 18 to "right trigger", 19 to "throttle",
    20 to "rudder", 21 to "wheel", 22 to "gas", 23 to "brake", 24 to "distance", 25 to "tilt", 26 to "scroll",
    27 to "relative X", 28 to "relative Y",
)

/** The name of a MotionEvent axis: the named axes 0 to 28 and the generic ones 32 to 47. */
internal fun inputTabAxisName(axis: Int): String = inputTabAxisTable[axis]
    ?: if (axis in 32..47) "generic ${axis - 31}" else "axis $axis"

/** The axes the specification names (x, y, pressure, size, touch major and minor) first, then the rest by number. */
internal fun inputTabAxisRank(axis: Int): Int = if (axis in 0..5) axis else 100 + axis

internal fun inputTabAxisOrder(axes: List<Int>): List<Int> = axes.sortedBy(::inputTabAxisRank)

/** "min 0, max 1079, flat 0, fuzz 0, resolution 1" with whole numbers shown without a decimal point. */
internal fun inputTabRangeText(min: Float, max: Float, flat: Float, fuzz: Float, resolution: Float): String {
    fun n(v: Float) = if (Math.abs(v) < 1e9f && v == Math.rint(v.toDouble()).toFloat()) v.toLong().toString() else v.toString()
    return "min ${n(min)}, max ${n(max)}, flat ${n(flat)}, fuzz ${n(fuzz)}, resolution ${n(resolution)}"
}

/** Key codes asked about with KeyCharacterMap.deviceHasKey, with the names shown. */
internal val inputTabKeys: List<Pair<Int, String>> = listOf(
    KeyEvent.KEYCODE_BACK to "Back",
    KeyEvent.KEYCODE_HOME to "Home",
    KeyEvent.KEYCODE_MENU to "Menu",
    KeyEvent.KEYCODE_SEARCH to "Search",
    KeyEvent.KEYCODE_VOLUME_UP to "Volume up",
    KeyEvent.KEYCODE_VOLUME_DOWN to "Volume down",
    KeyEvent.KEYCODE_VOLUME_MUTE to "Volume mute",
    KeyEvent.KEYCODE_POWER to "Power",
    KeyEvent.KEYCODE_CAMERA to "Camera",
    KeyEvent.KEYCODE_FOCUS to "Focus",
    KeyEvent.KEYCODE_ASSIST to "Assist",
    KeyEvent.KEYCODE_VOICE_ASSIST to "Voice assist",
    KeyEvent.KEYCODE_APP_SWITCH to "App switch",
    KeyEvent.KEYCODE_HEADSETHOOK to "Headset hook",
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE to "Media play/pause",
    KeyEvent.KEYCODE_MEDIA_NEXT to "Media next",
    KeyEvent.KEYCODE_MEDIA_PREVIOUS to "Media previous",
    KeyEvent.KEYCODE_F1 to "F1", KeyEvent.KEYCODE_F2 to "F2", KeyEvent.KEYCODE_F3 to "F3", KeyEvent.KEYCODE_F4 to "F4",
    KeyEvent.KEYCODE_F5 to "F5", KeyEvent.KEYCODE_F6 to "F6", KeyEvent.KEYCODE_F7 to "F7", KeyEvent.KEYCODE_F8 to "F8",
    KeyEvent.KEYCODE_F9 to "F9", KeyEvent.KEYCODE_F10 to "F10", KeyEvent.KEYCODE_F11 to "F11", KeyEvent.KEYCODE_F12 to "F12",
    KeyEvent.KEYCODE_STEM_PRIMARY to "Stem primary",
    KeyEvent.KEYCODE_STEM_1 to "Stem 1",
    KeyEvent.KEYCODE_STEM_2 to "Stem 2",
    KeyEvent.KEYCODE_STEM_3 to "Stem 3",
    KeyEvent.KEYCODE_BRIGHTNESS_DOWN to "Brightness down",
    KeyEvent.KEYCODE_BRIGHTNESS_UP to "Brightness up",
    KeyEvent.KEYCODE_DPAD_CENTER to "D-pad centre",
)

/** "2 of 3: Back, Menu" for the keys that are present, or "none of 3". */
internal fun inputTabKeyListText(names: List<String>, present: List<Boolean>): String {
    val have = names.filterIndexed { i, _ -> present.getOrNull(i) == true }
    return if (have.isEmpty()) "none of ${names.size}" else "${have.size} of ${names.size}: ${have.joinToString(", ")}"
}

/** The answer of Vibrator.areEffectsSupported for one effect: 1 yes, 2 no, 0 the system cannot tell. */
internal fun hapticSupportName(code: Int): String = when (code) {
    1 -> "supported"
    2 -> "not supported"
    0 -> "unknown to the system"
    else -> "unknown code $code"
}

/** The predefined effects that are public constants of VibrationEffect: click 0, double click 1, tick 2, heavy click 5. */
internal val hapticEffects: List<Pair<Int, String>> = listOf(0 to "click", 1 to "double click", 2 to "tick", 5 to "heavy click")

/** The public primitives of VibrationEffect.Composition. PRIMITIVE_NOOP (0) is hidden and is not asked about. */
internal val hapticPrimitives: List<Pair<Int, String>> = listOf(
    1 to "click", 2 to "thud", 3 to "spin", 4 to "quick rise", 5 to "slow rise", 6 to "quick fall", 7 to "tick", 8 to "low tick",
)

internal fun inputTabBatteryStatusName(status: Int): String = when (status) {
    1 -> "unknown"
    2 -> "charging"
    3 -> "discharging"
    4 -> "not charging"
    5 -> "full"
    else -> "unknown ($status)"
}

internal fun inputTabLightTypeName(type: Int): String = when (type) {
    8 -> "microphone"
    10 -> "application"
    10001 -> "input"
    10002 -> "player ID"
    10003 -> "keyboard backlight"
    else -> "type $type"
}
