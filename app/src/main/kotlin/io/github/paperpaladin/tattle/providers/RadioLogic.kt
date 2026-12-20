// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.location.GnssCapabilities
import android.location.GnssStatus
import android.nfc.cardemulation.CardEmulation
import android.ranging.RangingCapabilities
import android.ranging.RangingManager
import java.util.Locale

// Pure decoding for the radio tab (Bluetooth, NFC, GNSS, USB, dock). No Context and no system call: only number to
// name tables, the inferred Bluetooth version rule and small formatters. Constants are inlined by the compiler, so
// they work for values an older Android would not know. An unknown number is shown with its raw value.

private fun radioUnknown(n: Int) = "unknown ($n)"

fun radioHex4(n: Int): String = String.format(Locale.ROOT, "0x%04x", n)

// ---- Bluetooth ----

fun btStateName(state: Int): String = when (state) {
    BluetoothAdapter.STATE_OFF -> "off"
    BluetoothAdapter.STATE_TURNING_ON -> "turning on"
    BluetoothAdapter.STATE_ON -> "on"
    BluetoothAdapter.STATE_TURNING_OFF -> "turning off"
    else -> radioUnknown(state)
}

fun btScanModeName(mode: Int): String = when (mode) {
    BluetoothAdapter.SCAN_MODE_NONE -> "not connectable, not discoverable"
    BluetoothAdapter.SCAN_MODE_CONNECTABLE -> "connectable"
    BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE -> "connectable and discoverable"
    else -> radioUnknown(mode)
}

fun btBondStateName(state: Int): String = when (state) {
    BluetoothDevice.BOND_NONE -> "not bonded"
    BluetoothDevice.BOND_BONDING -> "bonding"
    BluetoothDevice.BOND_BONDED -> "bonded"
    else -> radioUnknown(state)
}

fun btDeviceTypeName(type: Int): String = when (type) {
    BluetoothDevice.DEVICE_TYPE_UNKNOWN -> "unknown"
    BluetoothDevice.DEVICE_TYPE_CLASSIC -> "classic (BR/EDR)"
    BluetoothDevice.DEVICE_TYPE_LE -> "low energy"
    BluetoothDevice.DEVICE_TYPE_DUAL -> "dual mode"
    else -> radioUnknown(type)
}

fun btProfileStateName(state: Int): String = when (state) {
    BluetoothProfile.STATE_DISCONNECTED -> "disconnected"
    BluetoothProfile.STATE_CONNECTING -> "connecting"
    BluetoothProfile.STATE_CONNECTED -> "connected"
    BluetoothProfile.STATE_DISCONNECTING -> "disconnecting"
    else -> radioUnknown(state)
}

/** The answer of the API 33 isLe...Supported() queries, which return a status code instead of a boolean. */
fun btStatusCodeName(code: Int): String = when (code) {
    BluetoothStatusCodes.FEATURE_SUPPORTED -> "supported"
    BluetoothStatusCodes.FEATURE_NOT_SUPPORTED -> "not supported"
    BluetoothStatusCodes.ERROR_BLUETOOTH_NOT_ENABLED -> "unknown, Bluetooth is off"
    BluetoothStatusCodes.ERROR_MISSING_BLUETOOTH_CONNECT_PERMISSION -> "unknown, BLUETOOTH_CONNECT missing"
    BluetoothStatusCodes.ERROR_UNKNOWN -> "unknown, the stack reported an error"
    else -> radioUnknown(code)
}

fun btAddressTypeName(type: Int): String = when (type) {
    BluetoothDevice.ADDRESS_TYPE_PUBLIC -> "public"
    BluetoothDevice.ADDRESS_TYPE_RANDOM -> "random"
    BluetoothDevice.ADDRESS_TYPE_ANONYMOUS -> "anonymous"
    BluetoothDevice.ADDRESS_TYPE_UNKNOWN -> "unknown"
    else -> radioUnknown(type)
}

/** A public profile constant, a short key for row ids, its name, and the Android release that added it. */
class BtProfile(val id: Int, val key: String, val name: String, val minSdk: Int)

