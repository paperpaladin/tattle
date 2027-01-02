// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the newer constants are plain strings and are safe to pass on older releases.
// HardwareIds: showing what a serial number read returns is the point of this app.
@file:Suppress("InlinedApi", "HardwareIds")

package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.app.UiModeManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import androidx.annotation.ChecksSdkIntAtLeast
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.io.File
import java.time.Instant

/** Tab 1, device and build. API levels and permissions were checked against the reference in December 2026. */
fun deviceFields(context: Context): List<Field> {
    val (propFields, props) = propertyFields(context)
    return nameFields(context) + buildFields(context) + versionFields(context) +
        typeFields(context) + emulatorField(context, props) + propFields + deviceAuditRows(context)
}

private fun nameFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val resolver = context.contentResolver
    val sdk = Build.VERSION.SDK_INT
    return listOf(
        // Public constant since API 25. The reference states no permission.
        field(
            "device.name", s(R.string.d_device_name), "Settings.Global.DEVICE_NAME",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { Settings.Global.getString(resolver, Settings.Global.DEVICE_NAME) },
        // "bluetooth_name" is not a public constant. For targetSdk 31 and later the settings provider
        // refuses hidden keys, so on Android 12+ this is expected to throw. Not in the reference; see the
        // emulator matrix for what is observed.
        field(
            "device.bluetooth_name.settings", s(R.string.d_bluetooth_name_settings),
            "Settings.Secure.getString(\"bluetooth_name\"), hidden key, observed readable up to Android 12 and refused from 13",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { Settings.Secure.getString(resolver, "bluetooth_name") },
        // Reference: targetSdk 30 or lower needs BLUETOOTH (normal), targetSdk 31+ needs BLUETOOTH_CONNECT
        // (runtime). This app targets 31+, so on Android 12+ the runtime permission applies. On Android 11
        // and lower BLUETOOTH_CONNECT does not exist and the old normal permission is what is checked.
        field(
            "device.bluetooth_name.adapter", s(R.string.d_bluetooth_name_adapter),
            "BluetoothManager.getAdapter().getName()",
            access = if (sdk >= 31) Access.RuntimePermission(Manifest.permission.BLUETOOTH_CONNECT)
            else Access.NormalPermission(Manifest.permission.BLUETOOTH),
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            when {
                adapter == null -> FieldValue.Unavailable(s(R.string.d_no_bluetooth))
                sdk >= 31 && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) !=
                    PackageManager.PERMISSION_GRANTED -> FieldValue.NeedsPermission(Manifest.permission.BLUETOOTH_CONNECT)
                else -> adapter.name
            }
        },
        // No table is bundled: every candidate found derives from Google's Play supported devices CSV,
        // which carries no licence of its own.
        field("device.marketing_name", s(R.string.d_marketing_name), s(R.string.d_marketing_name_source)) {
            FieldValue.Unavailable(s(R.string.d_marketing_name_reason))
        },
    )
}

// Build values identify the model and firmware, the same on every unit, so they carry no stability.
// The annotation tells lint that the read only runs when the device is at minSdk or later.
@ChecksSdkIntAtLeast(parameter = 3, lambda = 4)
private inline fun buildField(context: Context, name: String, label: Int, minSdk: Int = 0, read: () -> Any?): Field =
    field("build.${name.lowercase()}", context.getString(label), "Build.$name", minSdk = minSdk, read = read)

