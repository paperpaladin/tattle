// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.companion.CompanionDeviceManager
import android.content.Context
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * The Bluetooth reads behind a permission. On Android 12 and later (and because the app targets 31 or later) that is
 * BLUETOOTH_CONNECT at runtime; on Android 11 and earlier the same calls need the install-time BLUETOOTH.
 * Without it each row is NeedsPermission, so the user can grant it from the row and see the value appear.
 *
 * Bonded devices carry the names people give their headphones, cars and watches, and the address of each. The rows are
 * marked sensitive and the stability is "until the user unpairs".
 *
 * BLUETOOTH_SCAN is only shown as a state here. Nothing in this app starts discovery or an LE scan. getScanMode(),
 * isDiscovering() and getDiscoverableTimeout() are the three reads annotated BLUETOOTH_SCAN, and they only read state.
 */
internal fun btConnectFields(context: Context, live: RadioLive): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val adapterResult = runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter }
    val managerResult = runCatching { context.getSystemService(BluetoothManager::class.java) }
    val noAdapter = FieldValue.Unavailable(s(R.string.bt_no_adapter))
    val connect = btConnectName()
    val access = btConnectAccess()
    val connectGranted = btConnectGranted(context)
    val rows = mutableListOf<Field>()
    // The value of a read that needs BLUETOOTH_CONNECT: the permission request when it is not held.
    fun gated(): FieldValue? = if (connectGranted) null else FieldValue.NeedsPermission(connect)

    rows += field("bt.connect.explanation", s(R.string.bt_connect_explanation_label), "BluetoothAdapter.getBondedDevices()") {
        s(R.string.explain_bt_devices)
    }
    rows += field("bt.connect.permission", s(R.string.bt_connect_permission), "Context.checkSelfPermission($connect)", access = access) {
        if (connectGranted) s(R.string.radio_granted) else s(R.string.radio_denied)
    }
    rows += field(
        "bt.connect.max_audio_devices", s(R.string.bt_max_audio_devices),
        "BluetoothAdapter.getMaxConnectedAudioDevices(), API 33", access = access, minSdk = 33,
    ) {
        gated() ?: adapterResult.getOrThrow()?.maxConnectedAudioDevices?.let { FieldValue.Ok(it.toString(), "devices") } ?: noAdapter
    }

    // Profile connection state, from the public profile constants. BLUETOOTH_CONNECT is enforced for this call
    // for apps targeting 34 and later (docs/android-docs-audit.md); this app targets 37.
    for (p in btProfiles) {
        rows += field(
            "bt.profile.${p.key}", s(R.string.bt_profile_state, p.name), "BluetoothAdapter.getProfileConnectionState(${p.name})",
            access = access, minSdk = p.minSdk,
        ) {
            gated() ?: adapterResult.getOrThrow()?.let { btProfileStateName(it.getProfileConnectionState(p.id)) } ?: noAdapter
        }
    }
    // BluetoothManager.getConnectedDevices() accepts only the two GATT profiles. A count shows that something is
    // connected without listing it. The other profiles' devices are in the bonded list below.
    for (p in btProfiles.filter { it.id == BluetoothProfile.GATT || it.id == BluetoothProfile.GATT_SERVER }) {
        rows += field(
            "bt.connected.${p.key}", s(R.string.bt_connected_count, p.name), "BluetoothManager.getConnectedDevices(${p.name})",
            access = access, stability = Stability.USER_CHANGEABLE,
        ) {
            gated() ?: managerResult.getOrThrow()?.getConnectedDevices(p.id)?.let { FieldValue.Ok(it.size.toString(), "devices") } ?: noAdapter
        }
    }
    rows += field(
        "bt.connected.le_audio", s(R.string.bt_connected_count, "LE Audio"),
        "BluetoothLeAudio.getConnectedDevices() through BluetoothAdapter.getProfileProxy(), API 33",
        access = access, stability = Stability.USER_CHANGEABLE, minSdk = 33,
    ) {
        gated() ?: live.leAudioSkip?.let { FieldValue.Unavailable(it) }
            ?: live.leAudioConnected?.getOrThrow()?.let { FieldValue.Ok(it.toString(), "devices") }
            ?: FieldValue.Unavailable(s(R.string.radio_none_in_window, RADIO_WINDOW_MS))
    }

    // Codecs. The active codec has no public getter. The supported list has a public getter from API 35, but its
    // annotation is BLUETOOTH_PRIVILEGED, so an ordinary app is expected to get a SecurityException.
    rows += field(
        "bt.a2dp.codec_active", s(R.string.bt_a2dp_codec_active),
        "no public API: BluetoothA2dp.getCodecStatus() is hidden",
    ) { FieldValue.Unavailable(s(R.string.bt_a2dp_codec_active_reason)) }
    rows += field(
        "bt.a2dp.codecs_supported", s(R.string.bt_a2dp_codecs_supported),
        "BluetoothA2dp.getSupportedCodecTypes() through BluetoothAdapter.getProfileProxy(), API 35, annotated BLUETOOTH_PRIVILEGED",
        minSdk = 35,
    ) {
        gated() ?: live.a2dpSkip?.let { FieldValue.Unavailable(it) }
            ?: live.a2dpCodecs?.getOrThrow()?.ifEmpty { null }
            ?: FieldValue.Unavailable(s(R.string.radio_none_in_window, RADIO_WINDOW_MS))
    }

    rows += btCompanionRows(context)
    rows += btBondedRows(context, adapterResult, connect, access, connectGranted)
    rows += btScanRows(context, adapterResult)
    return rows
}

