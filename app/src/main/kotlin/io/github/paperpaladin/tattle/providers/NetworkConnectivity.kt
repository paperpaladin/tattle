// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.ProxyInfo
import android.net.Uri
import android.net.wifi.WifiInfo
import android.os.Build
import androidx.annotation.RequiresApi
import android.provider.Settings
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Absent
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.net.Inet6Address

private const val CM_ALL = "ConnectivityManager.getAllNetworks() (deprecated in API 31)"

/** The active network and every network the system lists, then the device-wide connectivity switches. */
internal fun netConnectivityFields(context: Context): List<Field> {
    val cm = context.getSystemService(ConnectivityManager::class.java)
        ?: return listOf(
            field("net.manager", context.getString(R.string.net_manager), "Context.getSystemService(ConnectivityManager.class)") {
                FieldValue.Unavailable(context.getString(R.string.net_no_manager))
            },
        )
    return netExplainRows(context) + netNetworkGroups(context, cm) + netGlobalRows(context, cm)
}

private fun netExplainRows(context: Context): List<Field> {
    val g = NetRows(context, "net.explain", access = Access.None)
    return listOf(
        g.row("addresses", R.string.net_explain_addresses_label, "LinkProperties") { context.getString(R.string.explain_net_addresses) },
        g.row("vpn", R.string.net_explain_vpn_label, "NetworkCapabilities.hasTransport(TRANSPORT_VPN)") { context.getString(R.string.explain_net_vpn) },
        g.row("bandwidth", R.string.net_explain_bandwidth_label, "NetworkCapabilities.getLinkDownstreamBandwidthKbps()") { context.getString(R.string.explain_net_bandwidth) },
    )
}

private fun netNetworkGroups(context: Context, cm: ConnectivityManager): List<Field> {
    val g = NetRows(context, "net.networks")
    if (!netGranted(context, NET_STATE)) {
        return listOf(g.row("list", R.string.net_networks_list, CM_ALL) { FieldValue.NeedsPermission(NET_STATE) })
    }
    val active = try { cm.activeNetwork } catch (_: Throwable) { null }
    val all = try {
        @Suppress("DEPRECATION")
        cm.allNetworks.toList()
    } catch (t: Throwable) {
        return listOf(g.row("list", R.string.net_networks_list, CM_ALL) { throw t })
    }
    val ordered = listOfNotNull(active) + all.filter { it != active }
    val rows = mutableListOf<Field>()
    rows += g.row("count", R.string.net_networks_count, CM_ALL) { ordered.size }
    rows += g.row("active", R.string.net_networks_active, "ConnectivityManager.getActiveNetwork()") {
        active?.let { "network $it" } ?: FieldValue.Unavailable(context.getString(R.string.net_no_active))
    }
    rows += g.row("deprecation", R.string.net_networks_deprecation, CM_ALL, access = Access.None) {
        context.getString(R.string.explain_net_deprecated)
    }
    ordered.forEachIndexed { index, network -> rows += netOneNetwork(context, cm, network, index, network == active) }
    return rows
}

private fun netOwnerText(context: Context, uid: Int): String {
    val names = context.packageManager.getPackagesForUid(uid)?.joinToString(", ")
    return if (names == null) "$uid" else "$uid ($names)"
}

private fun netProxyText(context: Context, proxy: ProxyInfo?): Any =
    if (proxy == null) FieldValue.Unavailable(context.getString(R.string.na_none))
    else if (proxy.pacFileUrl != Uri.EMPTY) "PAC ${proxy.pacFileUrl}" else "${proxy.host}:${proxy.port}"

