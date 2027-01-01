// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val ADAPTER = "BluetoothManager.getAdapter()"

/**
 * Bluetooth without any permission: the feature flags, the adapter, and every is...Supported query the adapter offers.
 * None of these is annotated with a permission in platform 37.2, but the API 33 queries that return a status code
 * report ERROR_MISSING_BLUETOOTH_CONNECT_PERMISSION when the stack wants the permission, and that is shown as it is.
 * The adapter name and address are not here: they are device.bluetooth_name.* and id.mac.bluetooth.
 *
 * Not offered by the public API in platform 37.2, so not shown as capability rows: a "channel sounding supported" or
 * "distance measurement supported" query. The feature flag and android.ranging (uwb group) are the public signals.
 */
internal fun btFeatureFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val pm = context.packageManager
    val adapterResult = runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter }
    val noAdapter = FieldValue.Unavailable(s(R.string.bt_no_adapter))
    // The controller answers only while Bluetooth is on, or on for LE alone (the hidden STATE_BLE_ON, 15). While it
    // is off these calls return false, 0 or null, which would read as missing hardware and lower the inferred version.
    fun cap(read: (BluetoothAdapter) -> Any?): Any? {
        val a = adapterResult.getOrThrow() ?: return noAdapter
        if (a.state != BluetoothAdapter.STATE_ON && a.state != 15) return FieldValue.Unavailable(s(R.string.bt_off_no_answer))
        return read(a)
    }
    val rows = mutableListOf<Field>()

    rows += field("bt.explanation", s(R.string.bt_features_explanation_label), "BluetoothAdapter.isLe2MPhySupported()") {
        s(R.string.explain_bt_features)
    }
    rows += field("bt.feature.classic", s(R.string.bt_feature_classic), "PackageManager.hasSystemFeature(FEATURE_BLUETOOTH)") {
        pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)
    }
    rows += field("bt.feature.le", s(R.string.bt_feature_le), "PackageManager.hasSystemFeature(FEATURE_BLUETOOTH_LE)") {
        pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    }
    rows += field(
        "bt.feature.channel_sounding", s(R.string.bt_feature_channel_sounding),
        "PackageManager.hasSystemFeature(FEATURE_BLUETOOTH_LE_CHANNEL_SOUNDING), feature added in API 36",
        minSdk = 36,
    ) { pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE_CHANNEL_SOUNDING) }
    rows += field("bt.feature.companion", s(R.string.bt_feature_companion), "PackageManager.hasSystemFeature(FEATURE_COMPANION_DEVICE_SETUP)") {
        pm.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)
    }

    rows += field("bt.adapter.present", s(R.string.bt_adapter_present), ADAPTER) { adapterResult.getOrThrow() != null }
    rows += field("bt.adapter.state", s(R.string.bt_adapter_state), "BluetoothAdapter.getState()") {
        adapterResult.getOrThrow()?.let { btStateName(it.state) } ?: noAdapter
    }
    rows += field("bt.adapter.enabled", s(R.string.bt_adapter_enabled), "BluetoothAdapter.isEnabled()") {
        adapterResult.getOrThrow()?.isEnabled ?: noAdapter
    }

    // Capability queries. Each is its own row, so a failure in one does not hide the others.
    rows += field("bt.cap.le_2m_phy", s(R.string.bt_cap_2m), "BluetoothAdapter.isLe2MPhySupported(), API 26", stability = Stability.PERMANENT_HARDWARE) {
        cap { it.isLe2MPhySupported }
    }
    rows += field("bt.cap.le_coded_phy", s(R.string.bt_cap_coded), "BluetoothAdapter.isLeCodedPhySupported(), API 26", stability = Stability.PERMANENT_HARDWARE) {
        cap { it.isLeCodedPhySupported }
    }
    rows += field(
        "bt.cap.le_extended_advertising", s(R.string.bt_cap_extended_adv),
        "BluetoothAdapter.isLeExtendedAdvertisingSupported(), API 26", stability = Stability.PERMANENT_HARDWARE,
    ) { cap { it.isLeExtendedAdvertisingSupported } }
    rows += field(
        "bt.cap.le_periodic_advertising", s(R.string.bt_cap_periodic_adv),
        "BluetoothAdapter.isLePeriodicAdvertisingSupported(), API 26", stability = Stability.PERMANENT_HARDWARE,
    ) { cap { it.isLePeriodicAdvertisingSupported } }
    rows += field(
        "bt.cap.le_max_advertising_data", s(R.string.bt_cap_max_adv_data),
        "BluetoothAdapter.getLeMaximumAdvertisingDataLength(), API 26", stability = Stability.PERMANENT_HARDWARE,
    ) { cap { FieldValue.Ok(it.leMaximumAdvertisingDataLength.toString(), "bytes") } }
    rows += field(
        "bt.cap.multiple_advertisement", s(R.string.bt_cap_multi_adv),
        "BluetoothAdapter.isMultipleAdvertisementSupported(), API 21", stability = Stability.PERMANENT_HARDWARE,
    ) { cap { it.isMultipleAdvertisementSupported } }
    rows += field(
        "bt.cap.offloaded_filtering", s(R.string.bt_cap_offload_filter),
        "BluetoothAdapter.isOffloadedFilteringSupported(), API 21", stability = Stability.PERMANENT_HARDWARE,
    ) { cap { it.isOffloadedFilteringSupported } }
    rows += field(
        "bt.cap.offloaded_scan_batching", s(R.string.bt_cap_offload_batch),
        "BluetoothAdapter.isOffloadedScanBatchingSupported(), API 21", stability = Stability.PERMANENT_HARDWARE,
    ) { cap { it.isOffloadedScanBatchingSupported } }
    rows += field(
        "bt.cap.le_audio", s(R.string.bt_cap_le_audio),
        "BluetoothAdapter.isLeAudioSupported(), API 33", stability = Stability.PERMANENT_HARDWARE, minSdk = 33,
    ) { cap { btStatusCodeName(it.isLeAudioSupported) } }
    rows += field(
        "bt.cap.le_audio_broadcast_source", s(R.string.bt_cap_le_audio_source),
        "BluetoothAdapter.isLeAudioBroadcastSourceSupported(), API 33", stability = Stability.PERMANENT_HARDWARE, minSdk = 33,
    ) { cap { btStatusCodeName(it.isLeAudioBroadcastSourceSupported) } }
    rows += field(
        "bt.cap.le_audio_broadcast_assistant", s(R.string.bt_cap_le_audio_assistant),
        "BluetoothAdapter.isLeAudioBroadcastAssistantSupported(), API 33", stability = Stability.PERMANENT_HARDWARE, minSdk = 33,
    ) { cap { btStatusCodeName(it.isLeAudioBroadcastAssistantSupported) } }
    rows += field(
        "bt.cap.le_high_data_throughput", s(R.string.bt_cap_hdt),
        "BluetoothAdapter.isLeHighDataThroughputPhySupported(), API 37", stability = Stability.PERMANENT_HARDWARE, minSdk = 37,
    ) { cap { btStatusCodeName(it.isLeHighDataThroughputPhySupported) } }
    rows += field("bt.cap.le_advertiser", s(R.string.bt_cap_advertiser), "BluetoothAdapter.getBluetoothLeAdvertiser(), API 21") {
        cap { it.bluetoothLeAdvertiser != null }
    }
    rows += field("bt.cap.le_scanner", s(R.string.bt_cap_scanner), "BluetoothAdapter.getBluetoothLeScanner(), API 21") {
        cap { it.bluetoothLeScanner != null }
    }

    // The inferred version. The rule is in btInferredVersion() and is repeated in the explanation row.
    rows += field(
        "bt.inferred.version", s(R.string.bt_inferred_version),
        "inferred: btInferredVersion() from the feature queries above, not read from the controller",
    ) {
        cap { btInferredVersion(btFeaturesOf(context, it)) }
    }
    rows += field("bt.inferred.rule", s(R.string.bt_inferred_rule_label), "btInferredVersion()") { s(R.string.bt_inferred_rule) }
    return rows
}