/** Counts of CompanionDeviceManager associations. The association names are not read: only how many there are. */
private fun btCompanionRows(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    return listOf(
        field(
            "bt.companion.associations", s(R.string.bt_companion_associations),
            "CompanionDeviceManager.getMyAssociations().size, API 33; getAssociations().size before that",
            stability = Stability.USER_CHANGEABLE,
        ) {
            val manager = context.getSystemService(CompanionDeviceManager::class.java)
                ?: return@field FieldValue.Unavailable(s(R.string.radio_no_service))
            val count = if (Build.VERSION.SDK_INT >= 33) manager.myAssociations.size else legacyAssociationCount(manager)
            FieldValue.Ok(count.toString(), "associations")
        },
    )
}

// getAssociations() returns the address strings and is deprecated from API 33, where getMyAssociations() replaces it.
@Suppress("DEPRECATION")
private fun legacyAssociationCount(manager: CompanionDeviceManager): Int = manager.associations.size

private fun btBondedRows(
    context: Context,
    adapterResult: Result<BluetoothAdapter?>,
    connect: String,
    access: io.github.paperpaladin.tattle.model.Access,
    granted: Boolean,
): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val source = "BluetoothAdapter.getBondedDevices()"
    val rows = mutableListOf<Field>()
    if (!granted) {
        rows += field("bt.bonded.count", s(R.string.bt_bonded_count), source, access = access, sensitive = true, stability = Stability.USER_CHANGEABLE) {
            FieldValue.NeedsPermission(connect)
        }
        return rows
    }
    val devices = try {
        val adapter = adapterResult.getOrThrow()
        if (adapter == null) {
            rows += field("bt.bonded.count", s(R.string.bt_bonded_count), source) { FieldValue.Unavailable(s(R.string.bt_no_adapter)) }
            return rows
        }
        adapter.bondedDevices.toList()
    } catch (t: Throwable) {
        rows += field("bt.bonded.count", s(R.string.bt_bonded_count), source, access = access, sensitive = true) { throw t }
        return rows
    }
    val user = Stability.USER_CHANGEABLE
    rows += field("bt.bonded.count", s(R.string.bt_bonded_count), source, access = access, stability = user, sensitive = true) {
        FieldValue.Ok(devices.size.toString(), "devices")
    }
    devices.forEachIndexed { i, d ->
        val prefix = "bt.bonded.$i"
        fun lab(what: Int) = s(R.string.bt_bonded_row, s(what), i + 1)
        fun row(key: String, what: Int, src: String, minSdk: Int = 0, read: () -> Any?) =
            field("$prefix.$key", lab(what), src, access = access, stability = user, sensitive = true, minSdk = minSdk, read = read)
        rows += row("name", R.string.bt_dev_name, "BluetoothDevice.getName()") { d.name }
        rows += field("$prefix.alias", lab(R.string.bt_dev_alias), "BluetoothDevice.getAlias(), API 30", access = access, stability = user, sensitive = true, minSdk = 30) { d.alias }
        rows += field("$prefix.address", lab(R.string.bt_dev_address), "BluetoothDevice.getAddress()", stability = user, sensitive = true) { d.address }
        rows += row("type", R.string.bt_dev_type, "BluetoothDevice.getType()") { btDeviceTypeName(d.type) }
        rows += row("bond_state", R.string.bt_dev_bond_state, "BluetoothDevice.getBondState()") { btBondStateName(d.bondState) }
        rows += row("class_major", R.string.bt_dev_class_major, "BluetoothDevice.getBluetoothClass().getMajorDeviceClass()") {
            d.bluetoothClass?.let { btMajorClassName(it.majorDeviceClass) } ?: FieldValue.Unavailable(s(R.string.bt_dev_no_class))
        }
        rows += row("class_minor", R.string.bt_dev_class_minor, "BluetoothDevice.getBluetoothClass().getDeviceClass()") {
            d.bluetoothClass?.let { "${btMinorClassName(it.deviceClass)} (${radioHex4(it.deviceClass)})" }
                ?: FieldValue.Unavailable(s(R.string.bt_dev_no_class))
        }
        rows += row("services", R.string.bt_dev_services, "BluetoothDevice.getBluetoothClass().hasService()") {
            val cls = d.bluetoothClass ?: return@row FieldValue.Unavailable(s(R.string.bt_dev_no_class))
            btServiceNames(cls::hasService).ifEmpty { FieldValue.Unavailable(s(R.string.bt_dev_no_services)) }
        }
        rows += row("uuids", R.string.bt_dev_uuids, "BluetoothDevice.getUuids()") { d.uuids?.joinToString(", ") ?: FieldValue.Unavailable(s(R.string.bt_dev_no_uuids)) }
        rows += field("$prefix.address_type", lab(R.string.bt_dev_address_type), "BluetoothDevice.getAddressType(), API 35", access = access, stability = user, sensitive = true, minSdk = 35) {
            btAddressTypeName(d.addressType)
        }
    }
    return rows
}