val btProfiles: List<BtProfile> = listOf(
    BtProfile(BluetoothProfile.HEADSET, "headset", "headset (HFP)", 11),
    BtProfile(BluetoothProfile.A2DP, "a2dp", "A2DP (media audio)", 11),
    BtProfile(BluetoothProfile.GATT, "gatt", "GATT client", 18),
    BtProfile(BluetoothProfile.GATT_SERVER, "gatt_server", "GATT server", 18),
    BtProfile(BluetoothProfile.SAP, "sap", "SIM access (SAP)", 23),
    BtProfile(BluetoothProfile.HID_DEVICE, "hid_device", "HID device", 28),
    BtProfile(BluetoothProfile.HEARING_AID, "hearing_aid", "hearing aid", 29),
    BtProfile(BluetoothProfile.LE_AUDIO, "le_audio", "LE Audio", 33),
    BtProfile(BluetoothProfile.HAP_CLIENT, "hap_client", "hearing access (HAP client)", 33),
    BtProfile(BluetoothProfile.CSIP_SET_COORDINATOR, "csip", "coordinated set (CSIP)", 33),
)

fun btMajorClassName(major: Int): String = when (major) {
    BluetoothClass.Device.Major.MISC -> "miscellaneous"
    BluetoothClass.Device.Major.COMPUTER -> "computer"
    BluetoothClass.Device.Major.PHONE -> "phone"
    BluetoothClass.Device.Major.NETWORKING -> "networking"
    BluetoothClass.Device.Major.AUDIO_VIDEO -> "audio and video"
    BluetoothClass.Device.Major.PERIPHERAL -> "peripheral"
    BluetoothClass.Device.Major.IMAGING -> "imaging"
    BluetoothClass.Device.Major.WEARABLE -> "wearable"
    BluetoothClass.Device.Major.TOY -> "toy"
    BluetoothClass.Device.Major.HEALTH -> "health"
    BluetoothClass.Device.Major.UNCATEGORIZED -> "uncategorised"
    else -> radioUnknown(major)
}

/** The full device class (major and minor bits, 0x1FFC) as a minor class name. A minor class not in the table shows its hex. */
fun btMinorClassName(deviceClass: Int): String = when (deviceClass) {
    BluetoothClass.Device.COMPUTER_UNCATEGORIZED -> "uncategorised computer"
    BluetoothClass.Device.COMPUTER_DESKTOP -> "desktop computer"
    BluetoothClass.Device.COMPUTER_SERVER -> "server"
    BluetoothClass.Device.COMPUTER_LAPTOP -> "laptop"
    BluetoothClass.Device.COMPUTER_HANDHELD_PC_PDA -> "handheld PC or PDA"
    BluetoothClass.Device.COMPUTER_PALM_SIZE_PC_PDA -> "palm-size PC or PDA"
    BluetoothClass.Device.COMPUTER_WEARABLE -> "wearable computer"
    BluetoothClass.Device.PHONE_UNCATEGORIZED -> "uncategorised phone"
    BluetoothClass.Device.PHONE_CELLULAR -> "cellular phone"
    BluetoothClass.Device.PHONE_CORDLESS -> "cordless phone"
    BluetoothClass.Device.PHONE_SMART -> "smartphone"
    BluetoothClass.Device.PHONE_MODEM_OR_GATEWAY -> "modem or gateway"
    BluetoothClass.Device.PHONE_ISDN -> "ISDN"
    BluetoothClass.Device.AUDIO_VIDEO_UNCATEGORIZED -> "uncategorised audio or video"
    BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET -> "wearable headset"
    BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> "hands-free"
    BluetoothClass.Device.AUDIO_VIDEO_MICROPHONE -> "microphone"
    BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> "loudspeaker"
    BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES -> "headphones"
    BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO -> "portable audio"
    BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> "car audio"
    BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX -> "set-top box"
    BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO -> "hi-fi audio"
    BluetoothClass.Device.AUDIO_VIDEO_VCR -> "VCR"
    BluetoothClass.Device.AUDIO_VIDEO_VIDEO_CAMERA -> "video camera"
    BluetoothClass.Device.AUDIO_VIDEO_CAMCORDER -> "camcorder"
    BluetoothClass.Device.AUDIO_VIDEO_VIDEO_MONITOR -> "video monitor"
    BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER -> "display and loudspeaker"
    BluetoothClass.Device.AUDIO_VIDEO_VIDEO_CONFERENCING -> "video conferencing"
    BluetoothClass.Device.AUDIO_VIDEO_VIDEO_GAMING_TOY -> "gaming toy"
    BluetoothClass.Device.WEARABLE_UNCATEGORIZED -> "uncategorised wearable"
    BluetoothClass.Device.WEARABLE_WRIST_WATCH -> "wrist watch"
    BluetoothClass.Device.WEARABLE_PAGER -> "pager"
    BluetoothClass.Device.WEARABLE_JACKET -> "jacket"
    BluetoothClass.Device.WEARABLE_HELMET -> "helmet"
    BluetoothClass.Device.WEARABLE_GLASSES -> "glasses"
    BluetoothClass.Device.TOY_UNCATEGORIZED -> "uncategorised toy"
    BluetoothClass.Device.TOY_ROBOT -> "robot"
    BluetoothClass.Device.TOY_VEHICLE -> "vehicle"
    BluetoothClass.Device.TOY_DOLL_ACTION_FIGURE -> "doll or action figure"
    BluetoothClass.Device.TOY_CONTROLLER -> "controller"
    BluetoothClass.Device.TOY_GAME -> "game"
    BluetoothClass.Device.HEALTH_UNCATEGORIZED -> "uncategorised health device"
    BluetoothClass.Device.HEALTH_BLOOD_PRESSURE -> "blood pressure monitor"
    BluetoothClass.Device.HEALTH_THERMOMETER -> "thermometer"
    BluetoothClass.Device.HEALTH_WEIGHING -> "weighing scale"
    BluetoothClass.Device.HEALTH_GLUCOSE -> "glucose meter"
    BluetoothClass.Device.HEALTH_PULSE_OXIMETER -> "pulse oximeter"
    BluetoothClass.Device.HEALTH_PULSE_RATE -> "pulse rate monitor"
    BluetoothClass.Device.HEALTH_DATA_DISPLAY -> "data display"
    else -> "unnamed minor class (${radioHex4(deviceClass)})"
}

