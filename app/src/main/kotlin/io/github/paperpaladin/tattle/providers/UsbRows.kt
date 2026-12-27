// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// The broadcast has a public constant in some releases only, so the string is used.
private const val USB_STATE_ACTION = "android.hardware.usb.action.USB_STATE"

// Strings of an attached device are readable only after the user grants that device. This app never asks.
private val USB_GRANT = Access.SpecialAccess("per-device USB permission, granted from a system dialog. This app never requests it")

/**
 * USB. Nothing here opens a device or shows a permission dialog: UsbManager.requestPermission() is never called.
 *
 * - Targeting 29 or later, UsbDevice.getSerialNumber() and UsbAccessory.getSerial() throw SecurityException until the user
 *   has granted that device; this is a targetSdk rule and not a release rule. The manufacturer and product strings are
 *   attempted too, and whatever each returns or throws is shown.
 * - The sticky USB_STATE broadcast needs no permission. Its function flags show whether the phone is in file transfer,
 *   charging only, tethering or MIDI mode, and whether ADB over USB is active, which is a developer setting.
 * - MIDI over USB is in AudioMidi.kt and the USB audio devices are in the audio rows: not repeated here.
 */
internal fun usbFields(context: Context): List<Field> =
    radioGroup(context, "usb.devices") { usbDeviceFields(context) } +
        radioGroup(context, "usb.accessories") { usbAccessoryFields(context) } +
        radioGroup(context, "usb.state") { usbStateFields(context) }

private fun usbDeviceFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val pm = context.packageManager
    val rows = mutableListOf<Field>()
    rows += field("usb.feature.host", s(R.string.usb_feature_host), "PackageManager.hasSystemFeature(FEATURE_USB_HOST)") {
        pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
    }
    rows += field("usb.feature.accessory", s(R.string.usb_feature_accessory), "PackageManager.hasSystemFeature(FEATURE_USB_ACCESSORY)") {
        pm.hasSystemFeature(PackageManager.FEATURE_USB_ACCESSORY)
    }
    rows += field("usb.devices.explanation", s(R.string.usb_devices_explanation_label), "UsbManager.getDeviceList()") { s(R.string.explain_usb_devices) }

    val manager = context.getSystemService(UsbManager::class.java)
    if (manager == null) {
        rows += field("usb.devices.count", s(R.string.usb_devices_count), "UsbManager.getDeviceList()") { FieldValue.Unavailable(s(R.string.radio_no_service)) }
        return rows
    }
    val devices = try {
        manager.deviceList.entries.sortedBy { it.key }.map { it.value }
    } catch (t: Throwable) {
        rows += field("usb.devices.count", s(R.string.usb_devices_count), "UsbManager.getDeviceList()") { throw t }
        return rows
    }
    rows += field("usb.devices.count", s(R.string.usb_devices_count), "UsbManager.getDeviceList()", stability = Stability.USER_CHANGEABLE) {
        FieldValue.Ok(devices.size.toString(), "devices")
    }
    devices.forEachIndexed { i, d ->
        val prefix = "usb.device.$i"
        fun lab(what: Int) = s(R.string.usb_device_row, s(what), i + 1)
        // Fixed for the attached device, but the device comes and goes: plugging one in must not change the phone's hardware fingerprint.
        val hw = Stability.USER_CHANGEABLE
        rows += field("$prefix.name", lab(R.string.usb_dev_name), "UsbDevice.getDeviceName()", stability = Stability.USER_CHANGEABLE) { d.deviceName }
        rows += field("$prefix.ids", lab(R.string.usb_dev_ids), "UsbDevice.getVendorId(), getProductId()", stability = hw) { usbIdPair(d.vendorId, d.productId) }
        rows += field("$prefix.class", lab(R.string.usb_dev_class), "UsbDevice.getDeviceClass()", stability = hw) { "${usbClassName(d.deviceClass)} (${d.deviceClass})" }
        rows += field("$prefix.subclass", lab(R.string.usb_dev_subclass), "UsbDevice.getDeviceSubclass()", stability = hw) { d.deviceSubclass }
        rows += field("$prefix.protocol", lab(R.string.usb_dev_protocol), "UsbDevice.getDeviceProtocol()", stability = hw) { d.deviceProtocol }
        rows += field("$prefix.interface_count", lab(R.string.usb_dev_interfaces), "UsbDevice.getInterfaceCount()", stability = hw) { d.interfaceCount }
        rows += field("$prefix.interface_classes", lab(R.string.usb_dev_interface_classes), "UsbDevice.getInterface(int).getInterfaceClass()", stability = hw) {
            (0 until d.interfaceCount).map { usbClassName(d.getInterface(it).interfaceClass) }.distinct()
        }
        rows += field("$prefix.has_permission", lab(R.string.usb_dev_has_permission), "UsbManager.hasPermission(UsbDevice)") { manager.hasPermission(d) }
        rows += field("$prefix.manufacturer", lab(R.string.usb_dev_manufacturer), "UsbDevice.getManufacturerName(), API 21", access = USB_GRANT, stability = hw, sensitive = true) { d.manufacturerName }
        rows += field("$prefix.product", lab(R.string.usb_dev_product), "UsbDevice.getProductName(), API 21", access = USB_GRANT, stability = hw, sensitive = true) { d.productName }
        rows += field("$prefix.serial", lab(R.string.usb_dev_serial), "UsbDevice.getSerialNumber(), API 21, needs a grant when targeting 29 or later", access = USB_GRANT, stability = hw, sensitive = true) { d.serialNumber }
        rows += field("$prefix.version", lab(R.string.usb_dev_version), "UsbDevice.getVersion(), API 23", stability = hw, minSdk = 23) { d.version }
    }
    return rows
}

