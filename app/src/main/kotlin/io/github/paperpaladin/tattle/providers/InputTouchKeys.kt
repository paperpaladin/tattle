// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.view.Display
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.ViewConfiguration
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

// Part 2, touch: system features and stylus. ids input.touch.*
// Part 3, keys: ids input.keys.*

private val inputTabTouchFeatures = listOf(
    PackageManager.FEATURE_TOUCHSCREEN to R.string.input_touch_touchscreen,
    PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH to R.string.input_touch_multitouch,
    PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_DISTINCT to R.string.input_touch_distinct,
    PackageManager.FEATURE_TOUCHSCREEN_MULTITOUCH_JAZZHAND to R.string.input_touch_jazzhand,
    PackageManager.FEATURE_FAKETOUCH to R.string.input_touch_faketouch,
    PackageManager.FEATURE_FAKETOUCH_MULTITOUCH_DISTINCT to R.string.input_touch_faketouch_distinct,
    PackageManager.FEATURE_FAKETOUCH_MULTITOUCH_JAZZHAND to R.string.input_touch_faketouch_jazzhand,
)

internal fun inputTabTouchFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val pm = context.packageManager
    val hw = Stability.PERMANENT_HARDWARE
    val features = inputTabTouchFeatures.map { (feature, label) ->
        inputTabField("input.touch.${feature.removePrefix("android.hardware.").replace('.', '_')}", s(label), "PackageManager.hasSystemFeature($feature)", hw) {
            pm.hasSystemFeature(feature)
        }
    }
    return features + listOf(
        inputTabField("input.touch.configuration", s(R.string.input_touch_configuration), "Configuration.touchscreen") {
            inputTabTouchscreenName(context.resources.configuration.touchscreen)
        },
        // The measured count comes from the interactive touch test of a later milestone. No public API reports it.
        Field(
            "input.touch.max_points", s(R.string.input_touch_max_points),
            FieldValue.Unavailable(s(R.string.input_touch_max_points_reason)), "interactive touch test (later milestone)",
        ),
        // There is no public system feature for a stylus in platform 37.2 (features.txt), so the answer is read from the devices.
        inputTabField("input.touch.stylus_device", s(R.string.input_touch_stylus), "InputDevice.supportsSource(SOURCE_STYLUS) over InputDevice.getDeviceIds()", hw, minSdk = 21) {
            val names = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }
                .filter { it.supportsSource(InputDevice.SOURCE_STYLUS) }.map { it.name }
            if (names.isEmpty()) "no input device reports a stylus source" else names
        },
        inputTabField("input.touch.stylus_pointer_icon", s(R.string.input_touch_stylus_icon), "InputManager.isStylusPointerIconEnabled()", minSdk = 34) {
            context.getSystemService(InputManager::class.java).isStylusPointerIconEnabled
        },
        inputTabField("input.touch.usi_version", s(R.string.input_touch_usi), "InputManager.getHostUsiVersion(Display)", hw, minSdk = 34) {
            val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            context.getSystemService(InputManager::class.java).getHostUsiVersion(display)?.let { "${it.majorVersion}.${it.minorVersion}" }
        },
        inputTabField("input.touch.obscuring_opacity", s(R.string.input_touch_obscuring), "InputManager.getMaximumObscuringOpacityForTouch()", minSdk = 31) {
            context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
        },
    )
}

private fun inputTabTouchscreenName(t: Int): String = when (t) {
    1 -> "none"
    2 -> "stylus (deprecated value)"
    3 -> "finger"
    else -> "undefined ($t)"
}

internal fun inputTabKeyFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val hw = Stability.PERMANENT_HARDWARE
    val codes = inputTabKeys.map { it.first }.toIntArray()
    val names = inputTabKeys.map { it.second }
    return listOf(
        inputTabField("input.keys.present", s(R.string.input_keys_present), "KeyCharacterMap.deviceHasKeys(int[])", hw) {
            inputTabKeyListText(names, KeyCharacterMap.deviceHasKeys(codes).toList())
        },
        inputTabField("input.keys.permanent_menu", s(R.string.input_keys_menu), "ViewConfiguration.hasPermanentMenuKey()", hw, minSdk = 14) {
            ViewConfiguration.get(context.applicationContext).hasPermanentMenuKey()
        },
    ) + inputTabKeys.map { (code, name) ->
        inputTabField("input.keys.key_$code", context.getString(R.string.input_keys_one, name), "KeyCharacterMap.deviceHasKey($code)", hw) {
            KeyCharacterMap.deviceHasKey(code)
        }
    }
}
