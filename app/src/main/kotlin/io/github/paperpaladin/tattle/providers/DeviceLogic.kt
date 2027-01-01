// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.pm.PackageManager
import android.content.res.Configuration

// Pure logic for the device tab: no Android calls, only compile-time constants, so it runs in plain JUnit.

/** Parses `getprop` output, one `[name]: [value]` per line. A value may span several lines. */
// ponytail: a multi-line value with an inner line ending in ']' is cut there. getprop output has no escaping to do better.
fun parseGetprop(output: String): Map<String, String> {
    val props = LinkedHashMap<String, String>()
    var name: String? = null
    val value = StringBuilder()
    fun flush() {
        name?.let { props[it] = value.toString().removeSuffix("]") }
        name = null
        value.setLength(0)
    }
    for (line in output.lines()) {
        val split = line.indexOf("]: [")
        if (line.startsWith("[") && split > 0) {
            flush()
            name = line.substring(1, split)
            value.append(line.substring(split + 4))
        } else if (name != null && !value.endsWith("]")) {
            value.append('\n').append(line)
        }
    }
    flush()
    return props
}

/** Parses a build.prop file: `name=value` lines. Comments, blank lines and `import` lines are skipped. */
fun parseBuildProp(text: String): Map<String, String> {
    val props = LinkedHashMap<String, String>()
    for (raw in text.lines()) {
        val line = raw.trim()
        val eq = line.indexOf('=')
        if (line.startsWith("#") || eq <= 0) continue
        props[line.substring(0, eq).trim()] = line.substring(eq + 1).trim()
    }
    return props
}

private val sensitivePropWords =
    listOf("serial", "imei", "meid", "imsi", "iccid", "macaddr", "mac_addr", "hostname", "device_name", "bluetooth.name",
        "bdaddr", "psno", "oem.sno")

/** Whether a property name suggests an identifier or personal data, so it is redacted on export. */
// ponytail: name matching only. An OEM property with an unusual name is missed; extend the list when one is seen.
fun isSensitiveProp(name: String): Boolean = sensitivePropWords.any { name.contains(it, ignoreCase = true) }

enum class DeviceType { WATCH, TV, CAR, VR_HEADSET, PC, FOLDABLE, TABLET, PHONE }

/**
 * Classifies the device from UiModeManager.getCurrentModeType(), the declared system features and
 * Configuration.smallestScreenWidthDp.
 */
// ponytail: a foldable is detected only by the hinge angle sensor feature (API 30). A foldable without
// that sensor reads as phone or tablet; androidx.window would be needed to do better.
fun classifyDeviceType(uiModeType: Int, features: Set<String>, smallestWidthDp: Int): DeviceType = when {
    PackageManager.FEATURE_WATCH in features || uiModeType == Configuration.UI_MODE_TYPE_WATCH -> DeviceType.WATCH
    PackageManager.FEATURE_LEANBACK in features || uiModeType == Configuration.UI_MODE_TYPE_TELEVISION -> DeviceType.TV
    // The car UI mode alone is not enough: a phone in a car dock reports it too.
    PackageManager.FEATURE_AUTOMOTIVE in features -> DeviceType.CAR
    uiModeType == Configuration.UI_MODE_TYPE_VR_HEADSET -> DeviceType.VR_HEADSET
    PackageManager.FEATURE_PC in features -> DeviceType.PC
    PackageManager.FEATURE_SENSOR_HINGE_ANGLE in features -> DeviceType.FOLDABLE
    smallestWidthDp >= 600 -> DeviceType.TABLET
    else -> DeviceType.PHONE
}

fun uiModeTypeName(type: Int): String = when (type) {
    Configuration.UI_MODE_TYPE_UNDEFINED -> "undefined"
    Configuration.UI_MODE_TYPE_NORMAL -> "normal"
    Configuration.UI_MODE_TYPE_DESK -> "desk"
    Configuration.UI_MODE_TYPE_CAR -> "car"
    Configuration.UI_MODE_TYPE_TELEVISION -> "television"
    Configuration.UI_MODE_TYPE_APPLIANCE -> "appliance"
    Configuration.UI_MODE_TYPE_WATCH -> "watch"
    Configuration.UI_MODE_TYPE_VR_HEADSET -> "VR headset"
    else -> "unknown"
} + " ($type)"

private val emulatorHardware = setOf("goldfish", "ranchu", "vbox86", "cutf_cvm", "cutf")

/**
 * Emulator and virtual machine signals found in the given Build values and system properties.
 * Each entry names the value it came from. Empty means none was found, not that the device is real.
 */
fun emulatorSignals(build: Map<String, String>, props: Map<String, String>): List<String> {
    val signals = ArrayList<String>()
    fun check(name: String, hit: (String) -> Boolean) {
        val v = build[name] ?: return
        if (hit(v)) signals += "Build.$name=$v"
    }
    check("HARDWARE") { it in emulatorHardware }
    check("BOARD") { it.startsWith("goldfish") }
    check("FINGERPRINT") {
        it.startsWith("generic") || it.startsWith("unknown") || "/sdk_g" in it || "/emu" in it || "vbox" in it
    }
    check("MODEL") { "Emulator" in it || "Android SDK built for" in it || it.startsWith("sdk_g") }
    check("PRODUCT") { it == "sdk" || it == "google_sdk" || it.startsWith("sdk_") || it.startsWith("emu") || it.startsWith("vbox") }
    check("MANUFACTURER") { it == "Genymotion" }
    check("DEVICE") { it.startsWith("generic") || it.startsWith("emu") || it.startsWith("vsoc") }
    for (name in listOf("ro.kernel.qemu", "ro.boot.qemu")) if (props[name] == "1") signals += "$name=1"
    props["ro.hardware"]?.let { if (it in emulatorHardware) signals += "ro.hardware=$it" }
    props.keys.filter { it.startsWith("qemu.") || it.startsWith("ro.boot.qemu.") || it.startsWith("ro.kernel.qemu.") }
        .forEach { signals += "$it is set" }
    return signals
}
