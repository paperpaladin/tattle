// SPDX-License-Identifier: GPL-3.0-or-later
@file:Suppress("DEPRECATION") // The deprecated identifier getters are called on purpose, to show what they return.

package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.UserManager
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.euicc.EuiccManager
import android.view.InputDevice
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.io.File
import java.net.NetworkInterface
import java.security.MessageDigest
import java.time.Instant

// Tab 3: identifiers. Every id starts with "id." so that it cannot collide with another tab.
//
// Permission requirements and API levels were checked against developer.android.com on
// 2026-12-19. The restrictions below that depend on targetSdk (this app targets 37):
// - IMEI, MEID, IMSI, ICCID, Build.getSerial(): SecurityException for targetSdk 29+ without
//   READ_PRIVILEGED_PHONE_STATE. An app targeting 28 or lower with READ_PHONE_STATE gets
//   null (or "unknown" for the serial) instead.
// - getLine1Number(): READ_PHONE_STATE is only enough for targetSdk 29 and below. Later
//   targets need READ_PHONE_NUMBERS or READ_SMS.
// - NetworkInterface.getHardwareAddress(): null for targetSdk 30+, 02:00:00:00:00:00 below that.
// - BluetoothAdapter.getAddress(): BLUETOOTH for targetSdk 30 and below, the runtime
//   permission BLUETOOTH_CONNECT for 31+. Either way the real address also needs the
//   system-only LOCAL_MAC_ADDRESS.
// - WifiManager.getConfiguredNetworks(): always an empty list for targetSdk 29+.
// - Advertising ID: all zeros for targetSdk 33+ without the AD_ID permission.
// Not dependent on targetSdk: Build.SERIAL is always "unknown", WifiInfo.getMacAddress()
// is 02:00:00:00:00:00 without LOCAL_MAC_ADDRESS, ANDROID_ID is scoped to the signing key
// on every device at API 26+.
//
// Values that need a privileged permission are tagged Access.Shizuku, like build.serial in
// DeviceProvider. The Shizuku and root reads themselves belong to a later milestone.

internal fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

private fun granted(context: Context, permission: String) =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

private fun randomisationName(setting: Int): String = when (setting) {
    WifiConfiguration.RANDOMIZATION_NONE -> "RANDOMIZATION_NONE"
    WifiConfiguration.RANDOMIZATION_PERSISTENT -> "RANDOMIZATION_PERSISTENT"
    WifiConfiguration.RANDOMIZATION_NON_PERSISTENT -> "RANDOMIZATION_NON_PERSISTENT"
    WifiConfiguration.RANDOMIZATION_AUTO -> "RANDOMIZATION_AUTO"
    else -> "unknown"
} + " ($setting)"