/** BLUETOOTH_SCAN: its state, the three reads that need it, and what it would unlock. No scan is started. */
private fun btScanRows(context: Context, adapterResult: Result<BluetoothAdapter?>): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val scan = btScanName()
    val access = btScanAccess()
    val granted = btScanGranted(context)
    val noAdapter = FieldValue.Unavailable(s(R.string.bt_no_adapter))
    fun gated(): FieldValue? = if (granted) null else FieldValue.NeedsPermission(scan)
    return listOf(
        field("bt.scan.permission", s(R.string.bt_scan_permission), "Context.checkSelfPermission($scan)", access = access) {
            if (granted) s(R.string.radio_granted) else s(R.string.radio_denied)
        },
        field("bt.scan.unlocks", s(R.string.bt_scan_unlocks_label), "BluetoothAdapter.startDiscovery(), BluetoothLeScanner.startScan(): not called") {
            s(R.string.bt_scan_unlocks)
        },
        field("bt.scan.mode", s(R.string.bt_scan_mode), "BluetoothAdapter.getScanMode()", access = access) {
            gated() ?: adapterResult.getOrThrow()?.let { btScanModeName(it.scanMode) } ?: noAdapter
        },
        field("bt.scan.discovering", s(R.string.bt_scan_discovering), "BluetoothAdapter.isDiscovering()", access = access) {
            gated() ?: adapterResult.getOrThrow()?.isDiscovering ?: noAdapter
        },
        field("bt.scan.discoverable_timeout", s(R.string.bt_scan_discoverable_timeout), "BluetoothAdapter.getDiscoverableTimeout(), API 33", access = access, minSdk = 33) {
            gated() ?: adapterResult.getOrThrow()?.let { a ->
                a.discoverableTimeout?.let { FieldValue.Ok(it.seconds.toString(), "s") } ?: FieldValue.Unavailable(s(R.string.bt_scan_no_timeout))
            } ?: noAdapter
        },
    )
}