/** Capabilities, transport info and link properties of one network. */
private fun netOneNetwork(context: Context, cm: ConnectivityManager, n: Network, index: Int, isActive: Boolean): List<Field> {
    fun s(id: Int) = context.getString(id)
    val capsResult = runCatching { cm.getNetworkCapabilities(n) }
    val lpResult = runCatching { cm.getLinkProperties(n) }
    val sdk = Build.VERSION.SDK_INT
    val transports = capsResult.getOrNull()?.let { c -> netTransportNames({ c.hasTransport(it) }, sdk) }.orEmpty()
    val slug = netSlug(transports)
    val g = NetRows(context, "net.$index.$slug", tag = "#$index $slug")
    val gone = s(R.string.net_network_gone)
    val rows = mutableListOf<Field>()
    // Both lookups return null once the network has disappeared between the list and the read.
    fun caps(): NetworkCapabilities = capsResult.getOrThrow() ?: throw Absent(gone)
    fun lp() = lpResult.getOrThrow() ?: throw Absent(gone)

    rows += g.row("handle", R.string.net_handle, "Network.getNetworkHandle()", stability = Stability.PER_BOOT) {
        "${n.networkHandle} (${if (isActive) s(R.string.net_is_active) else s(R.string.net_not_active)})"
    }
    rows += g.row("transports", R.string.net_transports, "NetworkCapabilities.hasTransport()", stability = Stability.USER_CHANGEABLE) {
        transports.ifEmpty { listOf(s(R.string.net_none_listed)) }.joinToString(", ")
    }
    rows += g.row("capabilities", R.string.net_capabilities, "NetworkCapabilities.hasCapability()", stability = Stability.USER_CHANGEABLE) {
        val c = caps()
        netPresentCapabilities({ c.hasCapability(it) }, sdk).ifEmpty { listOf(s(R.string.net_none_listed)) }.joinToString(", ")
    }
    rows += g.row("capabilities_absent", R.string.net_capabilities_absent, "NetworkCapabilities.hasCapability()") {
        val c = caps()
        netAbsentCapabilities({ c.hasCapability(it) }, sdk).joinToString(", ")
    }
    rows += g.row("capabilities_all", R.string.net_capabilities_all, "NetworkCapabilities.getCapabilities()", minSdk = 31) {
        caps().capabilities.sorted().joinToString(", ") { netCapabilityName(it) }
    }
    rows += g.row("down_kbps", R.string.net_down_kbps, "NetworkCapabilities.getLinkDownstreamBandwidthKbps()", stability = Stability.USER_CHANGEABLE) {
        kbps(context, caps().linkDownstreamBandwidthKbps)
    }
    rows += g.row("up_kbps", R.string.net_up_kbps, "NetworkCapabilities.getLinkUpstreamBandwidthKbps()", stability = Stability.USER_CHANGEABLE) {
        kbps(context, caps().linkUpstreamBandwidthKbps)
    }
    rows += g.row("signal_strength", R.string.net_signal_strength, "NetworkCapabilities.getSignalStrength()", minSdk = 29) {
        val v = caps().signalStrength
        if (v == NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) FieldValue.Unavailable(s(R.string.net_unspecified)) else FieldValue.Ok(v.toString(), "dBm")
    }
    rows += g.row("specifier", R.string.net_specifier, "NetworkCapabilities.getNetworkSpecifier()", minSdk = 30, sensitive = true) {
        caps().networkSpecifier?.toString() ?: FieldValue.Unavailable(s(R.string.net_none))
    }
    rows += g.row("owner_uid", R.string.net_owner_uid, "NetworkCapabilities.getOwnerUid()", minSdk = 30, sensitive = true) {
        val uid = caps().ownerUid
        if (uid < 0) FieldValue.Unavailable(s(R.string.net_none)) else netOwnerText(context, uid)
    }
    rows += g.row("subscription_ids", R.string.net_subscription_ids, "NetworkCapabilities.getSubscriptionIds()", minSdk = 35, sensitive = true, stability = Stability.USER_CHANGEABLE) {
        caps().subscriptionIds.joinToString(", ").ifEmpty { FieldValue.Unavailable(s(R.string.net_none)) }
    }
    rows += g.row("enterprise_ids", R.string.net_enterprise_ids, "NetworkCapabilities.getEnterpriseIds()", minSdk = 33) {
        caps().enterpriseIds.joinToString(", ").ifEmpty { FieldValue.Unavailable(s(R.string.net_none)) }
    }
    rows += netTransportInfoRows(context, g, ::caps)
    rows += netLinkRows(context, g, ::lp)
    rows += g.row("multipath", R.string.net_multipath, "ConnectivityManager.getMultipathPreference(Network)") {
        netMultipathName(cm.getMultipathPreference(n))
    }
    return rows
}