@SuppressLint("HardwareIds", "PrivateApi", "QueryPermissionsNeeded")
fun identifierFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val telephony = context.getSystemService(TelephonyManager::class.java)
    val wifi = context.applicationContext.getSystemService(WifiManager::class.java)

    // A hardware identifier that only a privileged app can read. The call is made anyway.
    fun privileged(id: String, label: Int, source: String, stability: Stability, access: Access = Access.Shizuku, read: () -> Any?) =
        field(id, s(label), source, access, stability, sensitive = true, read = read)

    // Android 8 and 9 let an app with the runtime READ_PHONE_STATE read these. From Android 10 they need a privileged permission.
    val deviceIds: Access =
        if (Build.VERSION.SDK_INT >= 29) Access.Shizuku else Access.RuntimePermission(Manifest.permission.READ_PHONE_STATE)

    // Documented findings, not live reads: what the same code saw when installed under another
    // applicationId and under another signing key. See scripts and the README for how it was done.
    val findings = listOf(
        field("id.finding.scope", s(R.string.id_finding_scope), s(R.string.id_finding_source)) { s(R.string.id_finding_scope_text) },
        field("id.finding.android_id", s(R.string.id_finding_android_id), s(R.string.id_finding_source)) {
            s(R.string.id_finding_android_id_text)
        },
        field("id.finding.widevine", s(R.string.id_finding_widevine), s(R.string.id_finding_source)) {
            s(R.string.id_finding_widevine_text)
        },
        field("id.finding.shared", s(R.string.id_finding_shared), s(R.string.id_finding_source)) { s(R.string.id_finding_shared_text) },
        field("id.finding.profiles", s(R.string.id_finding_profiles), s(R.string.id_finding_profiles_source)) { s(R.string.id_finding_profiles_text) },
    )

    val scoped = listOf(
        // Scoped to signing key, user and device since API 26. The debug build has another
        // applicationId and key, so it shows a different value on the same device.
        field(
            "id.android_id", s(R.string.id_android_id), "Settings.Secure.ANDROID_ID",
            stability = Stability.PER_APP_SIGNING_KEY, sensitive = true,
        ) { Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) },
    )

    val blocked = listOf(
        privileged("id.telephony.imei", R.string.id_imei, "TelephonyManager.getImei()", Stability.PERMANENT_HARDWARE, deviceIds) { telephony.imei },
        // Deprecated in API 36. The reference says null is returned on "Android 25Q2 or later".
        privileged("id.telephony.meid", R.string.id_meid, "TelephonyManager.getMeid()", Stability.PERMANENT_HARDWARE, deviceIds) { telephony.meid },
        // IMSI and ICCID belong to the SIM, so they change when the SIM does.
        privileged("id.telephony.imsi", R.string.id_imsi, "TelephonyManager.getSubscriberId()", Stability.USER_CHANGEABLE, deviceIds) {
            telephony.subscriberId
        },
        privileged("id.telephony.iccid", R.string.id_iccid, "TelephonyManager.getSimSerialNumber()", Stability.USER_CHANGEABLE, deviceIds) {
            telephony.simSerialNumber
        },
        // The reference only lists carrier privileges for getEid().
        field(
            "id.telephony.eid", s(R.string.id_eid), "EuiccManager.getEid()",
            Access.Shizuku, Stability.PERMANENT_HARDWARE, sensitive = true, minSdk = 28,
        ) { context.getSystemService(EuiccManager::class.java)?.eid },
        privileged("id.build.serial_field", R.string.id_serial_field, "Build.SERIAL", Stability.PERMANENT_HARDWARE) { Build.SERIAL },
        privileged("id.build.serial", R.string.id_serial, "Build.getSerial()", Stability.PERMANENT_HARDWARE, deviceIds) { Build.getSerial() },
        // Attempts. The reference lists no permission for either. The TAC is the first eight
        // digits of the IMEI and identifies the model, not the single device.
        field(
            "id.telephony.tac", s(R.string.id_tac), "TelephonyManager.getTypeAllocationCode()",
            stability = Stability.PERMANENT_HARDWARE, sensitive = true, minSdk = 29,
        ) { telephony.typeAllocationCode },
        // Deprecated in API 36. Throws UnsupportedOperationException without FEATURE_TELEPHONY_CDMA.
        field(
            "id.telephony.manufacturer_code", s(R.string.id_manufacturer_code), "TelephonyManager.getManufacturerCode()",
            stability = Stability.PERMANENT_HARDWARE, sensitive = true, minSdk = 29,
        ) { telephony.manufacturerCode },
        // Called without the permission so that the refusal is visible. Deprecated in API 33.
        field(
            "id.telephony.line1_number", s(R.string.id_line1_number), "TelephonyManager.getLine1Number()",
            Access.RuntimePermission(Manifest.permission.READ_PHONE_NUMBERS), Stability.USER_CHANGEABLE, sensitive = true,
        ) { telephony.line1Number },
        // The replacement API. Read only once the user has granted the permission.
        field(
            "id.telephony.phone_number", s(R.string.id_phone_number), "SubscriptionManager.getPhoneNumber(DEFAULT_SUBSCRIPTION_ID)",
            Access.RuntimePermission(Manifest.permission.READ_PHONE_NUMBERS), Stability.USER_CHANGEABLE, sensitive = true, minSdk = 33,
        ) {
            if (!granted(context, Manifest.permission.READ_PHONE_NUMBERS)) {
                FieldValue.NeedsPermission(Manifest.permission.READ_PHONE_NUMBERS)
            } else {
                context.getSystemService(SubscriptionManager::class.java).getPhoneNumber(SubscriptionManager.DEFAULT_SUBSCRIPTION_ID)
            }
        },
    )

    val macs = listOf(
        // getConnectionInfo() needs the normal permission ACCESS_WIFI_STATE. The MAC inside it
        // is the placeholder 02:00:00:00:00:00 unless the caller holds LOCAL_MAC_ADDRESS.
        privileged("id.mac.wifi_info", R.string.id_mac_wifi, "WifiManager.getConnectionInfo().getMacAddress()", Stability.PERMANENT_HARDWARE) {
            macOrStandIn(context, wifi.connectionInfo.macAddress)
        },
        privileged(
            "id.mac.network_interfaces", R.string.id_mac_interfaces, "NetworkInterface.getHardwareAddress()", Stability.PERMANENT_HARDWARE,
        ) {
            // Null on every emulator from API 26 to 36: without INTERNET the platform cannot list interfaces.
            NetworkInterface.getNetworkInterfaces()?.toList()?.map { nic ->
                // Each interface is its own attempt, so one refusal does not hide the others.
                val mac = try {
                    nic.hardwareAddress?.joinToString(":") { "%02x".format(it) }
                } catch (t: Throwable) {
                    t.toString()
                }
                "${nic.name}=$mac"
            } ?: FieldValue.Unavailable(context.getString(R.string.no_interfaces_without_internet))
        },
        privileged("id.mac.bluetooth", R.string.id_mac_bluetooth, "BluetoothAdapter.getAddress()", Stability.PERMANENT_HARDWARE) {
            macOrStandIn(context, context.getSystemService(BluetoothManager::class.java)?.adapter?.address)
        },
        // The per-network setting is a getter on WifiConfiguration since API 33, but an app
        // targeting 29+ is given no saved networks to call it on.
        field(
            "id.mac.randomisation_setting", s(R.string.id_mac_randomisation),
            "WifiManager.getConfiguredNetworks() -> WifiConfiguration.getMacRandomizationSetting()",
            Access.Shizuku, minSdk = 33,
        ) {
            wifi.configuredNetworks.map { "${it.SSID}: ${randomisationName(it.macRandomizationSetting)}" }
                .ifEmpty { FieldValue.Unavailable(s(R.string.id_no_saved_networks)) }
        },
    )

    val other = listOf(
        // Close to the date the device was set up or last factory reset.
        field(
            "id.other.user_creation_time", s(R.string.id_user_creation_time), "UserManager.getUserCreationTime(Process.myUserHandle())",
            stability = Stability.UNTIL_FACTORY_RESET, sensitive = true,
        ) { Instant.ofEpochMilli(context.getSystemService(UserManager::class.java).getUserCreationTime(Process.myUserHandle())) },
        field(
            "id.other.system_first_install_time", s(R.string.id_system_first_install), "PackageManager.getPackageInfo(\"android\").firstInstallTime",
            stability = Stability.UNTIL_FACTORY_RESET, sensitive = true,
        ) { Instant.ofEpochMilli(context.packageManager.getPackageInfo("android", 0).firstInstallTime) },
        field(
            "id.other.boot_count", s(R.string.id_boot_count), "Settings.Global.BOOT_COUNT",
            stability = Stability.PER_BOOT, sensitive = true,
        ) { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) },
        field(
            // For targetSdk 36 and later the platform makes this unique to each app, to stop fingerprinting.
            "id.other.mediastore_version", s(R.string.id_mediastore_version), "MediaStore.getVersion(), per app for targetSdk 36+",
            stability = Stability.PER_INSTALL, sensitive = true,
        ) { MediaStore.getVersion(context) },
        field(
            // A counter that rises whenever a media file is added or changed, so it carries no stability.
            "id.other.mediastore_generation", s(R.string.id_mediastore_generation), "MediaStore.getGeneration(VOLUME_EXTERNAL)",
            sensitive = true, minSdk = 30,
        ) { MediaStore.getGeneration(context, MediaStore.VOLUME_EXTERNAL) },
        field(
            "id.other.input_device_descriptors", s(R.string.id_input_descriptors), "InputDevice.getDescriptor()",
            stability = Stability.PERMANENT_HARDWARE, sensitive = true,
        ) { InputDevice.getDeviceIds().toList().mapNotNull(InputDevice::getDevice).map { "${it.name}: ${it.descriptor}" } },
        field(
            "id.other.total_storage_bytes", s(R.string.id_total_storage), "StatFs(Environment.getDataDirectory()).getTotalBytes()",
            stability = Stability.PERMANENT_HARDWARE,
        ) { FieldValue.Ok(StatFs(Environment.getDataDirectory().path).totalBytes.toString(), "bytes") },
        // Attempts. There is no public API for the design capacity. PowerProfile is a hidden
        // class reached by reflection, and the sysfs node is usually closed by SELinux.
        field(
            "id.other.battery_design_capacity", s(R.string.id_battery_design_capacity), "com.android.internal.os.PowerProfile.getBatteryCapacity()",
            stability = Stability.PERMANENT_HARDWARE,
        ) {
            val profile = Class.forName("com.android.internal.os.PowerProfile")
            val capacity = profile.getMethod("getBatteryCapacity").invoke(profile.getConstructor(Context::class.java).newInstance(context))
            FieldValue.Ok(capacity.toString(), "mAh")
        },
        field(
            "id.other.battery_charge_full_design", s(R.string.id_battery_charge_full_design),
            "/sys/class/power_supply/battery/charge_full_design", stability = Stability.PERMANENT_HARDWARE,
        ) {
            File("/sys/class/power_supply/battery/charge_full_design").readText().trim().let { if (it.isEmpty()) null else FieldValue.Ok(it, "µAh") }
        },
        // Without QUERY_ALL_PACKAGES, an app targeting 30+ only sees a filtered list.
        field(
            "id.other.installed_packages", s(R.string.id_installed_packages), "PackageManager.getInstalledPackages()",
            appsListAccess, Stability.USER_CHANGEABLE, sensitive = true,
        ) {
            val names = context.packageManager.getInstalledPackages(0).map { it.packageName }.sorted()
            "${names.size}, SHA-256 of the sorted names ${sha256Hex(names.joinToString("\n").toByteArray())}"
        },
    )

    return findings + scoped + mediaDrmFields(context) + gmsFields(context) + blocked + macs + attestationFields(context) + other +
        identifiersAuditRows(context)
}
