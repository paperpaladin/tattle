// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.net.ConnectivityManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import java.net.Inet6Address
import java.net.NetworkInterface

private const val NIC_SOURCE = "NetworkInterface.getNetworkInterfaces()"

/**
 * java.net.NetworkInterface. The identifiers and fingerprint tabs already read the hardware address and the
 * address list (id.mac.* and fp.net.addresses); the same finding is recorded there: on every emulator from
 * API 26 to 36 getNetworkInterfaces() returns null for an app without INTERNET. This tries it again and
 * reports the same finding with the shared text. It does not read getHardwareAddress() again (id.mac.*).
 * The interface names and addresses stay readable through ConnectivityManager and LinkProperties with only
 * ACCESS_NETWORK_STATE, so those are listed here as well.
 * Whether the hardware address restriction depends on targetSdk: on Android 10 it was for apps targeting 29
 * and later; on Android 11 and later it applies to every app (identifiers guide, see docs/android-docs-audit.md
 * row 12).
 */
internal fun netInterfaceFields(context: Context): List<Field> {
    val g = NetRows(context, "net.if", access = Access.None)
    val rows = mutableListOf<Field>()
    val list = runCatching { NetworkInterface.getNetworkInterfaces()?.toList() }
    rows += g.row("explain", R.string.net_if_explain_label, NIC_SOURCE) { context.getString(R.string.explain_net_interfaces) }
    rows += g.row("list", R.string.net_if_list, NIC_SOURCE, stability = Stability.USER_CHANGEABLE) {
        val l = list.getOrThrow() ?: return@row FieldValue.Unavailable(context.getString(R.string.no_interfaces_without_internet))
        l.joinToString(", ") { it.name }.ifEmpty { FieldValue.Unavailable(context.getString(R.string.net_none)) }
    }
    rows += g.row(
        "via_connectivity", R.string.net_if_via_connectivity, "LinkProperties.getInterfaceName()",
        access = Access.NormalPermission(NET_STATE), stability = Stability.USER_CHANGEABLE,
    ) {
        g.gated(NET_STATE) {
            val cm = context.getSystemService(ConnectivityManager::class.java)
                ?: return@gated FieldValue.Unavailable(context.getString(R.string.net_no_manager))
            @Suppress("DEPRECATION")
            val names = cm.allNetworks.mapNotNull { cm.getLinkProperties(it)?.interfaceName }.distinct()
            context.getString(R.string.net_if_via_connectivity_value, names.joinToString(", ").ifEmpty { context.getString(R.string.net_none) })
        }
    }
    list.getOrNull()?.sortedBy { it.name }?.forEach { rows += netOneInterface(context, it) }
    return rows
}

private fun netOneInterface(context: Context, nic: NetworkInterface): List<Field> {
    val name = nic.name
    val g = NetRows(context, "net.if.${name.replace('.', '_')}", tag = name, access = Access.None)
    val rows = mutableListOf<Field>()
    rows += g.row("up", R.string.net_if_up, "NetworkInterface.isUp()", stability = Stability.USER_CHANGEABLE) { nic.isUp }
    rows += g.row("virtual", R.string.net_if_virtual, "NetworkInterface.isVirtual()") { nic.isVirtual }
    rows += g.row("loopback", R.string.net_if_loopback, "NetworkInterface.isLoopback()") { nic.isLoopback }
    rows += g.row("point_to_point", R.string.net_if_p2p, "NetworkInterface.isPointToPoint()") { nic.isPointToPoint }
    rows += g.row("multicast", R.string.net_if_multicast, "NetworkInterface.supportsMulticast()") { nic.supportsMulticast() }
    rows += g.row("mtu", R.string.net_if_mtu, "NetworkInterface.getMTU()") { FieldValue.Ok(nic.mtu.toString(), "bytes") }
    rows += g.row("index", R.string.net_if_index, "NetworkInterface.getIndex()") { nic.index }
    rows += g.row("display_name", R.string.net_if_display_name, "NetworkInterface.getDisplayName()") { nic.displayName }
    rows += g.row("addresses", R.string.net_if_addresses, "NetworkInterface.getInterfaceAddresses()", sensitive = true, stability = Stability.USER_CHANGEABLE) {
        nic.interfaceAddresses.joinToString(", ") { netPrefix(it.address.hostAddress.orEmpty(), it.networkPrefixLength.toInt()) }
            .ifEmpty { FieldValue.Unavailable(context.getString(R.string.net_none)) }
    }
    rows += g.row("eui64", R.string.net_lp_eui64, "NetworkInterface.getInterfaceAddresses(), Inet6Address.getAddress()", sensitive = true) {
        val macs = nic.interfaceAddresses.mapNotNull { (it.address as? Inet6Address)?.address?.let(::netEui64Mac) }
        if (macs.isEmpty()) context.getString(R.string.net_if_eui64_none) else macs.joinToString(", ")
    }
    return rows
}