private fun buildFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        buildField(context, "MANUFACTURER", R.string.f_manufacturer) { Build.MANUFACTURER },
        buildField(context, "BRAND", R.string.f_brand) { Build.BRAND },
        buildField(context, "MODEL", R.string.f_model) { Build.MODEL },
        buildField(context, "DEVICE", R.string.f_device) { Build.DEVICE },
        buildField(context, "PRODUCT", R.string.d_product) { Build.PRODUCT },
        buildField(context, "BOARD", R.string.d_board) { Build.BOARD },
        buildField(context, "HARDWARE", R.string.d_hardware) { Build.HARDWARE },
        buildField(context, "BOOTLOADER", R.string.d_bootloader) { Build.BOOTLOADER },
        buildField(context, "FINGERPRINT", R.string.f_fingerprint) { Build.FINGERPRINT },
        buildField(context, "DISPLAY", R.string.d_display) { Build.DISPLAY },
        buildField(context, "ID", R.string.d_build_id) { Build.ID },
        buildField(context, "TAGS", R.string.d_tags) { Build.TAGS },
        buildField(context, "TYPE", R.string.d_type) { Build.TYPE },
        buildField(context, "USER", R.string.d_user) { Build.USER },
        buildField(context, "HOST", R.string.d_host) { Build.HOST },
        buildField(context, "TIME", R.string.d_time) { "${Instant.ofEpochMilli(Build.TIME)} (${Build.TIME} ms)" },
        // May be null, for instance when the radio is off.
        field("build.radio_version", s(R.string.d_radio_version), "Build.getRadioVersion()") { Build.getRadioVersion() },
        field("build.abis", s(R.string.f_abis), "Build.SUPPORTED_ABIS") { Build.SUPPORTED_ABIS },
        buildField(context, "SUPPORTED_32_BIT_ABIS", R.string.d_abis_32) { Build.SUPPORTED_32_BIT_ABIS },
        buildField(context, "SUPPORTED_64_BIT_ABIS", R.string.d_abis_64) { Build.SUPPORTED_64_BIT_ABIS },
        buildField(context, "SOC_MANUFACTURER", R.string.d_soc_manufacturer, 31) { Build.SOC_MANUFACTURER },
        buildField(context, "SOC_MODEL", R.string.f_soc_model, 31) { Build.SOC_MODEL },
        buildField(context, "SKU", R.string.d_sku, 31) { Build.SKU },
        buildField(context, "ODM_SKU", R.string.d_odm_sku, 31) { Build.ODM_SKU },
        buildField(context, "STRONGBOX_MANUFACTURER", R.string.d_strongbox_manufacturer, 37) { Build.STRONGBOX_MANUFACTURER },
        buildField(context, "STRONGBOX_MODEL", R.string.d_strongbox_model, 37) { Build.STRONGBOX_MODEL },
        field(
            "build.fingerprinted_partitions", s(R.string.d_partitions), "Build.getFingerprintedPartitions()", minSdk = 29,
        ) {
            Build.getFingerprintedPartitions().joinToString("; ") {
                "${it.name}: ${it.fingerprint} (${Instant.ofEpochMilli(it.buildTimeMillis)})"
            }
        },
        // Deprecated in API 26. The reference says the field is always "unknown".
        field(
            "build.serial_field", s(R.string.d_serial_field), "Build.SERIAL",
            stability = Stability.PERMANENT_HARDWARE, sensitive = true,
        ) { @Suppress("DEPRECATION") Build.SERIAL },
        // From API 29 this needs READ_PRIVILEGED_PHONE_STATE (preloaded apps only), carrier privileges,
        // the default SMS role or device owner status. With targetSdk 29+ anything else gets a
        // SecurityException; with targetSdk 28 or lower plus READ_PHONE_STATE it returned "unknown".
        // No Access tier matches "privileged app". Shizuku is the nearest one an ordinary user can reach.
        field(
            "build.serial", s(R.string.f_serial),
            "Build.getSerial(), needs READ_PRIVILEGED_PHONE_STATE since API 29",
            access = if (Build.VERSION.SDK_INT >= 29) Access.Shizuku else Access.RuntimePermission(Manifest.permission.READ_PHONE_STATE),
            stability = Stability.PERMANENT_HARDWARE, sensitive = true,
        ) { Build.getSerial() },
    )
}

