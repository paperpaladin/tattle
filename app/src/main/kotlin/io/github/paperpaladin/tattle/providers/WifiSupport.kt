// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.telephony.SubscriptionManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

@SuppressLint("InlinedApi")
private val wifiStandards = listOf(
    Triple("legacy", R.string.wifi_std_legacy, ScanResult.WIFI_STANDARD_LEGACY),
    Triple("11n", R.string.wifi_std_11n, ScanResult.WIFI_STANDARD_11N),
    Triple("11ac", R.string.wifi_std_11ac, ScanResult.WIFI_STANDARD_11AC),
    Triple("11ax", R.string.wifi_std_11ax, ScanResult.WIFI_STANDARD_11AX),
    Triple("11ad", R.string.wifi_std_11ad, ScanResult.WIFI_STANDARD_11AD),
    Triple("11be", R.string.wifi_std_11be, ScanResult.WIFI_STANDARD_11BE),
)

/**
 * What the Wi-Fi chip and driver support. Every one is a hardware or firmware capability, so it is permanent for
 * a device model; as a set they narrow the model down (explain_wifi_capabilities). Each is gated by the API
 * level that added it in api-versions.xml (SDK 37.2), which differs from the spec where it lists none.
 * Differences from the spec: isDeviceToApRttSupported() is deprecated in API 29 in favour of the
 * FEATURE_WIFI_RTT system feature, and is read as well; isScanAlwaysAvailable() is deprecated in API 29 (the
 * "Wi-Fi scanning" setting is now only a user setting); the spec's "low-latency mode feature" has no public
 * getter, so it is tried by name and shows the refusal.
 */