/**
 * NetworkCapabilities.getTransportInfo() (29). On Android 12 and later a WifiInfo reached this way has its
 * SSID, BSSID and similar fields redacted unless the app holds the location permission and, for a callback,
 * registered with FLAG_INCLUDE_LOCATION_INFO. getApplicableRedactions() (31) reports what was removed. How
 * the redaction applies to a direct getNetworkCapabilities() call is not stated on the pages read: unverified.
 */
private fun netTransportInfoRows(context: Context, g: NetRows, caps: () -> NetworkCapabilities): List<Field> {
    fun s(id: Int) = context.getString(id)
    val noWifi = s(R.string.net_no_wifi_info)
    val rows = mutableListOf<Field>()
    rows += g.row("transport_info", R.string.net_transport_info, "NetworkCapabilities.getTransportInfo()", minSdk = 29) {
        caps().transportInfo?.javaClass?.name ?: FieldValue.Unavailable(s(R.string.net_none))
    }
    rows += g.row("transport_info.ssid", R.string.net_ti_ssid, "WifiInfo.getSSID()", minSdk = 29, sensitive = true) { netWifiInfo(caps(), noWifi).ssid }
    rows += g.row("transport_info.bssid", R.string.net_ti_bssid, "WifiInfo.getBSSID()", minSdk = 29, sensitive = true) { macOrStandIn(context, netWifiInfo(caps(), noWifi).bssid) }
    rows += g.row("transport_info.rssi", R.string.net_ti_rssi, "WifiInfo.getRssi()", minSdk = 29) {
        // -127 is INVALID_RSSI.
        netWifiInfo(caps(), noWifi).rssi.let { if (it <= -127) FieldValue.Unavailable(context.getString(R.string.wifi_not_connected)) else FieldValue.Ok(it.toString(), "dBm") }
    }
    rows += g.row("transport_info.redactions", R.string.net_ti_redactions, "WifiInfo.getApplicableRedactions()", minSdk = 31) {
        netRedactionNames(netWifiInfo(caps(), noWifi).applicableRedactions)
    }
    // VpnTransportInfo is not in the public SDK, so its getters are tried by name and a refusal is shown as it is.
    val notVpn = s(R.string.net_not_vpn)
    val none = s(R.string.net_none)
    rows += g.row("transport_info.vpn_type", R.string.net_ti_vpn_type, "VpnTransportInfo.getType()", minSdk = 31, sensitive = true) { netVpnInfo(caps(), "getType", notVpn, none) }
    rows += g.row("transport_info.vpn_session", R.string.net_ti_vpn_session, "VpnTransportInfo.getSessionId()", minSdk = 31, sensitive = true) { netVpnInfo(caps(), "getSessionId", notVpn, none) }
    return rows
}

/** 0 means the network gave no estimate, common on VPNs and Ethernet. */
private fun kbps(context: Context, value: Int): Any =
    if (value <= 0) FieldValue.Unavailable(context.getString(R.string.net_bandwidth_none)) else FieldValue.Ok(value.toString(), "kbit/s")

@RequiresApi(Build.VERSION_CODES.Q)
private fun netWifiInfo(caps: NetworkCapabilities, message: String): WifiInfo =
    caps.transportInfo as? WifiInfo ?: throw Absent(message)

@RequiresApi(Build.VERSION_CODES.Q)
private fun netVpnInfo(caps: NetworkCapabilities, getter: String, notVpn: String, none: String): Any {
    if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return FieldValue.Unavailable(notVpn)
    val info = caps.transportInfo ?: return FieldValue.Unavailable(none)
    return info.javaClass.getMethod(getter).invoke(info) ?: FieldValue.Unavailable(none)
}