private fun versionFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        buildField(context, "VERSION.RELEASE", R.string.f_android_version) { Build.VERSION.RELEASE },
        buildField(context, "VERSION.RELEASE_OR_CODENAME", R.string.d_release_or_codename, 30) { Build.VERSION.RELEASE_OR_CODENAME },
        buildField(context, "VERSION.RELEASE_OR_PREVIEW_DISPLAY", R.string.d_release_or_preview, 33) { Build.VERSION.RELEASE_OR_PREVIEW_DISPLAY },
        field("build.version.sdk", s(R.string.f_api_level), "Build.VERSION.SDK_INT") { Build.VERSION.SDK_INT },
        buildField(context, "VERSION.SDK_INT_FULL", R.string.d_sdk_int_full, 36) {
            val full = Build.VERSION.SDK_INT_FULL
            "${Build.getMajorSdkVersion(full)}.${Build.getMinorSdkVersion(full)} ($full)"
        },
        buildField(context, "VERSION.SECURITY_PATCH", R.string.f_security_patch) { Build.VERSION.SECURITY_PATCH },
        buildField(context, "VERSION.BASE_OS", R.string.d_base_os) { Build.VERSION.BASE_OS },
        buildField(context, "VERSION.INCREMENTAL", R.string.d_incremental) { Build.VERSION.INCREMENTAL },
        buildField(context, "VERSION.CODENAME", R.string.d_codename) { Build.VERSION.CODENAME },
        buildField(context, "VERSION.PREVIEW_SDK_INT", R.string.d_preview_sdk) { Build.VERSION.PREVIEW_SDK_INT },
        // 0 means the device declares no media performance class.
        buildField(context, "VERSION.MEDIA_PERFORMANCE_CLASS", R.string.d_media_performance_class, 31) { Build.VERSION.MEDIA_PERFORMANCE_CLASS },
    )
}

private val formFactorFeatures = listOf(
    PackageManager.FEATURE_WATCH, PackageManager.FEATURE_LEANBACK, PackageManager.FEATURE_AUTOMOTIVE,
    PackageManager.FEATURE_PC, PackageManager.FEATURE_SENSOR_HINGE_ANGLE, PackageManager.FEATURE_TELEPHONY,
    PackageManager.FEATURE_EMBEDDED, PackageManager.FEATURE_TOUCHSCREEN,
)

private fun typeFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val config = context.resources.configuration
    fun uiMode() = context.getSystemService(UiModeManager::class.java).currentModeType
    fun features() = formFactorFeatures.filter { context.packageManager.hasSystemFeature(it) }
    return listOf(
        field(
            "device.type", s(R.string.d_device_type),
            "UiModeManager.getCurrentModeType(), PackageManager.hasSystemFeature(), Configuration.smallestScreenWidthDp",
        ) { classifyDeviceType(uiMode(), features().toSet(), config.smallestScreenWidthDp).name.lowercase().replace('_', ' ') },
        field("device.ui_mode_type", s(R.string.d_ui_mode_type), "UiModeManager.getCurrentModeType()") { uiModeTypeName(uiMode()) },
        field("device.config.ui_mode_type", s(R.string.d_config_ui_mode), "Configuration.uiMode & UI_MODE_TYPE_MASK") {
            uiModeTypeName(config.uiMode and Configuration.UI_MODE_TYPE_MASK)
        },
        field("device.config.smallest_width", s(R.string.d_smallest_width), "Configuration.smallestScreenWidthDp") {
            FieldValue.Ok(config.smallestScreenWidthDp.toString(), "dp")
        },
        field("device.form_features", s(R.string.d_form_features), "PackageManager.hasSystemFeature()") { features() },
    )
}

private fun emulatorField(context: Context, props: Map<String, String>): Field = field(
    "device.emulator_signals", context.getString(R.string.d_emulator_signals),
    "Build.HARDWARE, BOARD, FINGERPRINT, MODEL, PRODUCT, MANUFACTURER, DEVICE; getprop ro.kernel.qemu, ro.boot.qemu, ro.hardware, qemu.*",
) {
    val build = mapOf(
        "HARDWARE" to Build.HARDWARE, "BOARD" to Build.BOARD, "FINGERPRINT" to Build.FINGERPRINT, "MODEL" to Build.MODEL,
        "PRODUCT" to Build.PRODUCT, "MANUFACTURER" to Build.MANUFACTURER, "DEVICE" to Build.DEVICE,
    )
    emulatorSignals(build, props).ifEmpty { listOf(context.getString(R.string.d_none_found)) }
}

