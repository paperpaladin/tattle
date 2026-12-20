// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.content.Context
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue

/**
 * Bluetooth, NFC, GNSS and USB (inventory tab 12, the radio half; networks, Wi-Fi and cellular are other
 * providers). Reads state only: nothing here starts a Bluetooth or Wi-Fi scan, switches a radio on, transmits
 * infrared, asks for a USB permission or shows a coordinate. The few callbacks share one 400 ms window (RadioLive.kt).
 *
 * Rows that other providers already own are not repeated: the Bluetooth adapter name is device.bluetooth_name.*
 * (DeviceProvider), the Bluetooth MAC is id.mac.bluetooth (IdentifiersProvider), and the headset plug and MIDI rows
 * are in AudioMidi.kt. Battery state belongs to the battery tab and the NetworkCapabilities transports
 * (Ethernet, Thread, USB) to the networks provider.
 *
 * Where the documentation and the specification disagree, the documentation is followed:
 * - BluetoothAdapter.getScanMode(), isDiscovering() and getDiscoverableTimeout() need BLUETOOTH_SCAN, not
 *   BLUETOOTH_CONNECT (annotations.zip for platform 37.2). isEnabled() and getState() need no permission.
 * - BluetoothA2dp.getSupportedCodecTypes() (API 35) is annotated BLUETOOTH_PRIVILEGED, so it is not a public route to the
 *   codec list for an ordinary app, which docs/android-docs-audit.md row 24 and 63 say it is. It is attempted and the
 *   result is shown. No public getter for the active codec exists.
 * - There is no public "channel sounding supported" or "distance measurement supported" query on BluetoothAdapter in
 *   platform 37.2. The only public signals are the feature flag android.hardware.bluetooth_le.channel_sounding (36) and
 *   the Bluetooth part of android.ranging.RangingCapabilities (36).
 * - PackageManager.FEATURE_UWB is API 34 (the specification says 31, which is the UWB_RANGING permission).
 * - android.uwb and android.net.thread are system APIs, so an ordinary app reads the feature flag only.
 * - NfcAdapter.isEnabled() and the CardEmulation selection queries need no permission, but the preferred payment
 *   service queries need NFC_PREFERRED_PAYMENT_INFO (a normal permission, API 30).
 *
 * Which restriction depends on targetSdk and which on the Android release:
 * - targetSdk 31 and later: Bluetooth calls need BLUETOOTH_CONNECT or BLUETOOTH_SCAN at runtime; below that
 *   they need the install-time BLUETOOTH (declared up to API 30 only). The app targets 37, so on Android 12 and
 *   later the runtime permission applies. On Android 11 and earlier the same calls need only BLUETOOTH, which is
 *   what btConnectName() answers.
 * - targetSdk 29 and later: the serial number of a USB device or accessory throws SecurityException until the user
 *   grants that device. This is checked against the app's target, not the Android release.
 * - targetSdk 29 and later: getLastKnownLocation and the GNSS callbacks need ACCESS_FINE_LOCATION for the gps
 *   provider (coarse alone is enough only for the network provider), and ACCESS_BACKGROUND_LOCATION is a separate
 *   runtime grant. On Android 12 and later the user may grant approximate location only.
 * - Android release only: getGnssCapabilities (30), antenna infos and provider properties (31), the 34 capability
 *   flags, observe mode and reader option (35).
 */
fun radioFields(context: Context): List<Field> {
    val live = try {
        radioCollectLive(context)
    } catch (t: Throwable) {
        RadioLive()
    }
    return radioGroup(context, "bt.features") { btFeatureFields(context) } +
        radioGroup(context, "bt.connect") { btConnectFields(context, live) } +
        radioGroup(context, "nfc") { nfcFields(context, live) } +
        radioGroup(context, "gnss") { gnssFields(context, live) } +
        radioGroup(context, "usb") { usbFields(context) } +
        radioGroup(context, "short_range") { radioShortRangeFields(context, live) } +
        radioGroup(context, "sticky") { radioStickyFields(context) }
}

/** A group that throws while its rows are built becomes one Blocked row instead of losing the whole section. */
internal fun radioGroup(context: Context, id: String, build: () -> List<Field>): List<Field> = try {
    build()
} catch (t: Throwable) {
    listOf(Field("$id.group", context.getString(R.string.radio_group_failed, id), FieldValue.Blocked(t.toString()), "radio group $id"))
}

/**
 * The permission that unlocks the Bluetooth calls annotated BLUETOOTH_CONNECT. Before Android 12 that permission does
 * not exist, and the same calls need the install-time BLUETOOTH, which the manifest declares up to API 30.
 */
internal fun btConnectName(): String =
    if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_CONNECT else Manifest.permission.BLUETOOTH

/** The same for BLUETOOTH_SCAN: the scan mode, discovery state and discoverable timeout. */
internal fun btScanName(): String =
    if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_SCAN else Manifest.permission.BLUETOOTH

internal fun btConnectGranted(context: Context): Boolean = radioGranted(context, btConnectName())

internal fun btScanGranted(context: Context): Boolean = radioGranted(context, btScanName())

internal fun btConnectAccess(): Access =
    if (Build.VERSION.SDK_INT >= 31) Access.RuntimePermission(Manifest.permission.BLUETOOTH_CONNECT)
    else Access.NormalPermission(Manifest.permission.BLUETOOTH)

internal fun btScanAccess(): Access =
    if (Build.VERSION.SDK_INT >= 31) Access.RuntimePermission(Manifest.permission.BLUETOOTH_SCAN)
    else Access.NormalPermission(Manifest.permission.BLUETOOTH)
