// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.location.LocationManager
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

/**
 * WifiManager state and the connection as the app sees it. ACCESS_WIFI_STATE is a normal permission.
 *
 * getConnectionInfo() is deprecated in API 31. For an app targeting 31 or later (this app targets 37) it
 * returns the WifiInfo of one network only, and the documented route is NetworkCapabilities.getTransportInfo()
 * (the net.<n>.wifi.transport_info rows). It is still read here because it still answers.
 *
 * SSID and BSSID: ACCESS_FINE_LOCATION and location services switched on are both needed on Android 10 and
 * later (coarse location was enough on 8.x and 9, and still is for an app targeting 28 or lower, which this app
 * is not). Without them the SSID reads "<unknown ssid>" and the BSSID "02:00:00:00:00:00". Each is shown twice:
 * as this app receives it now, and as a "Grant to reveal" row that returns the same call once fine location is
 * granted, so the two can be compared. The permission check is per call, the redaction is done by the system.
 */
/** A zero address, which these IPv4-only calls give when there is none, shown as none instead of 0.0.0.0. */
private fun ipv4(context: Context, value: Int): Any =
    if (value == 0) FieldValue.Unavailable(context.getString(R.string.wifi_no_ipv4)) else netIpv4(value)

internal fun wifiConnectionFields(context: Context, wm: WifiManager): List<Field> {
    fun s(id: Int) = context.getString(id)
    val g = NetRows(context, "wifi", access = Access.NormalPermission(WIFI_STATE))
    val c = NetRows(context, "wifi.connection", access = Access.NormalPermission(WIFI_STATE))
    val fine = Access.RuntimePermission(FINE_LOCATION)
    @Suppress("DEPRECATION")
    val infoResult = runCatching { wm.connectionInfo }
    fun info(): WifiInfo = infoResult.getOrThrow() ?: throw IllegalStateException(s(R.string.wifi_no_connection_info))
    // The value after the system has applied its redaction, with a note when the placeholder came back.
    fun revealed(value: String?, placeholder: Boolean): Any {
        val v = value ?: return FieldValue.Unavailable(s(R.string.net_none))
        if (!placeholder) return v
        val locationOn = if (Build.VERSION.SDK_INT >= 28) {
            context.getSystemService(LocationManager::class.java)?.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            runCatching { Settings.Secure.getInt(context.contentResolver, Settings.Secure.LOCATION_MODE) != Settings.Secure.LOCATION_MODE_OFF }.getOrNull()
        }
        return if (locationOn == false) s(R.string.wifi_placeholder_location_off) else s(R.string.wifi_placeholder_not_connected)
    }

    val rows = mutableListOf<Field>()
    rows += g.row("explain", R.string.wifi_explain_label, "WifiManager.getConnectionInfo()", access = Access.None) { s(R.string.explain_wifi_ssid) }
    rows += g.row("enabled", R.string.wifi_enabled, "WifiManager.isWifiEnabled()", stability = Stability.USER_CHANGEABLE) { wm.isWifiEnabled }
    rows += g.row("state", R.string.wifi_state, "WifiManager.getWifiState()", stability = Stability.USER_CHANGEABLE) { wifiStateName(wm.wifiState) }

    rows += c.row("ssid", R.string.wifi_ssid, "WifiInfo.getSSID() (deprecated getConnectionInfo())", sensitive = true, stability = Stability.USER_CHANGEABLE) { info().ssid }
    rows += c.row("ssid_revealed", R.string.wifi_ssid_revealed, "WifiInfo.getSSID() with ACCESS_FINE_LOCATION", access = fine, sensitive = true, stability = Stability.USER_CHANGEABLE) {
        c.gated(FINE_LOCATION) { info().let { revealed(it.ssid, wifiIsRedacted(it.ssid, null)) } }
    }
    rows += c.row("bssid", R.string.wifi_bssid, "WifiInfo.getBSSID() (deprecated getConnectionInfo())", sensitive = true, stability = Stability.USER_CHANGEABLE) { info().bssid }
    rows += c.row("bssid_revealed", R.string.wifi_bssid_revealed, "WifiInfo.getBSSID() with ACCESS_FINE_LOCATION", access = fine, sensitive = true, stability = Stability.USER_CHANGEABLE) {
        c.gated(FINE_LOCATION) { info().let { revealed(it.bssid, wifiIsRedacted(null, it.bssid)) } }
    }
    rows += c.row("supplicant_state", R.string.wifi_supplicant, "WifiInfo.getSupplicantState()", stability = Stability.USER_CHANGEABLE) { info().supplicantState.toString() }
    rows += c.row("network_id", R.string.wifi_network_id, "WifiInfo.getNetworkId()") { info().networkId }
    rows += c.row("hidden_ssid", R.string.wifi_hidden_ssid, "WifiInfo.getHiddenSSID()") { info().hiddenSSID }
    rows += c.row("rssi", R.string.wifi_rssi, "WifiInfo.getRssi()", stability = Stability.USER_CHANGEABLE) {
        // -127 is INVALID_RSSI, returned when not connected.
        val v = info().rssi
        if (v <= -127) FieldValue.Unavailable(s(R.string.wifi_not_connected)) else FieldValue.Ok(v.toString(), "dBm")
    }
    rows += c.row("signal_level", R.string.wifi_level, "WifiManager.calculateSignalLevel(int)", minSdk = 30, stability = Stability.USER_CHANGEABLE) {
        val v = info().rssi
        if (v <= -127) FieldValue.Unavailable(s(R.string.wifi_not_connected)) else context.getString(R.string.wifi_level_value, wm.calculateSignalLevel(v), wm.maxSignalLevel)
    }
    rows += c.row("link_speed", R.string.wifi_link_speed, "WifiInfo.getLinkSpeed()", stability = Stability.USER_CHANGEABLE) {
        wifiSpeedOrNull(info().linkSpeed)?.let { FieldValue.Ok(it.toString(), "Mbit/s") } ?: FieldValue.Unavailable(s(R.string.wifi_not_connected))
    }
    rows += c.row("tx_link_speed", R.string.wifi_tx_speed, "WifiInfo.getTxLinkSpeedMbps()", minSdk = 29, stability = Stability.USER_CHANGEABLE) {
        wifiSpeedOrNull(info().txLinkSpeedMbps)?.let { FieldValue.Ok(it.toString(), "Mbit/s") } ?: FieldValue.Unavailable(s(R.string.wifi_unknown_speed))
    }
    rows += c.row("rx_link_speed", R.string.wifi_rx_speed, "WifiInfo.getRxLinkSpeedMbps()", minSdk = 29, stability = Stability.USER_CHANGEABLE) {
        wifiSpeedOrNull(info().rxLinkSpeedMbps)?.let { FieldValue.Ok(it.toString(), "Mbit/s") } ?: FieldValue.Unavailable(s(R.string.wifi_unknown_speed))
    }
    rows += c.row("max_tx_speed", R.string.wifi_max_tx_speed, "WifiInfo.getMaxSupportedTxLinkSpeedMbps()", minSdk = 30, stability = Stability.USER_CHANGEABLE) {
        wifiSpeedOrNull(info().maxSupportedTxLinkSpeedMbps)?.let { FieldValue.Ok(it.toString(), "Mbit/s") } ?: FieldValue.Unavailable(s(R.string.wifi_unknown_speed))
    }
    rows += c.row("max_rx_speed", R.string.wifi_max_rx_speed, "WifiInfo.getMaxSupportedRxLinkSpeedMbps()", minSdk = 30, stability = Stability.USER_CHANGEABLE) {
        wifiSpeedOrNull(info().maxSupportedRxLinkSpeedMbps)?.let { FieldValue.Ok(it.toString(), "Mbit/s") } ?: FieldValue.Unavailable(s(R.string.wifi_unknown_speed))
    }
    rows += c.row("frequency", R.string.wifi_frequency, "WifiInfo.getFrequency()", stability = Stability.USER_CHANGEABLE) {
        val f = info().frequency
        if (f <= 0) FieldValue.Unavailable(s(R.string.wifi_not_connected)) else FieldValue.Ok(f.toString(), "MHz")
    }
    rows += c.row("channel", R.string.wifi_channel, "WifiInfo.getFrequency(), worked out", stability = Stability.USER_CHANGEABLE) {
        val f = info().frequency
        wifiChannel(f)?.toString() ?: FieldValue.Unavailable(s(R.string.wifi_not_connected))
    }
    rows += c.row("band", R.string.wifi_band, "WifiInfo.getFrequency(), worked out", stability = Stability.USER_CHANGEABLE) {
        val f = info().frequency
        if (f <= 0) FieldValue.Unavailable(s(R.string.wifi_not_connected)) else wifiBandName(f)
    }
    // WifiInfo has no public channel width getter; the width of a network is on ScanResult (see wifi.scan.*).
    rows += c.row("channel_width", R.string.wifi_channel_width, "WifiInfo (no public getter)") {
        FieldValue.Unavailable(s(R.string.wifi_channel_width_reason))
    }
    rows += c.row("standard", R.string.wifi_standard, "WifiInfo.getWifiStandard()", minSdk = 30, stability = Stability.USER_CHANGEABLE) { wifiStandardName(info().wifiStandard) }
    rows += c.row("security_type", R.string.wifi_security, "WifiInfo.getCurrentSecurityType()", minSdk = 31, stability = Stability.USER_CHANGEABLE) { wifiSecurityName(info().currentSecurityType) }
    rows += c.row("restricted", R.string.wifi_restricted, "WifiInfo.isRestricted()", minSdk = 33) { info().isRestricted }
    rows += c.row("subscription_id", R.string.wifi_subscription, "WifiInfo.getSubscriptionId()", minSdk = 31, sensitive = true) { info().subscriptionId }
    rows += c.row("ip_address", R.string.wifi_ip, "WifiInfo.getIpAddress() (deprecated in API 31)", sensitive = true, stability = Stability.USER_CHANGEABLE) {
        @Suppress("DEPRECATION")
        ipv4(context, info().ipAddress)
    }
    rows += c.row("redactions", R.string.wifi_redactions, "WifiInfo.getApplicableRedactions()", minSdk = 31) { netRedactionNames(info().applicableRedactions) }

    // Wi-Fi 7 multi-link operation.
    rows += c.row("mlo_ap_mld_mac", R.string.wifi_mlo_mac, "WifiInfo.getApMldMacAddress()", minSdk = 33, sensitive = true, stability = Stability.USER_CHANGEABLE) {
        info().apMldMacAddress?.toString() ?: FieldValue.Unavailable(s(R.string.wifi_no_mlo))
    }
    rows += c.row("mlo_link_id", R.string.wifi_mlo_link_id, "WifiInfo.getApMloLinkId()", minSdk = 33) {
        info().apMloLinkId
    }
    rows += c.row("mlo_affiliated_links", R.string.wifi_mlo_affiliated, "WifiInfo.getAffiliatedMloLinks()", minSdk = 33) { info().affiliatedMloLinks.size }
    rows += c.row("mlo_associated_links", R.string.wifi_mlo_associated, "WifiInfo.getAssociatedMloLinks()", minSdk = 34) { info().associatedMloLinks.size }

    // Passpoint (Hotspot 2.0) identity of the current network.
    rows += c.row("passpoint_fqdn", R.string.wifi_pp_fqdn, "WifiInfo.getPasspointFqdn()", minSdk = 29, sensitive = true) {
        info().passpointFqdn ?: FieldValue.Unavailable(s(R.string.wifi_no_passpoint))
    }
    rows += c.row("passpoint_provider", R.string.wifi_pp_provider, "WifiInfo.getPasspointProviderFriendlyName()", minSdk = 29, sensitive = true) {
        info().passpointProviderFriendlyName ?: FieldValue.Unavailable(s(R.string.wifi_no_passpoint))
    }
    rows += c.row("passpoint_unique_id", R.string.wifi_pp_unique_id, "WifiInfo.getPasspointUniqueId()", minSdk = 35, sensitive = true) {
        info().passpointUniqueId ?: FieldValue.Unavailable(s(R.string.wifi_no_passpoint))
    }
    return rows
}

