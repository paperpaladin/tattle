// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.hardware.SensorManager
import android.hardware.input.InputManager
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

// Part 1: one group of rows per input device, ids input.<deviceId>.<name slug>.<row>. The name, vendor ID, product ID
// and raw source mask are fp.input.devices (fingerprint tab) and are not repeated.

// The sources shown by the "supports" row, as asked by InputDevice.supportsSource().
private val inputTabMainSources = listOf(
    InputDevice.SOURCE_TOUCHSCREEN, InputDevice.SOURCE_KEYBOARD, InputDevice.SOURCE_DPAD, InputDevice.SOURCE_GAMEPAD,
    InputDevice.SOURCE_JOYSTICK, InputDevice.SOURCE_MOUSE, InputDevice.SOURCE_STYLUS, InputDevice.SOURCE_TOUCHPAD,
    InputDevice.SOURCE_TRACKBALL, InputDevice.SOURCE_ROTARY_ENCODER, InputDevice.SOURCE_SENSOR,
)

internal fun inputTabDeviceFields(context: Context): List<Field> {
    val manager = context.getSystemService(InputManager::class.java)
    val ids = try {
        manager.inputDeviceIds.toList()
    } catch (t: Throwable) {
        return listOf(
            inputTabField("input.count", context.getString(R.string.input_count), "InputManager.getInputDeviceIds()") { throw t },
        )
    }
    val count = inputTabField(
        "input.count", context.getString(R.string.input_count), "InputManager.getInputDeviceIds()", Stability.PERMANENT_HARDWARE,
    ) { ids.size }
    return listOf(count) + ids.flatMap { id ->
        try {
            val device = manager.getInputDevice(id)
            if (device == null) {
                listOf(inputTabField("input.$id.device", context.getString(R.string.input_device_gone, id), "InputManager.getInputDevice($id)") { null })
            } else {
                inputTabOneDevice(context, id, device)
            }
        } catch (t: Throwable) {
            listOf(inputTabField("input.$id.device", context.getString(R.string.input_device_gone, id), "InputManager.getInputDevice($id)") { throw t })
        }
    }
}

