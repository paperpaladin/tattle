// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.telephony.SubscriptionManager
import android.telephony.euicc.EuiccManager
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private val telephonyFeatures = listOf(
    "telephony" to R.string.cell_feat_telephony,
    "telephony.subscription" to R.string.cell_feat_subscription,
    "telephony.radio.access" to R.string.cell_feat_radio_access,
    "telephony.calling" to R.string.cell_feat_calling,
    "telephony.data" to R.string.cell_feat_data,
    "telephony.messaging" to R.string.cell_feat_messaging,
    "telephony.ims" to R.string.cell_feat_ims,
    "telephony.euicc" to R.string.cell_feat_euicc,
    "telephony.satellite" to R.string.cell_feat_satellite,
    "telephony.gsm" to R.string.cell_feat_gsm,
    "telephony.cdma" to R.string.cell_feat_cdma,
)

/**
 * What a phone reports with no permission at all. A device without FEATURE_TELEPHONY still gets every row,
 * each showing whatever the API returns (often an empty string or zero) or throws. The system features
 * come first, so the rows below can be read against them.
 */
@Suppress("DEPRECATION")
internal fun cellBasicFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    fun tm() = cellTm(context)
    val user = Stability.USER_CHANGEABLE
    val rows = mutableListOf<Field>()

    for ((name, label) in telephonyFeatures) {
        rows += field("cell.feature.${name.removePrefix("telephony").removePrefix(".").ifEmpty { "telephony" }}", s(label),
            "PackageManager.hasSystemFeature(\"android.hardware.$name\")", stability = Stability.PERMANENT_HARDWARE) {
            context.packageManager.hasSystemFeature("android.hardware.$name")
        }
    }

    // Network the phone is attached to. The operator and country change with where the user travels, so they are
    // personal. The raw getters return an empty string when there is no service.
    rows += field("cell.network.operator_name", s(R.string.cell_net_operator_name), "TelephonyManager.getNetworkOperatorName()", sensitive = true, stability = user) { tm().networkOperatorName }
    rows += field("cell.network.operator", s(R.string.cell_net_operator), "TelephonyManager.getNetworkOperator()", sensitive = true, stability = user) { tm().networkOperator }
    rows += field("cell.network.mcc_mnc", s(R.string.cell_net_mcc_mnc), "TelephonyManager.getNetworkOperator()", sensitive = true, stability = user) {
        cellPlmnText(tm().networkOperator)
    }
    rows += field("cell.network.country", s(R.string.cell_net_country), "TelephonyManager.getNetworkCountryIso()", sensitive = true, stability = user) { tm().networkCountryIso }
    rows += field("cell.network.roaming", s(R.string.cell_net_roaming), "TelephonyManager.isNetworkRoaming()", sensitive = true, stability = user) { tm().isNetworkRoaming }

    // The SIM card.
    rows += field("cell.sim.operator_name", s(R.string.cell_sim_operator_name), "TelephonyManager.getSimOperatorName()", sensitive = true, stability = user) { tm().simOperatorName }
    rows += field("cell.sim.operator", s(R.string.cell_sim_operator), "TelephonyManager.getSimOperator()", sensitive = true, stability = user) { tm().simOperator }
    rows += field("cell.sim.mcc_mnc", s(R.string.cell_sim_mcc_mnc), "TelephonyManager.getSimOperator()", sensitive = true, stability = user) { cellPlmnText(tm().simOperator) }
    rows += field("cell.sim.country", s(R.string.cell_sim_country), "TelephonyManager.getSimCountryIso()", sensitive = true, stability = user) { tm().simCountryIso }
    rows += field("cell.sim.state", s(R.string.cell_sim_state), "TelephonyManager.getSimState()", stability = user) {
        tm().simState.let { "${cellSimStateName(it)} ($it)" }
    }
    // One row per slot the modems can drive. getSimState(int) takes a slot index, not a subscription id.
    for (slot in 0 until runCatching { cellSlotCount(tm()) }.getOrDefault(1)) {
        rows += field("cell.sim.state.slot$slot", s(R.string.cell_row, s(R.string.cell_sim_state), s(R.string.cell_slot, slot)),
            "TelephonyManager.getSimState($slot)", stability = user, minSdk = 26) {
            tm().getSimState(slot).let { "${cellSimStateName(it)} ($it)" }
        }
    }
    rows += field("cell.phone.type", s(R.string.cell_phone_type), "TelephonyManager.getPhoneType()", stability = Stability.PERMANENT_HARDWARE) {
        tm().phoneType.let { "${cellPhoneTypeName(it)} ($it)" }
    }
    rows += field("cell.modem.active_count", s(R.string.cell_modem_active), "TelephonyManager.getActiveModemCount()", stability = user, minSdk = 30) {
        tm().activeModemCount
    }
    rows += field("cell.modem.supported_count", s(R.string.cell_modem_supported), "TelephonyManager.getSupportedModemCount()", stability = Stability.PERMANENT_HARDWARE, minSdk = 30) {
        tm().supportedModemCount
    }

    // Data connection of the default data subscription.
    rows += field("cell.data.state", s(R.string.cell_data_state), "TelephonyManager.getDataState()", sensitive = true) {
        tm().dataState.let { "${cellDataStateName(it)} ($it)" }
    }
    rows += field("cell.data.activity", s(R.string.cell_data_activity), "TelephonyManager.getDataActivity()", sensitive = true) {
        tm().dataActivity.let { "${cellDataActivityName(it)} ($it)" }
    }

    // What the hardware and the carrier allow. isSmsCapable and isVoiceCapable are deprecated but still work.
    rows += field("cell.capable.sms", s(R.string.cell_sms_capable), "TelephonyManager.isSmsCapable()", stability = Stability.PERMANENT_HARDWARE) { tm().isSmsCapable }
    rows += field("cell.capable.voice", s(R.string.cell_voice_capable), "TelephonyManager.isVoiceCapable()", stability = Stability.PERMANENT_HARDWARE) { tm().isVoiceCapable }
    rows += field("cell.capable.voice_device", s(R.string.cell_device_voice_capable), "TelephonyManager.isDeviceVoiceCapable()", stability = Stability.PERMANENT_HARDWARE, minSdk = 35) { tm().isDeviceVoiceCapable }
    rows += field("cell.capable.data", s(R.string.cell_data_capable), "TelephonyManager.isDataCapable()", stability = Stability.PERMANENT_HARDWARE, minSdk = 31) { tm().isDataCapable }
    rows += field("cell.capable.concurrent_voice_data", s(R.string.cell_concurrent), "TelephonyManager.isConcurrentVoiceAndDataSupported()", stability = Stability.PERMANENT_HARDWARE, minSdk = 26) {
        tm().isConcurrentVoiceAndDataSupported
    }
    rows += field("cell.capable.world_phone", s(R.string.cell_world_phone), "TelephonyManager.isWorldPhone()", stability = Stability.PERMANENT_HARDWARE, minSdk = 26) { tm().isWorldPhone }
    rows += field("cell.capable.tty", s(R.string.cell_tty), "TelephonyManager.isTtyModeSupported()", stability = Stability.PERMANENT_HARDWARE) { tm().isTtyModeSupported }
    rows += field("cell.capable.hac", s(R.string.cell_hac), "TelephonyManager.isHearingAidCompatibilitySupported()", stability = Stability.PERMANENT_HARDWARE) { tm().isHearingAidCompatibilitySupported }
    rows += field("cell.capable.rtt", s(R.string.cell_rtt), "TelephonyManager.isRttSupported()", stability = Stability.PERMANENT_HARDWARE, minSdk = 29) { tm().isRttSupported }

    // Carrier identity. The carrier id is a number from a public table (AOSP carrier_list.textpb); the SIM's id
    // and the specific id differ for virtual operators that run on another carrier's network.
    rows += field("cell.carrier.sim_id", s(R.string.cell_carrier_id), "TelephonyManager.getSimCarrierId()", sensitive = true, stability = user, minSdk = 28) { tm().simCarrierId }
    rows += field("cell.carrier.sim_name", s(R.string.cell_carrier_name), "TelephonyManager.getSimCarrierIdName()", sensitive = true, stability = user, minSdk = 28) { tm().simCarrierIdName }
    rows += field("cell.carrier.specific_id", s(R.string.cell_carrier_specific_id), "TelephonyManager.getSimSpecificCarrierId()", sensitive = true, stability = user, minSdk = 29) { tm().simSpecificCarrierId }
    rows += field("cell.carrier.specific_name", s(R.string.cell_carrier_specific_name), "TelephonyManager.getSimSpecificCarrierIdName()", sensitive = true, stability = user, minSdk = 29) { tm().simSpecificCarrierIdName }
    rows += field("cell.carrier.id_from_mccmnc", s(R.string.cell_carrier_from_plmn), "TelephonyManager.getCarrierIdFromSimMccMnc()", sensitive = true, stability = user, minSdk = 29) { tm().carrierIdFromSimMccMnc }

    // The MMS user agent and profile URL name the phone model and often its firmware, and need no permission.
    rows += field("cell.mms.user_agent", s(R.string.cell_mms_ua), "TelephonyManager.getMmsUserAgent()", stability = Stability.PERMANENT_HARDWARE) { tm().mmsUserAgent }
    rows += field("cell.mms.uaprof_url", s(R.string.cell_mms_uaprof), "TelephonyManager.getMmsUAProfUrl()", stability = Stability.PERMANENT_HARDWARE) { tm().mmsUAProfUrl }

    // The mobile data switches. The reference accepts the normal ACCESS_NETWORK_STATE (and READ_BASIC_PHONE_STATE,
    // or READ_PHONE_STATE before API 33). The reason constants are 0 user, 1 policy, 2 carrier, 3 thermal.
    rows += field("cell.data.enabled", s(R.string.cell_data_enabled), "TelephonyManager.isDataEnabled()", access = cellAccessNetworkState, stability = user, sensitive = true, minSdk = 26) { tm().isDataEnabled }
    rows += field("cell.data.roaming_enabled", s(R.string.cell_data_roaming), "TelephonyManager.isDataRoamingEnabled()", access = cellAccessNetworkState, stability = user, sensitive = true, minSdk = 29) { tm().isDataRoamingEnabled }
    rows += field("cell.data.connection_allowed", s(R.string.cell_data_allowed), "TelephonyManager.isDataConnectionAllowed()", access = cellAccessNetworkState, stability = user, minSdk = 31) { tm().isDataConnectionAllowed }
    for ((reason, name) in listOf(0 to "user", 1 to "policy", 2 to "carrier", 3 to "thermal")) {
        rows += field("cell.data.enabled_for.$name", s(R.string.cell_row, s(R.string.cell_data_enabled_for), name),
            "TelephonyManager.isDataEnabledForReason($reason)", access = cellAccessNetworkState, stability = user, minSdk = 31) {
            tm().isDataEnabledForReason(reason)
        }
    }

    rows += field("cell.explanation.switches", s(R.string.cell_explain_switches_label), "TelephonyManager.isDataEnabled()") { s(R.string.explain_cell_switches) }

    rows += cellEmergencyFacts(context)
    rows += cellSubscriptionDefaults(context)
    rows += cellEuiccFields(context)
    return rows
}