/** DhcpInfo from WifiManager.getDhcpInfo(): deprecated in API 31, IPv4 only, zero when not connected. */
internal fun wifiDhcpFields(context: Context, wm: WifiManager): List<Field> {
    val d = NetRows(context, "wifi.dhcp", access = Access.NormalPermission(WIFI_STATE))
    @Suppress("DEPRECATION")
    val result = runCatching { wm.dhcpInfo }
    val src = "WifiManager.getDhcpInfo() (deprecated in API 31)"
    fun info() = result.getOrThrow() ?: throw IllegalStateException(context.getString(R.string.wifi_no_dhcp))
    val rows = mutableListOf<Field>()
    rows += d.row("ip", R.string.wifi_dhcp_ip, src, sensitive = true, stability = Stability.USER_CHANGEABLE) { ipv4(context, info().ipAddress) }
    rows += d.row("gateway", R.string.wifi_dhcp_gateway, src, sensitive = true, stability = Stability.USER_CHANGEABLE) { ipv4(context, info().gateway) }
    rows += d.row("netmask", R.string.wifi_dhcp_netmask, src, sensitive = true, stability = Stability.USER_CHANGEABLE) { ipv4(context, info().netmask) }
    rows += d.row("dns1", R.string.wifi_dhcp_dns1, src, sensitive = true, stability = Stability.USER_CHANGEABLE) { ipv4(context, info().dns1) }
    rows += d.row("dns2", R.string.wifi_dhcp_dns2, src, sensitive = true, stability = Stability.USER_CHANGEABLE) { ipv4(context, info().dns2) }
    rows += d.row("server", R.string.wifi_dhcp_server, src, sensitive = true, stability = Stability.USER_CHANGEABLE) { ipv4(context, info().serverAddress) }
    rows += d.row("lease", R.string.wifi_dhcp_lease, src, stability = Stability.USER_CHANGEABLE) { info().leaseDuration.takeIf { it > 0 }?.let { FieldValue.Ok(it.toString(), "s") } ?: FieldValue.Unavailable(context.getString(R.string.wifi_no_ipv4)) }
    return rows
}