/** Service class bits of a device class, as names. Empty for none. */
fun btServiceNames(hasService: (Int) -> Boolean): List<String> = listOf(
    BluetoothClass.Service.LIMITED_DISCOVERABILITY to "limited discoverability",
    BluetoothClass.Service.POSITIONING to "positioning",
    BluetoothClass.Service.NETWORKING to "networking",
    BluetoothClass.Service.RENDER to "rendering",
    BluetoothClass.Service.CAPTURE to "capturing",
    BluetoothClass.Service.OBJECT_TRANSFER to "object transfer",
    BluetoothClass.Service.AUDIO to "audio",
    BluetoothClass.Service.TELEPHONY to "telephony",
    BluetoothClass.Service.INFORMATION to "information",
).filter { hasService(it.first) }.map { it.second }

/** What the feature queries say about the controller. Each flag is true only when the query said "supported". */
data class BtFeatures(
    val le: Boolean,
    val phy2m: Boolean,
    val phyCoded: Boolean,
    val extendedAdvertising: Boolean,
    val periodicAdvertising: Boolean,
    val leAudio: Boolean,
    val channelSounding: Boolean,
)

/**
 * The inferred Bluetooth version, as the lowest version consistent with the features. The rule, highest match wins:
 *  - no low energy: classic only, and the version cannot be told from these queries;
 *  - low energy: at least 4.0;
 *  - LE 2M PHY, LE coded PHY, LE extended advertising or LE periodic advertising: at least 5.0, because the
 *    Bluetooth Core Specification introduced all four in 5.0;
 *  - LE Audio (isochronous channels): at least 5.2;
 *  - channel sounding: at least 6.0.
 * A phone may be newer than this says (an unused feature is not reported) and the stack can hide features, so this is an
 * inference and never a read of the controller's version.
 */
fun btInferredVersion(f: BtFeatures): String = when {
    f.channelSounding -> "at least 6.0"
    f.leAudio -> "at least 5.2"
    f.phy2m || f.phyCoded || f.extendedAdvertising || f.periodicAdvertising -> "at least 5.0"
    f.le -> "at least 4.0"
    else -> "classic only, the version cannot be told"
}

// ---- Ranging (API 36) ----