/** Every query guarded by its own release and its own try block: a query that fails counts as "not supported". */
private fun btFeaturesOf(context: Context, a: BluetoothAdapter): BtFeatures {
    val pm = context.packageManager
    fun ask(minSdk: Int, read: () -> Boolean) = Build.VERSION.SDK_INT >= minSdk && runCatching(read).getOrDefault(false)
    return BtFeatures(
        le = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE),
        phy2m = ask(26) { a.isLe2MPhySupported },
        phyCoded = ask(26) { a.isLeCodedPhySupported },
        extendedAdvertising = ask(26) { a.isLeExtendedAdvertisingSupported },
        periodicAdvertising = ask(26) { a.isLePeriodicAdvertisingSupported },
        leAudio = Build.VERSION.SDK_INT >= 33 && runCatching {
            a.isLeAudioSupported == BluetoothStatusCodes.FEATURE_SUPPORTED ||
                a.isLeAudioBroadcastSourceSupported == BluetoothStatusCodes.FEATURE_SUPPORTED ||
                a.isLeAudioBroadcastAssistantSupported == BluetoothStatusCodes.FEATURE_SUPPORTED
        }.getOrDefault(false),
        channelSounding = runCatching { pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE_CHANNEL_SOUNDING) }.getOrDefault(false),
    )
}