internal fun wifiSupportFields(context: Context, wm: WifiManager): List<Field> {
    fun s(id: Int) = context.getString(id)
    val g = NetRows(context, "wifi.support", access = Access.NormalPermission(WIFI_STATE))
    val perm = Stability.PERMANENT_HARDWARE
    val rows = mutableListOf<Field>()
    rows += g.row("explain", R.string.wifi_support_explain_label, "WifiManager.is...Supported()", access = Access.None) { s(R.string.explain_wifi_capabilities) }

    // Bands
    rows += g.row("band_24", R.string.wifi_band_24, "WifiManager.is24GHzBandSupported()", minSdk = 31, stability = perm) { wm.is24GHzBandSupported }
    rows += g.row("band_5", R.string.wifi_band_5, "WifiManager.is5GHzBandSupported()", stability = perm) { wm.is5GHzBandSupported }
    rows += g.row("band_6", R.string.wifi_band_6, "WifiManager.is6GHzBandSupported()", minSdk = 30, stability = perm) { wm.is6GHzBandSupported }
    rows += g.row("band_60", R.string.wifi_band_60, "WifiManager.is60GHzBandSupported()", minSdk = 31, stability = perm) { wm.is60GHzBandSupported }
    // Standards
    for ((key, label, standard) in wifiStandards) {
        rows += g.row("standard_$key", label, "WifiManager.isWifiStandardSupported(int)", minSdk = 30, stability = perm) { wm.isWifiStandardSupported(standard) }
    }
    // Security and authentication
    rows += g.row("wpa3_sae", R.string.wifi_sup_wpa3_sae, "WifiManager.isWpa3SaeSupported()", minSdk = 29, stability = perm) { wm.isWpa3SaeSupported }
    rows += g.row("wpa3_sae_h2e", R.string.wifi_sup_sae_h2e, "WifiManager.isWpa3SaeH2eSupported()", minSdk = 31, stability = perm) { wm.isWpa3SaeH2eSupported }
    rows += g.row("wpa3_sae_pk", R.string.wifi_sup_sae_pk, "WifiManager.isWpa3SaePublicKeySupported()", minSdk = 31, stability = perm) { wm.isWpa3SaePublicKeySupported }
    rows += g.row("wpa3_suite_b", R.string.wifi_sup_suite_b, "WifiManager.isWpa3SuiteBSupported()", minSdk = 29, stability = perm) { wm.isWpa3SuiteBSupported }
    rows += g.row("owe", R.string.wifi_sup_owe, "WifiManager.isEnhancedOpenSupported()", minSdk = 29, stability = perm) { wm.isEnhancedOpenSupported }
    rows += g.row("wapi", R.string.wifi_sup_wapi, "WifiManager.isWapiSupported()", minSdk = 30, stability = perm) { wm.isWapiSupported }
    rows += g.row("wep", R.string.wifi_sup_wep, "WifiManager.isWepSupported()", minSdk = 35, stability = perm) { wm.isWepSupported }
    rows += g.row("wpa_personal", R.string.wifi_sup_wpa_personal, "WifiManager.isWpaPersonalSupported()", minSdk = 35, stability = perm) { wm.isWpaPersonalSupported }
    rows += g.row("tls_v13", R.string.wifi_sup_tls13, "WifiManager.isTlsV13Supported()", minSdk = 34, stability = perm) { wm.isTlsV13Supported }
    rows += g.row("tls_minimum_version", R.string.wifi_sup_tls_min, "WifiManager.isTlsMinimumVersionSupported()", minSdk = 34, stability = perm) { wm.isTlsMinimumVersionSupported }
    rows += g.row("trust_on_first_use", R.string.wifi_sup_tofu, "WifiManager.isTrustOnFirstUseSupported()", minSdk = 33, stability = perm) { wm.isTrustOnFirstUseSupported }
    rows += g.row("decorated_identity", R.string.wifi_sup_decorated, "WifiManager.isDecoratedIdentitySupported()", minSdk = 31, stability = perm) { wm.isDecoratedIdentitySupported }
    // Easy Connect (DPP)
    rows += g.row("easy_connect", R.string.wifi_sup_dpp, "WifiManager.isEasyConnectSupported()", minSdk = 29, stability = perm) { wm.isEasyConnectSupported }
    rows += g.row("easy_connect_responder", R.string.wifi_sup_dpp_responder, "WifiManager.isEasyConnectEnrolleeResponderModeSupported()", minSdk = 31, stability = perm) { wm.isEasyConnectEnrolleeResponderModeSupported }
    rows += g.row("easy_connect_akm", R.string.wifi_sup_dpp_akm, "WifiManager.isEasyConnectDppAkmSupported()", minSdk = 33, stability = perm) { wm.isEasyConnectDppAkmSupported }
    // Peer to peer, ranging and power
    rows += g.row("p2p", R.string.wifi_sup_p2p, "WifiManager.isP2pSupported()", stability = perm) { wm.isP2pSupported }
    rows += g.row("tdls", R.string.wifi_sup_tdls, "WifiManager.isTdlsSupported()", stability = perm) { wm.isTdlsSupported }
    rows += g.row("rtt_device_to_ap", R.string.wifi_sup_rtt, "WifiManager.isDeviceToApRttSupported() (deprecated in API 29)", stability = perm) {
        @Suppress("DEPRECATION")
        wm.isDeviceToApRttSupported
    }
    rows += g.row("enhanced_power_reporting", R.string.wifi_sup_power_reporting, "WifiManager.isEnhancedPowerReportingSupported()", stability = perm) { wm.isEnhancedPowerReportingSupported }
    rows += g.row("preferred_network_offload", R.string.wifi_sup_pno, "WifiManager.isPreferredNetworkOffloadSupported()", stability = perm) { wm.isPreferredNetworkOffloadSupported }
    rows += g.row("d2d_without_infra", R.string.wifi_sup_d2d, "WifiManager.isD2dSupportedWhenInfraStaDisabled()", minSdk = 35, stability = perm) { wm.isD2dSupportedWhenInfraStaDisabled }
    rows += g.row("aggressive_roaming", R.string.wifi_sup_roaming, "WifiManager.isAggressiveRoamingModeSupported()", minSdk = 35, stability = perm) { wm.isAggressiveRoamingModeSupported }
    // Concurrency
    rows += g.row("sta_ap_concurrency", R.string.wifi_sup_sta_ap, "WifiManager.isStaApConcurrencySupported()", minSdk = 30, stability = perm) { wm.isStaApConcurrencySupported }
    rows += g.row("bridged_ap", R.string.wifi_sup_bridged_ap, "WifiManager.isBridgedApConcurrencySupported()", minSdk = 31, stability = perm) { wm.isBridgedApConcurrencySupported }
    rows += g.row("sta_bridged_ap", R.string.wifi_sup_sta_bridged_ap, "WifiManager.isStaBridgedApConcurrencySupported()", minSdk = 31, stability = perm) { wm.isStaBridgedApConcurrencySupported }
    rows += g.row("sta_local_only", R.string.wifi_sup_sta_local_only, "WifiManager.isStaConcurrencyForLocalOnlyConnectionsSupported()", minSdk = 31, stability = perm) { wm.isStaConcurrencyForLocalOnlyConnectionsSupported }
    rows += g.row("multi_internet", R.string.wifi_sup_multi_internet, "WifiManager.isStaConcurrencyForMultiInternetSupported()", minSdk = 33, stability = perm) { wm.isStaConcurrencyForMultiInternetSupported }
    rows += g.row("multi_internet_mode", R.string.wifi_sup_multi_internet_mode, "WifiManager.getStaConcurrencyForMultiInternetMode()", minSdk = 33, stability = Stability.USER_CHANGEABLE) {
        wifiMultiInternetModeName(wm.staConcurrencyForMultiInternetMode)
    }
    rows += g.row("make_before_break", R.string.wifi_sup_mbb, "WifiManager.isMakeBeforeBreakWifiSwitchingSupported()", minSdk = 31, stability = perm) { wm.isMakeBeforeBreakWifiSwitchingSupported }
    rows += g.row("dual_band_simultaneous", R.string.wifi_sup_dbs, "WifiManager.isDualBandSimultaneousSupported()", minSdk = 34, stability = perm) { wm.isDualBandSimultaneousSupported }
    rows += g.row("tid_to_link_mapping", R.string.wifi_sup_ttlm, "WifiManager.isTidToLinkMappingNegotiationSupported()", minSdk = 34, stability = perm) { wm.isTidToLinkMappingNegotiationSupported }
    // Passpoint, display and the rest
    rows += g.row("passpoint_terms", R.string.wifi_sup_passpoint_tc, "WifiManager.isPasspointTermsAndConditionsSupported()", minSdk = 31, stability = perm) { wm.isPasspointTermsAndConditionsSupported }
    rows += g.row("display_r2", R.string.wifi_sup_display_r2, "WifiManager.isWifiDisplayR2Supported()", minSdk = 31, stability = perm) { wm.isWifiDisplayR2Supported }
    // isLowLatencyModeSupported() is not in the public SDK; the method is tried by name.
    rows += g.row("low_latency_mode", R.string.wifi_sup_low_latency, "WifiManager.isLowLatencyModeSupported() (not public)", stability = perm) {
        WifiManager::class.java.getMethod("isLowLatencyModeSupported").invoke(wm)
    }
    return rows
}