fun radioRangingTechName(tech: Int): String = when (tech) {
    RangingManager.BLE_CS -> "Bluetooth channel sounding"
    RangingManager.BLE_RSSI -> "Bluetooth signal strength"
    RangingManager.UWB -> "ultra-wideband"
    RangingManager.WIFI_NAN_RTT -> "Wi-Fi Aware round trip time"
    RangingManager.WIFI_PD -> "Wi-Fi proximity detection"
    RangingManager.WIFI_STA_RTT -> "Wi-Fi station round trip time"
    else -> radioUnknown(tech)
}

fun radioRangingAvailabilityName(state: Int): String = when (state) {
    RangingCapabilities.NOT_SUPPORTED -> "not supported"
    RangingCapabilities.DISABLED_USER -> "switched off by the user"
    RangingCapabilities.DISABLED_REGULATORY -> "disabled by regulation"
    RangingCapabilities.DISABLED_USER_RESTRICTIONS -> "disabled by a user restriction"
    RangingCapabilities.ENABLED -> "enabled"
    else -> radioUnknown(state)
}

// ---- NFC ----

fun nfcSelectionModeName(mode: Int): String = when (mode) {
    CardEmulation.SELECTION_MODE_PREFER_DEFAULT -> "prefer the default service"
    CardEmulation.SELECTION_MODE_ALWAYS_ASK -> "always ask"
    CardEmulation.SELECTION_MODE_ASK_IF_CONFLICT -> "ask if there is a conflict"
    else -> radioUnknown(mode)
}

// ---- GNSS ----

fun gnssConstellationName(type: Int): String = when (type) {
    GnssStatus.CONSTELLATION_GPS -> "GPS"
    GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
    GnssStatus.CONSTELLATION_GALILEO -> "Galileo"
    GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou"
    GnssStatus.CONSTELLATION_QZSS -> "QZSS"
    GnssStatus.CONSTELLATION_IRNSS -> "NavIC"
    GnssStatus.CONSTELLATION_SBAS -> "SBAS"
    GnssStatus.CONSTELLATION_UNKNOWN -> "unknown"
    else -> radioUnknown(type)
}

/** The constellations in display order. */
val gnssConstellations: List<Int> = listOf(
    GnssStatus.CONSTELLATION_GPS, GnssStatus.CONSTELLATION_GLONASS, GnssStatus.CONSTELLATION_GALILEO,
    GnssStatus.CONSTELLATION_BEIDOU, GnssStatus.CONSTELLATION_QZSS, GnssStatus.CONSTELLATION_IRNSS,
    GnssStatus.CONSTELLATION_SBAS,
)

private const val MHZ = 1_000_000.0

/**
 * The band a carrier frequency belongs to, from the published centre frequencies (a tolerance of a few MHz covers the
 * GLONASS channels around their centre, which are 0.5625 MHz apart). Null for a frequency outside the table.
 */
fun gnssBandName(hz: Float): String? {
    val mhz = hz / MHZ
    return when {
        mhz in 1573.0..1577.0 -> "L1, E1, B1C"
        mhz in 1559.0..1563.5 -> "B1I"
        mhz in 1597.0..1607.0 -> "G1"
        mhz in 1226.0..1229.0 -> "L2"
        mhz in 1241.0..1250.0 -> "G2"
        mhz in 1267.0..1270.0 -> "B3I"
        mhz in 1175.0..1178.0 -> "L5, E5a, B2a"
        mhz in 1190.0..1193.0 -> "E5 (AltBOC)"
        mhz in 1206.0..1209.0 -> "E5b, B2b"
        mhz in 2490.0..2494.0 -> "S (NavIC)"
        else -> null
    }
}

/** True when a frequency is in the L5 and E5 group (1164 to 1214 MHz), the lower band a dual-frequency receiver tracks. */
fun gnssIsL5E5(hz: Float): Boolean = hz / MHZ in 1164.0..1214.0

/** Whether any carrier frequency is in the L5 or E5 group. */
fun gnssSeesL5E5(frequenciesHz: Collection<Float>): Boolean = frequenciesHz.any(::gnssIsL5E5)

/** Dual-frequency: a signal in the L1 group (1559 to 1610 MHz) and a signal in the L5 or E5 group at the same time. */
fun gnssIsDualFrequency(frequenciesHz: Collection<Float>): Boolean =
    frequenciesHz.any { it / MHZ in 1559.0..1610.0 } && gnssSeesL5E5(frequenciesHz)