private val buildPropFiles = listOf(
    "system" to "/system/build.prop",
    "vendor" to "/vendor/build.prop",
    "product" to "/product/etc/build.prop",
    "odm" to "/odm/etc/build.prop",
)

// Properties shown by name in the main view, in the order of the inventory.
private val mainProps = listOf(
    "ro.product.first_api_level" to R.string.p_first_api_level,
    "ro.board.platform" to R.string.p_board_platform,
    "ro.hardware" to R.string.p_hardware,
    "ro.treble.enabled" to R.string.p_treble,
    "ro.vndk.version" to R.string.p_vndk,
    "ro.build.ab_update" to R.string.p_ab_update,
    "ro.boot.slot_suffix" to R.string.p_slot_suffix,
    "ro.boot.dynamic_partitions" to R.string.p_dynamic_partitions,
    "ro.virtual_ab.enabled" to R.string.p_virtual_ab,
    "ro.boot.verifiedbootstate" to R.string.p_verified_boot,
    "ro.boot.flash.locked" to R.string.p_flash_locked,
    "ro.boot.vbmeta.digest" to R.string.p_vbmeta_digest,
    "ro.crypto.state" to R.string.p_crypto_state,
    "ro.crypto.type" to R.string.p_crypto_type,
    "ro.debuggable" to R.string.p_debuggable,
    "ro.secure" to R.string.p_secure,
    "ro.zygote" to R.string.p_zygote,
    "ro.opengles.version" to R.string.p_opengles,
    "ro.sf.lcd_density" to R.string.p_lcd_density,
    "ro.hwui.use_vulkan" to R.string.p_use_vulkan,
    "dalvik.vm.heapsize" to R.string.p_heapsize,
    "dalvik.vm.heapgrowthlimit" to R.string.p_heapgrowthlimit,
    "ro.vendor.build.security_patch" to R.string.p_vendor_patch,
    "gsm.version.baseband" to R.string.p_baseband,
    "persist.sys.timezone" to R.string.p_timezone,
    "ro.kernel.qemu" to R.string.p_qemu,
)

/**
 * System properties from `getprop` and from each build.prop file. An app only sees the properties its
 * SELinux domain may read, so a missing property means "not set or not readable", never "not set".
 * android.os.SystemProperties is not tried by reflection: it is a hidden API and is subject to the same
 * SELinux check as getprop, so it would add nothing.
 */
private fun propertyFields(context: Context): Pair<List<Field>, Map<String, String>> {
    fun s(id: Int) = context.getString(id)
    // name -> (value, source). getprop first, so the live value wins over the one in a file.
    val all = LinkedHashMap<String, Pair<String, String>>()
    val readers = ArrayList<Field>()
    readers += field("props.getprop", s(R.string.p_getprop_count), "getprop") {
        val process = ProcessBuilder("getprop").redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        process.waitFor()
        val live = parseGetprop(output)
        live.forEach { (k, v) -> all[k] = v to "getprop $k" }
        live.size
    }
    for ((partition, path) in buildPropFiles) {
        readers += field("props.file.$partition", context.getString(R.string.p_file_count, path), path) {
            val parsed = parseBuildProp(File(path).readText())
            parsed.forEach { (k, v) -> all.getOrPut(k) { v to path } }
            parsed.size
        }
    }
    val main = mainProps.map { (name, label) ->
        val found = all[name]
        field("device.prop.$name", s(label), found?.second ?: "getprop $name") {
            found?.first ?: FieldValue.Unavailable(s(R.string.p_not_readable))
        }
    }
    val list = all.map { (name, found) ->
        val sensitive = isSensitiveProp(name)
        field(
            "prop.$name", name, found.second, sensitive = sensitive,
            stability = if (sensitive && name.contains("serial")) Stability.PERMANENT_HARDWARE else null,
        ) { found.first.trim() }
    }
    return Pair(main + readers + list, all.mapValues { it.value.first })
}