/** User settings and limits the same service reports, and the Wi-Fi system features. */
internal fun wifiSettingFields(context: Context, wm: WifiManager): List<Field> {
    val g = NetRows(context, "wifi.settings", access = Access.NormalPermission(WIFI_STATE))
    val user = Stability.USER_CHANGEABLE
    val pm = context.packageManager
    val rows = mutableListOf<Field>()
    rows += g.row("max_suggestions", R.string.wifi_max_suggestions, "WifiManager.getMaxNumberOfNetworkSuggestionsPerApp()", minSdk = 29, stability = Stability.PERMANENT_HARDWARE) {
        wm.maxNumberOfNetworkSuggestionsPerApp
    }
    rows += g.row("max_channels_per_request", R.string.wifi_max_channels, "WifiManager.getMaxNumberOfChannelsPerNetworkSpecifierRequest()", minSdk = 34, stability = Stability.PERMANENT_HARDWARE) {
        wm.maxNumberOfChannelsPerNetworkSpecifierRequest
    }
    rows += g.row("scan_always_available", R.string.wifi_scan_always, "WifiManager.isScanAlwaysAvailable() (deprecated in API 29)", stability = user) {
        @Suppress("DEPRECATION")
        wm.isScanAlwaysAvailable
    }
    rows += g.row("scan_throttle", R.string.wifi_scan_throttle, "WifiManager.isScanThrottleEnabled()", minSdk = 30, stability = user) { wm.isScanThrottleEnabled }
    rows += g.row("auto_wakeup", R.string.wifi_auto_wakeup, "WifiManager.isAutoWakeupEnabled()", minSdk = 30, stability = user) { wm.isAutoWakeupEnabled }
    rows += g.row("passpoint_enabled", R.string.wifi_passpoint_enabled, "WifiManager.isWifiPasspointEnabled()", minSdk = 33, stability = user) { wm.isWifiPasspointEnabled }
    // The subscription id is the default one, or -1 when the device has none.
    rows += g.row("carrier_offload_unmerged", R.string.wifi_carrier_offload, "WifiManager.isCarrierNetworkOffloadEnabled(int, boolean)", minSdk = 31, stability = user) {
        wm.isCarrierNetworkOffloadEnabled(SubscriptionManager.getDefaultSubscriptionId(), false)
    }
    rows += g.row("carrier_offload_merged", R.string.wifi_carrier_offload_merged, "WifiManager.isCarrierNetworkOffloadEnabled(int, boolean)", minSdk = 31, stability = user) {
        wm.isCarrierNetworkOffloadEnabled(SubscriptionManager.getDefaultSubscriptionId(), true)
    }
    // WifiManager.getCountryCode() is a system API. Documentation: it needs fine location. Tried by name.
    rows += g.row("country_code", R.string.wifi_country_code, "WifiManager.getCountryCode() (not public)", minSdk = 30, access = Access.RuntimePermission(FINE_LOCATION), stability = user) {
        g.gated(FINE_LOCATION) { WifiManager::class.java.getMethod("getCountryCode").invoke(wm) ?: FieldValue.Unavailable(context.getString(R.string.net_none)) }
    }
    // System features
    rows += g.row("feature_wifi", R.string.wifi_feature_wifi, "PackageManager.hasSystemFeature(FEATURE_WIFI)", access = Access.None, stability = Stability.PERMANENT_HARDWARE) { pm.hasSystemFeature("android.hardware.wifi") }
    rows += g.row("feature_direct", R.string.wifi_feature_direct, "PackageManager.hasSystemFeature(FEATURE_WIFI_DIRECT)", access = Access.None, stability = Stability.PERMANENT_HARDWARE) { pm.hasSystemFeature("android.hardware.wifi.direct") }
    rows += g.row("feature_aware", R.string.wifi_feature_aware, "PackageManager.hasSystemFeature(FEATURE_WIFI_AWARE)", access = Access.None, stability = Stability.PERMANENT_HARDWARE) { pm.hasSystemFeature("android.hardware.wifi.aware") }
    rows += g.row("feature_rtt", R.string.wifi_feature_rtt, "PackageManager.hasSystemFeature(FEATURE_WIFI_RTT)", access = Access.None, stability = Stability.PERMANENT_HARDWARE) { pm.hasSystemFeature("android.hardware.wifi.rtt") }
    rows += g.row("feature_passpoint", R.string.wifi_feature_passpoint, "PackageManager.hasSystemFeature(FEATURE_WIFI_PASSPOINT)", access = Access.None, stability = Stability.PERMANENT_HARDWARE) { pm.hasSystemFeature("android.hardware.wifi.passpoint") }
    return rows
}