private fun netLinkRows(context: Context, g: NetRows, lp: () -> android.net.LinkProperties): List<Field> {
    fun s(id: Int) = context.getString(id)
    fun empty(text: String) = text.ifEmpty { FieldValue.Unavailable(s(R.string.net_none)) }
    val rows = mutableListOf<Field>()
    rows += g.row("lp.interface", R.string.net_lp_interface, "LinkProperties.getInterfaceName()") {
        lp().interfaceName ?: FieldValue.Unavailable(s(R.string.net_none))
    }
    rows += g.row("lp.addresses", R.string.net_lp_addresses, "LinkProperties.getLinkAddresses()", sensitive = true, stability = Stability.USER_CHANGEABLE) {
        empty(lp().linkAddresses.joinToString(", ") { netPrefix(it.address.hostAddress.orEmpty(), it.prefixLength) })
    }
    rows += g.row("lp.routes", R.string.net_lp_routes, "LinkProperties.getRoutes()", sensitive = true) {
        empty(
            lp().routes.joinToString("; ") { r ->
                buildString {
                    append(r.destination)
                    r.gateway?.takeIf { !it.isAnyLocalAddress }?.let { append(" via ${it.hostAddress}") }
                    r.`interface`?.let { append(" dev $it") }
                    if (r.isDefaultRoute) append(" (default)")
                }
            },
        )
    }
    rows += g.row("lp.dns", R.string.net_lp_dns, "LinkProperties.getDnsServers()", sensitive = true, stability = Stability.USER_CHANGEABLE) {
        empty(lp().dnsServers.joinToString(", ") { it.hostAddress.orEmpty() })
    }
    rows += g.row("lp.private_dns_active", R.string.net_lp_private_dns_active, "LinkProperties.isPrivateDnsActive()", minSdk = 28, sensitive = true) {
        lp().isPrivateDnsActive
    }
    rows += g.row("lp.private_dns_name", R.string.net_lp_private_dns_name, "LinkProperties.getPrivateDnsServerName()", minSdk = 28, sensitive = true) {
        lp().privateDnsServerName ?: FieldValue.Unavailable(s(R.string.net_none))
    }
    rows += g.row("lp.domains", R.string.net_lp_domains, "LinkProperties.getDomains()", sensitive = true) {
        lp().domains ?: FieldValue.Unavailable(s(R.string.net_none))
    }
    rows += g.row("lp.proxy", R.string.net_lp_proxy, "LinkProperties.getHttpProxy()", sensitive = true) { netProxyText(context, lp().httpProxy) }
    rows += g.row("lp.mtu", R.string.net_lp_mtu, "LinkProperties.getMtu()", minSdk = 29) {
        val mtu = lp().mtu
        if (mtu == 0) FieldValue.Unavailable(s(R.string.net_mtu_default)) else FieldValue.Ok(mtu.toString(), "bytes")
    }
    rows += g.row("lp.dhcp_server", R.string.net_lp_dhcp_server, "LinkProperties.getDhcpServerAddress()", minSdk = 30, sensitive = true) {
        lp().dhcpServerAddress?.hostAddress ?: FieldValue.Unavailable(s(R.string.net_none))
    }
    rows += g.row("lp.nat64", R.string.net_lp_nat64, "LinkProperties.getNat64Prefix()", minSdk = 30, sensitive = true) {
        lp().nat64Prefix?.let { netPrefix(it.address.hostAddress.orEmpty(), it.prefixLength) } ?: FieldValue.Unavailable(s(R.string.net_none))
    }
    rows += g.row("lp.wake_on_lan", R.string.net_lp_wol, "LinkProperties.isWakeOnLanSupported()", minSdk = 30) { lp().isWakeOnLanSupported }
    rows += g.row("lp.eui64", R.string.net_lp_eui64, "LinkProperties.getLinkAddresses(), Inet6Address.getAddress()", sensitive = true) {
        val macs = lp().linkAddresses.mapNotNull { (it.address as? Inet6Address)?.address?.let(::netEui64Mac) }
        if (macs.isEmpty()) s(R.string.net_lp_eui64_none) else macs.joinToString(", ")
    }
    return rows
}

private val netTunNames = Regex("^(tun|tap|ppp|wg|utun|ipsec|vpn)[0-9]*$|^(tun|tap|ppp|wg)[0-9a-z_-]*$")