/**
 * Emergency-number facts that need no permission. isEmergencyNumber(String) (API 29) has no permission in the
 * reference. The full list, getEmergencyNumberList(), needs READ_PHONE_STATE and is in the permission group.
 */
private fun cellEmergencyFacts(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    return listOf("112", "911", "999", "000").map { number ->
        field("cell.emergency.is_number.$number", s(R.string.cell_row, s(R.string.cell_is_emergency), number),
            "TelephonyManager.isEmergencyNumber(\"$number\")", minSdk = 29) {
            cellTm(context).isEmergencyNumber(number)
        }
    }
}

/**
 * The subscription ids. The default-id getters carry no permission in the reference. The Android 11 page calls
 * a subscription id stable for a SIM until a factory reset, and offers it as the replacement for the ICCID, so
 * it is an identifier.
 */
private fun cellSubscriptionDefaults(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val sm = { context.getSystemService(SubscriptionManager::class.java) ?: error(s(R.string.cell_no_subscription_manager)) }
    val stab = Stability.UNTIL_FACTORY_RESET
    return listOf(
        field("cell.sub.default", s(R.string.cell_sub_default), "SubscriptionManager.getDefaultSubscriptionId()", stability = stab, sensitive = true, minSdk = 26) { SubscriptionManager.getDefaultSubscriptionId() },
        field("cell.sub.default_data", s(R.string.cell_sub_data), "SubscriptionManager.getDefaultDataSubscriptionId()", stability = stab, sensitive = true, minSdk = 26) { SubscriptionManager.getDefaultDataSubscriptionId() },
        field("cell.sub.default_voice", s(R.string.cell_sub_voice), "SubscriptionManager.getDefaultVoiceSubscriptionId()", stability = stab, sensitive = true, minSdk = 26) { SubscriptionManager.getDefaultVoiceSubscriptionId() },
        field("cell.sub.default_sms", s(R.string.cell_sub_sms), "SubscriptionManager.getDefaultSmsSubscriptionId()", stability = stab, sensitive = true, minSdk = 26) { SubscriptionManager.getDefaultSmsSubscriptionId() },
        field("cell.sub.active_data", s(R.string.cell_sub_active_data), "SubscriptionManager.getActiveDataSubscriptionId()", stability = stab, sensitive = true, minSdk = 30) { SubscriptionManager.getActiveDataSubscriptionId() },
        field("cell.sub.max_active", s(R.string.cell_sub_max), "SubscriptionManager.getActiveSubscriptionInfoCountMax()", stability = Stability.PERMANENT_HARDWARE) { sm().activeSubscriptionInfoCountMax },
        field("cell.sub.telephony_id", s(R.string.cell_sub_telephony), "TelephonyManager.getSubscriptionId()", stability = stab, sensitive = true, minSdk = 30) { cellTm(context).subscriptionId },
    )
}

/** EuiccManager.isEnabled() and the eUICC operating system version, which need no permission. The EID is in the identifiers tab. */
private fun cellEuiccFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    @RequiresApi(28)
    fun euicc() = context.getSystemService(EuiccManager::class.java) ?: error(s(R.string.cell_no_euicc_manager))
    return listOf(
        field("cell.euicc.enabled", s(R.string.cell_euicc_enabled), "EuiccManager.isEnabled()", stability = Stability.PERMANENT_HARDWARE, minSdk = 28) { euicc().isEnabled },
        field("cell.euicc.os_version", s(R.string.cell_euicc_os), "EuiccManager.getEuiccInfo().getOsVersion()", stability = Stability.PERMANENT_HARDWARE, minSdk = 28) {
            euicc().euiccInfo?.osVersion ?: FieldValue.Unavailable(s(R.string.cell_euicc_none))
        },
    )
}