/** "12.0 to 41.5", or null for an empty list. */
fun gnssCn0Range(values: List<Float>): String? {
    if (values.isEmpty()) return null
    return String.format(Locale.ROOT, "%.1f to %.1f", values.min(), values.max())
}

fun gnssLocationModeName(mode: Int): String = when (mode) {
    0 -> "off"
    1 -> "device only (sensors)"
    2 -> "battery saving"
    3 -> "high accuracy"
    else -> radioUnknown(mode)
}

/** The three-state answer of GnssCapabilities.hasAccumulatedDeltaRange() and similar. */
fun gnssCapabilityName(state: Int): String = when (state) {
    GnssCapabilities.CAPABILITY_SUPPORTED -> "supported"
    GnssCapabilities.CAPABILITY_UNSUPPORTED -> "not supported"
    GnssCapabilities.CAPABILITY_UNKNOWN -> "unknown, the chip did not say"
    else -> radioUnknown(state)
}

fun gnssProviderAccuracyName(accuracy: Int): String = when (accuracy) {
    1 -> "fine"
    2 -> "coarse"
    else -> radioUnknown(accuracy)
}

fun gnssPowerUsageName(power: Int): String = when (power) {
    1 -> "low"
    2 -> "medium"
    3 -> "high"
    else -> radioUnknown(power)
}

/** Age of a fix as "5 s", "3 min 20 s", "2 h 5 min", "1 d 3 h". Negative becomes zero. */
fun radioAgeText(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    return when {
        s < 60 -> "$s s"
        s < 3600 -> "${s / 60} min ${s % 60} s"
        s < 86400 -> "${s / 3600} h ${s % 3600 / 60} min"
        else -> "${s / 86400} d ${s % 86400 / 3600} h"
    }
}

// ---- USB ----

fun usbClassName(c: Int): String = when (c) {
    0x00 -> "per interface"
    0x01 -> "audio"
    0x02 -> "communications"
    0x03 -> "human interface (HID)"
    0x05 -> "physical"
    0x06 -> "still image"
    0x07 -> "printer"
    0x08 -> "mass storage"
    0x09 -> "hub"
    0x0A -> "CDC data"
    0x0B -> "smart card"
    0x0D -> "content security"
    0x0E -> "video"
    0x0F -> "personal healthcare"
    0x10 -> "audio and video"
    0xDC -> "diagnostic"
    0xE0 -> "wireless controller"
    0xEF -> "miscellaneous"
    0xFE -> "application specific"
    0xFF -> "vendor specific"
    else -> radioUnknown(c)
}

/** "05ac:12a8" from a vendor and a product ID. */
fun usbIdPair(vendor: Int, product: Int): String = String.format(Locale.ROOT, "%04x:%04x", vendor, product)

/** The keys of the USB_STATE broadcast that are not functions. Every other true boolean extra is a function. */
val usbStateConnectionKeys: List<String> = listOf("connected", "configured", "host_connected", "unlocked", "none")

/** The functions the USB_STATE extras say are on: every boolean extra that is true and is not a connection key. Sorted. */
fun usbFunctionsOn(extras: Map<String, Any?>): List<String> =
    extras.filter { (k, v) -> v == true && k !in usbStateConnectionKeys }.keys.sorted()

/** The function names listed as their own rows. Others still show in the dump of all extras. */
val usbKnownFunctions: List<String> = listOf("mtp", "ptp", "adb", "rndis", "midi", "accessory", "audio_source", "ncm", "uvc")

// ---- Dock ----

fun radioDockStateName(state: Int): String = when (state) {
    0 -> "not docked"
    1 -> "desk dock"
    2 -> "car dock"
    3 -> "low-end desk dock (analogue audio)"
    4 -> "high-end desk dock (digital audio)"
    else -> radioUnknown(state)
}

/** "key=value; key=value" for the extras of a broadcast, in key order. A null value shows as null. */
fun radioDumpExtras(extras: Map<String, Any?>): String =
    extras.entries.sortedBy { it.key }.joinToString("; ") { (k, v) -> "$k=${radioExtraText(v)}" }

private fun radioExtraText(v: Any?): String = when (v) {
    is IntArray -> v.joinToString(",", "[", "]")
    is LongArray -> v.joinToString(",", "[", "]")
    is BooleanArray -> v.joinToString(",", "[", "]")
    is Array<*> -> v.joinToString(",", "[", "]")
    else -> v.toString()
}