/** Switches and counters that belong to the device rather than one network. */
private fun netGlobalRows(context: Context, cm: ConnectivityManager): List<Field> {
    fun s(id: Int) = context.getString(id)
    val g = NetRows(context, "net")
    val v = NetRows(context, "net.vpn")
    val rows = mutableListOf<Field>()
    rows += g.row("metered", R.string.net_metered, "ConnectivityManager.isActiveNetworkMetered()", stability = Stability.USER_CHANGEABLE) {
        g.gated(NET_STATE) { cm.isActiveNetworkMetered }
    }
    rows += g.row("data_saver", R.string.net_data_saver, "ConnectivityManager.getRestrictBackgroundStatus()", stability = Stability.USER_CHANGEABLE) {
        g.gated(NET_STATE) { netRestrictBackgroundName(cm.restrictBackgroundStatus) }
    }
    rows += g.row("default_network_active", R.string.net_default_active, "ConnectivityManager.isDefaultNetworkActive()") {
        g.gated(NET_STATE) { cm.isDefaultNetworkActive }
    }
    rows += g.row("default_proxy", R.string.net_default_proxy, "ConnectivityManager.getDefaultProxy()", sensitive = true) {
        g.gated(NET_STATE) { netProxyText(context, cm.defaultProxy) }
    }
    rows += g.row("watchlist_hash", R.string.net_watchlist, "ConnectivityManager.getNetworkWatchlistConfigHash()", minSdk = 28, stability = Stability.UNTIL_FACTORY_RESET) {
        g.gated(NET_STATE) {
            cm.networkWatchlistConfigHash?.joinToString("") { "%02x".format(it) } ?: FieldValue.Unavailable(s(R.string.net_none))
        }
    }
    rows += g.row("airplane_mode", R.string.net_airplane, "Settings.Global.AIRPLANE_MODE_ON", access = Access.None, stability = Stability.USER_CHANGEABLE) {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON) == 1
    }
    rows += g.row("local_network_permission", R.string.net_local_network, "Context.checkSelfPermission(ACCESS_LOCAL_NETWORK)", access = Access.RuntimePermission("android.permission.ACCESS_LOCAL_NETWORK")) {
        s(R.string.explain_net_local_network) + " " +
            if (netGranted(context, "android.permission.ACCESS_LOCAL_NETWORK")) s(R.string.net_granted) else s(R.string.net_not_granted)
    }

    // VPN signals an app can read without any permission beyond ACCESS_NETWORK_STATE.
    val networks = runCatching { @Suppress("DEPRECATION") cm.allNetworks.toList() }
    rows += v.row("transport", R.string.net_vpn_transport, "NetworkCapabilities.hasTransport(TRANSPORT_VPN)", sensitive = true, stability = Stability.USER_CHANGEABLE) {
        v.gated(NET_STATE) {
            val count = networks.getOrThrow().count { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
            val onDefault = cm.activeNetwork?.let { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) } == true
            context.getString(R.string.net_vpn_transport_value, count, onDefault.toString())
        }
    }
    rows += v.row("tun_interface", R.string.net_vpn_tun, "LinkProperties.getInterfaceName()", sensitive = true, stability = Stability.USER_CHANGEABLE) {
        v.gated(NET_STATE) {
            val names = networks.getOrThrow().mapNotNull { cm.getLinkProperties(it)?.interfaceName }.filter { netTunNames.matches(it) }
            names.joinToString(", ").ifEmpty { s(R.string.net_vpn_no_tun) }
        }
    }
    rows += v.row("always_on_app", R.string.net_vpn_always_on, "Settings.Secure \"always_on_vpn_app\" (hidden key)", access = Access.None, sensitive = true, stability = Stability.USER_CHANGEABLE) {
        Settings.Secure.getString(context.contentResolver, "always_on_vpn_app") ?: FieldValue.Unavailable(s(R.string.net_vpn_always_on_none))
    }
    rows += v.row("lockdown", R.string.net_vpn_lockdown, "Settings.Secure \"always_on_vpn_lockdown\" (hidden key)", access = Access.None, sensitive = true, stability = Stability.USER_CHANGEABLE) {
        Settings.Secure.getString(context.contentResolver, "always_on_vpn_lockdown") ?: FieldValue.Unavailable(s(R.string.net_vpn_always_on_none))
    }
    return rows
}