private fun usbAccessoryFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val manager = context.getSystemService(UsbManager::class.java)
        ?: return listOf(field("usb.accessories.count", s(R.string.usb_accessories_count), "UsbManager.getAccessoryList()") { FieldValue.Unavailable(s(R.string.radio_no_service)) })
    val rows = mutableListOf<Field>()
    // The list is null, not empty, when no accessory is attached.
    val list = try {
        manager.accessoryList.orEmpty().toList()
    } catch (t: Throwable) {
        return listOf(field("usb.accessories.count", s(R.string.usb_accessories_count), "UsbManager.getAccessoryList()") { throw t })
    }
    rows += field("usb.accessories.count", s(R.string.usb_accessories_count), "UsbManager.getAccessoryList()", stability = Stability.USER_CHANGEABLE) {
        FieldValue.Ok(list.size.toString(), "accessories")
    }
    list.forEachIndexed { i, a ->
        val prefix = "usb.accessory.$i"
        fun lab(what: Int) = s(R.string.usb_accessory_row, s(what), i + 1)
        rows += field("$prefix.manufacturer", lab(R.string.usb_dev_manufacturer), "UsbAccessory.getManufacturer()", sensitive = true) { a.manufacturer }
        rows += field("$prefix.model", lab(R.string.usb_acc_model), "UsbAccessory.getModel()", sensitive = true) { a.model }
        rows += field("$prefix.description", lab(R.string.usb_acc_description), "UsbAccessory.getDescription()") { a.description }
        rows += field("$prefix.version", lab(R.string.usb_dev_version), "UsbAccessory.getVersion()") { a.version }
        rows += field("$prefix.uri", lab(R.string.usb_acc_uri), "UsbAccessory.getUri()") { a.uri }
        rows += field("$prefix.serial", lab(R.string.usb_dev_serial), "UsbAccessory.getSerial(), needs a grant when targeting 29 or later", access = USB_GRANT, stability = Stability.USER_CHANGEABLE, sensitive = true) { a.serial }
        rows += field("$prefix.has_permission", lab(R.string.usb_dev_has_permission), "UsbManager.hasPermission(UsbAccessory)") { manager.hasPermission(a) }
    }
    return rows
}

private fun usbStateFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val sticky = radioSticky(context, USB_STATE_ACTION)
    val source = "registerReceiver(null, $USB_STATE_ACTION)"
    fun stateRow(key: String, label: String, src: String = source, read: (Map<String, Any?>) -> Any?) =
        field("usb.state.$key", label, src, stability = Stability.USER_CHANGEABLE) {
            val intent = sticky.getOrThrow() ?: return@field FieldValue.Unavailable(s(R.string.usb_state_none))
            read(radioExtrasOf(intent))
        }
    fun flag(e: Map<String, Any?>, key: String): Any = e[key] ?: FieldValue.Unavailable(s(R.string.usb_state_no_extra, key))

    val rows = mutableListOf<Field>()
    rows += field("usb.state.explanation", s(R.string.usb_state_explanation_label), source) { s(R.string.explain_usb_state) }
    rows += stateRow("connected", s(R.string.usb_state_connected)) { flag(it, "connected") }
    rows += stateRow("configured", s(R.string.usb_state_configured)) { flag(it, "configured") }
    rows += stateRow("host_connected", s(R.string.usb_state_host_connected)) { flag(it, "host_connected") }
    rows += stateRow("unlocked", s(R.string.usb_state_unlocked)) { flag(it, "unlocked") }
    for (name in usbKnownFunctions) {
        rows += stateRow("function.$name", s(R.string.usb_state_function, name)) { flag(it, name) }
    }
    rows += stateRow("functions_on", s(R.string.usb_state_functions_on), "usbFunctionsOn(extras of $USB_STATE_ACTION)") {
        usbFunctionsOn(it).ifEmpty { FieldValue.Unavailable(s(R.string.usb_state_no_functions)) }
    }
    rows += stateRow("adb_active", s(R.string.usb_state_adb), "the adb extra of $USB_STATE_ACTION") { it["adb"] == true }
    rows += stateRow("extras", s(R.string.usb_state_extras), "Intent.getExtras() of $USB_STATE_ACTION") {
        radioDumpExtras(it).ifEmpty { FieldValue.Unavailable(s(R.string.usb_state_no_extras)) }
    }
    return rows
}
