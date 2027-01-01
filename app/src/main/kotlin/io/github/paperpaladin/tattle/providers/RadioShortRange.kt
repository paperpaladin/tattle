// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.ConsumerIrManager
import androidx.annotation.RequiresApi
import android.ranging.RangingCapabilities
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val UWB_RANGING_PERMISSION = "android.permission.UWB_RANGING"
private const val RANGING_PERMISSION = "android.permission.RANGING"
private const val TRANSMIT_IR_PERMISSION = "android.permission.TRANSMIT_IR"

/**
 * The short-range radios other than Bluetooth and NFC: UWB, Thread, Ethernet and the infrared emitter.
 *
 * - UWB: the platform API (android.uwb) is a system API, so an ordinary app reads the feature flag and the permission
 *   state only. Android 16 added android.ranging, which does give a capabilities callback (UWB, Bluetooth channel sounding,
 *   Wi-Fi round trip time, Wi-Fi proximity detection); it is read from the shared window in RadioLive.kt. FEATURE_UWB is API
 *   34 (the specification says 31, which is when UWB_RANGING appeared). UWB_RANGING is a runtime permission in the
 *   nearby devices group; RANGING (36) is the newer one.
 * - Thread: android.net.thread is a system API; an ordinary app reads the feature flag (API 36).
 * - Ethernet: only the feature flag. Whether a network has TRANSPORT_ETHERNET is the networks provider's row.
 * - Infrared: ConsumerIrManager.hasIrEmitter() and getCarrierFrequencies(). TRANSMIT_IR is a normal permission, so it is
 *   granted at install when declared. transmit() is never called.
 */