private fun inputTabOneDevice(context: Context, deviceId: Int, d: InputDevice): List<Field> {
    // The name of an attached keyboard, mouse or controller is set by its owner or carries its address, and it goes
    // into every label and id below, so an external device is numbered instead.
    val name = try { if (Build.VERSION.SDK_INT >= 29 && d.isExternal) "" else d.name ?: "" } catch (t: Throwable) { "" }
    val p = "input." + inputTabKey(deviceId, name)
    // The label starts with the device name, since the rows of every device are shown in one list.
    fun label(res: Int) = context.getString(R.string.input_label, name.ifBlank { "device $deviceId" }, context.getString(res))
    val hw = Stability.PERMANENT_HARDWARE
    return listOf(
        inputTabField("$p.descriptor", label(R.string.input_dev_descriptor), "InputDevice.getDescriptor()", hw, sensitive = true) { d.descriptor },
        inputTabField("$p.sources", label(R.string.input_dev_sources), "InputDevice.getSources()", hw) {
            inputTabSourceNames(d.sources).joinToString(", ") + " (0x" + Integer.toHexString(d.sources) + ")"
        },
        inputTabField("$p.supports", label(R.string.input_dev_supports), "InputDevice.supportsSource(int)", hw, minSdk = 21) {
            inputTabMainSources.filter { d.supportsSource(it) }.flatMap { inputTabSourceNames(it) }.ifEmpty { listOf("none") }
        },
        inputTabField("$p.keyboard_type", label(R.string.input_dev_kbtype), "InputDevice.getKeyboardType()", hw) {
            inputTabKeyboardTypeName(d.keyboardType)
        },
        inputTabHidden(context, "$p.keyboard_layout_type", label(R.string.input_dev_kblayout), "InputDevice.getKeyboardLayoutType() (34)"),
        inputTabHidden(context, "$p.keyboard_language_tag", label(R.string.input_dev_kblang), "InputDevice.getKeyboardLanguageTag() (34)"),
        inputTabField("$p.virtual", label(R.string.input_dev_virtual), "InputDevice.isVirtual()", hw, minSdk = 16) { d.isVirtual },
        inputTabField("$p.external", label(R.string.input_dev_external), "InputDevice.isExternal()", hw, minSdk = 29) { d.isExternal },
        inputTabField("$p.enabled", label(R.string.input_dev_enabled), "InputDevice.isEnabled()", minSdk = 27) { d.isEnabled },
        inputTabField("$p.microphone", label(R.string.input_dev_mic), "InputDevice.hasMicrophone()", hw, minSdk = 23) { d.hasMicrophone() },
        inputTabField("$p.controller_number", label(R.string.input_dev_controller), "InputDevice.getControllerNumber()", minSdk = 19) {
            d.controllerNumber
        },
        inputTabField("$p.vibrator", label(R.string.input_dev_vibrator), "InputDevice.getVibrator(): hasVibrator(), hasAmplitudeControl()", hw, minSdk = 16) {
            val v = d.vibrator
            "vibrator ${v.hasVibrator()}, amplitude control ${v.hasAmplitudeControl()}"
        },
        inputTabField("$p.vibrator_ids", label(R.string.input_dev_vibrator_ids), "InputDevice.getVibratorManager().getVibratorIds()", hw, minSdk = 31) {
            d.vibratorManager.vibratorIds.toList()
        },
        inputTabField("$p.battery", label(R.string.input_dev_battery), "InputDevice.getBatteryState(): isPresent(), getStatus(), getCapacity()", minSdk = 31) {
            val b = d.batteryState
            if (b.isPresent) "present, ${inputTabBatteryStatusName(b.status)}, ${b.capacity.takeUnless { it.isNaN() }?.let { "${Math.round(it * 100)} %" } ?: "capacity unknown"}"
            else "no battery"
        },
        inputTabField("$p.lights", label(R.string.input_dev_lights), "InputDevice.getLightsManager().getLights(): getType(), getName()", hw, minSdk = 31) {
            val lights = d.lightsManager.lights
            if (lights.isEmpty()) "none" else "${lights.size}: " + lights.joinToString(", ") { "${inputTabLightTypeName(it.type)} (${it.name})" }
        },
        inputTabField("$p.sensors", label(R.string.input_dev_sensors), "InputDevice.getSensorManager().getSensorList(TYPE_ALL)", hw, minSdk = 31) {
            val sm: SensorManager = d.sensorManager
            "present, ${sm.getSensorList(android.hardware.Sensor.TYPE_ALL).size} sensors"
        },
        inputTabField("$p.key_map", label(R.string.input_dev_kcm), "InputDevice.getKeyCharacterMap().getKeyboardType()", hw) {
            inputTabKeyMapName(d.keyCharacterMap.keyboardType)
        },
        // The letters at the top row of a keyboard show whether its layout is QWERTY, AZERTY, QWERTZ or another. Audit row 50.
        inputTabField("$p.letters", label(R.string.input_dev_letters), "InputDevice.getKeyCodeForKeyLocation(int)", Stability.USER_CHANGEABLE, sensitive = true, minSdk = 33) {
            if (d.keyboardType != InputDevice.KEYBOARD_TYPE_ALPHABETIC) {
                FieldValue.Unavailable(context.getString(R.string.input_not_alphabetic))
            } else {
                listOf(KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_R, KeyEvent.KEYCODE_T, KeyEvent.KEYCODE_Y)
                    .joinToString(" ") { KeyEvent.keyCodeToString(d.getKeyCodeForKeyLocation(it)).removePrefix("KEYCODE_") }
            }
        },
        // Display ids are 37.0 in api-versions.xml, so the row is attempted from API 37.
        inputTabField("$p.display", label(R.string.input_dev_display), "InputDevice.getAssociatedDisplayId()", minSdk = 37) { d.associatedDisplayId },
        inputTabHidden(context, "$p.bus", label(R.string.input_dev_bus), "InputDevice bus (36 or 37)"),
    ) + inputTabRangeFields(context, p, ::label, d)
}

private fun inputTabRangeFields(context: Context, p: String, label: (Int) -> String, d: InputDevice): List<Field> {
    // The axes the specification names (x, y, pressure, size, touch major, touch minor) come first within each source.
    val ranges = try {
        d.motionRanges.sortedWith(compareBy({ it.source }, { inputTabAxisRank(it.axis) }))
    } catch (t: Throwable) {
        return listOf(inputTabField("$p.ranges", label(R.string.input_dev_ranges), "InputDevice.getMotionRanges()", Stability.PERMANENT_HARDWARE) { throw t })
    }
    val summary = inputTabField("$p.ranges", label(R.string.input_dev_ranges), "InputDevice.getMotionRanges()", Stability.PERMANENT_HARDWARE) {
        if (ranges.isEmpty()) "none" else ranges.size.toString()
    }
    return listOf(summary) + ranges.map { r ->
        inputTabField(
            "$p.range.${Integer.toHexString(r.source)}.${r.axis}",
            context.getString(R.string.input_label, label(R.string.input_dev_range), "${inputTabAxisName(r.axis)}, ${inputTabSourceNames(r.source).joinToString("/")}"),
            "InputDevice.getMotionRanges(): MotionRange.getMin(), getMax(), getFlat(), getFuzz(), getResolution()",
            Stability.PERMANENT_HARDWARE,
        ) { inputTabRangeText(r.min, r.max, r.flat, r.fuzz, r.resolution) }
    }
}