internal fun radioShortRangeFields(context: Context, live: RadioLive): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val pm = context.packageManager
    val rows = mutableListOf<Field>()

    fun state(permission: String) = if (radioGranted(context, permission)) s(R.string.radio_granted) else s(R.string.radio_denied)
    rows += field("uwb.explanation", s(R.string.uwb_explanation_label), "PackageManager.hasSystemFeature(FEATURE_UWB)") { s(R.string.explain_uwb) }
    rows += field("uwb.feature", s(R.string.uwb_feature), "PackageManager.hasSystemFeature(FEATURE_UWB), API 34") {
        pm.hasSystemFeature(PackageManager.FEATURE_UWB)
    }
    rows += field("uwb.api", s(R.string.uwb_api), "android.uwb.UwbManager, a system API") { FieldValue.Unavailable(s(R.string.uwb_api_reason)) }
    rows += field("uwb.permission.uwb_ranging", s(R.string.uwb_permission), "Context.checkSelfPermission(UWB_RANGING), API 31", access = Access.RuntimePermission(UWB_RANGING_PERMISSION), minSdk = 31) {
        state(UWB_RANGING_PERMISSION)
    }
    rows += field("uwb.permission.ranging", s(R.string.ranging_permission), "Context.checkSelfPermission(RANGING), API 36", access = Access.RuntimePermission(RANGING_PERMISSION), minSdk = 36) {
        state(RANGING_PERMISSION)
    }

    // android.ranging capabilities, API 36. A null snapshot means nothing arrived in the shared window.
    @RequiresApi(36)
    fun ranging(read: (RangingCapabilities) -> Any?): Any? {
        live.rangingSkip?.let { return FieldValue.Unavailable(it) }
        live.rangingError?.let { throw it }
        val caps = live.ranging as? RangingCapabilities
            ?: return FieldValue.Unavailable(s(R.string.radio_none_in_window, RADIO_WINDOW_MS))
        return read(caps)
    }
    val rangingSource = "RangingManager.registerCapabilitiesCallback(), API 36"
    rows += field("uwb.ranging.technologies", s(R.string.ranging_technologies), "RangingCapabilities.getTechnologyAvailability(), API 36", minSdk = 36) {
        ranging { caps ->
            caps.technologyAvailability.entries.sortedBy { it.key }.map { (tech, state) ->
                "${radioRangingTechName(tech)}: ${radioRangingAvailabilityName(state)}"
            }.ifEmpty { FieldValue.Unavailable(s(R.string.ranging_none)) }
        }
    }
    rows += field("uwb.ranging.distance", s(R.string.ranging_uwb_distance), "UwbRangingCapabilities.isDistanceMeasurementSupported(), API 36", minSdk = 36) {
        ranging { it.uwbCapabilities?.isDistanceMeasurementSupported ?: FieldValue.Unavailable(s(R.string.ranging_no_uwb)) }
    }
    rows += field("uwb.ranging.azimuth", s(R.string.ranging_uwb_azimuth), "UwbRangingCapabilities.isAzimuthalAngleSupported(), API 36", minSdk = 36) {
        ranging { it.uwbCapabilities?.isAzimuthalAngleSupported ?: FieldValue.Unavailable(s(R.string.ranging_no_uwb)) }
    }
    rows += field("uwb.ranging.elevation", s(R.string.ranging_uwb_elevation), "UwbRangingCapabilities.isElevationAngleSupported(), API 36", minSdk = 36) {
        ranging { it.uwbCapabilities?.isElevationAngleSupported ?: FieldValue.Unavailable(s(R.string.ranging_no_uwb)) }
    }
    rows += field("uwb.ranging.background", s(R.string.ranging_uwb_background), "UwbRangingCapabilities.isBackgroundRangingSupported(), API 36", minSdk = 36) {
        ranging { it.uwbCapabilities?.isBackgroundRangingSupported ?: FieldValue.Unavailable(s(R.string.ranging_no_uwb)) }
    }
    rows += field("uwb.ranging.channels", s(R.string.ranging_uwb_channels), "UwbRangingCapabilities.getSupportedChannels(), API 36", stability = Stability.PERMANENT_HARDWARE, minSdk = 36) {
        ranging { it.uwbCapabilities?.supportedChannels?.ifEmpty { null } ?: FieldValue.Unavailable(s(R.string.ranging_no_uwb)) }
    }
    rows += field("uwb.ranging.min_interval", s(R.string.ranging_uwb_min_interval), "UwbRangingCapabilities.getMinimumRangingInterval(), API 36", stability = Stability.PERMANENT_HARDWARE, minSdk = 36) {
        ranging { caps -> caps.uwbCapabilities?.minimumRangingInterval?.let { FieldValue.Ok(it.toMillis().toString(), "ms") } ?: FieldValue.Unavailable(s(R.string.ranging_no_uwb)) }
    }
    rows += field("uwb.ranging.channel_sounding_levels", s(R.string.ranging_cs_levels), "BleCsRangingCapabilities.getSupportedSecurityLevels(), API 36", minSdk = 36) {
        ranging { it.csCapabilities?.supportedSecurityLevels?.sorted()?.ifEmpty { null } ?: FieldValue.Unavailable(s(R.string.ranging_no_cs)) }
    }
    rows += field("uwb.ranging.rtt_periodic", s(R.string.ranging_rtt_periodic), "RttRangingCapabilities.hasPeriodicRangingHardwareFeature(), API 36", minSdk = 36) {
        ranging { it.rttRangingCapabilities?.hasPeriodicRangingHardwareFeature() ?: FieldValue.Unavailable(s(R.string.ranging_no_rtt)) }
    }
    rows += field("uwb.ranging.source", s(R.string.ranging_source), rangingSource) { s(R.string.ranging_source_value) }

    rows += field("thread.feature", s(R.string.thread_feature), "PackageManager.hasSystemFeature(FEATURE_THREAD_NETWORK), API 36", minSdk = 36) {
        pm.hasSystemFeature(PackageManager.FEATURE_THREAD_NETWORK)
    }
    rows += field("thread.api", s(R.string.thread_api), "android.net.thread.ThreadNetworkController, a system API") { FieldValue.Unavailable(s(R.string.thread_api_reason)) }

    rows += field("ethernet.feature", s(R.string.ethernet_feature), "PackageManager.hasSystemFeature(FEATURE_ETHERNET), API 24") {
        pm.hasSystemFeature(PackageManager.FEATURE_ETHERNET)
    }

    val irAccess = Access.NormalPermission(TRANSMIT_IR_PERMISSION)
    val ir = runCatching { context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager }
    val noIr = FieldValue.Unavailable(s(R.string.ir_no_service))
    rows += field("ir.feature", s(R.string.ir_feature), "PackageManager.hasSystemFeature(FEATURE_CONSUMER_IR)") { pm.hasSystemFeature(PackageManager.FEATURE_CONSUMER_IR) }
    rows += field("ir.permission.transmit_ir", s(R.string.ir_permission), "Context.checkSelfPermission(TRANSMIT_IR), a normal permission", access = irAccess) { state(TRANSMIT_IR_PERMISSION) }
    rows += field("ir.emitter", s(R.string.ir_emitter), "ConsumerIrManager.hasIrEmitter()", stability = Stability.PERMANENT_HARDWARE) {
        ir.getOrThrow()?.hasIrEmitter() ?: noIr
    }
    // getCarrierFrequencies() is the one read that needs TRANSMIT_IR. transmit() is never called.
    rows += field("ir.carrier_frequencies", s(R.string.ir_carriers), "ConsumerIrManager.getCarrierFrequencies()", access = irAccess, stability = Stability.PERMANENT_HARDWARE) {
        val manager = ir.getOrThrow() ?: return@field noIr
        if (!manager.hasIrEmitter()) return@field FieldValue.Unavailable(s(R.string.ir_no_emitter))
        manager.carrierFrequencies?.map { "${it.minFrequency} to ${it.maxFrequency} Hz" }?.ifEmpty { null } ?: FieldValue.Unavailable(s(R.string.ir_no_ranges))
    }
    return rows
}
