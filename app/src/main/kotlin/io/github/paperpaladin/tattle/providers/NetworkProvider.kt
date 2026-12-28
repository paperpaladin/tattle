// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.annotation.ChecksSdkIntAtLeast
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * Tab 12, network and connectivity: the first half only (active and all networks, interfaces, traffic
 * counters and Wi-Fi). Cellular, Bluetooth, NFC, GNSS, USB, UWB, IR and sticky broadcasts are other providers.
 * Nothing here scans, changes a setting or opens a socket; every call is a query to a system service.
 *
 * API levels and permissions checked against the SDK 37.2 api-versions.xml in December 2026 and the
 * developer.android.com pages listed in docs/android-docs-audit.md. Where the spec and the documentation
 * disagree, the documentation is followed:
 * - Scan results need ACCESS_FINE_LOCATION on every Android version from 10 on, with location switched on and
 *   ACCESS_WIFI_STATE. NEARBY_WIFI_DEVICES (33) replaces location only for Wi-Fi Aware, Wi-Fi Direct, RTT
 *   ranging and local-only hotspot calls. The spec's "NEARBY_WIFI_DEVICES (33) or location" is wrong for scans.
 * - getConnectionInfo() and getDhcpInfo() are deprecated in API 31, getAllNetworks() in 31 and
 *   isScanAlwaysAvailable() in 29. The documented route for WifiInfo is NetworkCallback.getTransportInfo().
 *   All are still read, because a deprecated call that still answers is what an app gets.
 * - Bandwidth estimates are, from Android 12, a long-term average per carrier or SSID across all apps, not a
 *   live measurement.
 * - The spec lists no level for several flags; the levels used are the ones in api-versions.xml, shown per row.
 * Which restriction depends on targetSdk (this app targets 37) and which on the Android version is stated at
 * each group.
 *
 * Until the manifest declares ACCESS_NETWORK_STATE, ACCESS_FINE_LOCATION and NEARBY_WIFI_DEVICES, the rows that
 * need them show "Grant to reveal".
 */
fun networkFields(context: Context): List<Field> =
    netConnectivityFields(context) + netInterfaceFields(context) + netTrafficFields(context) + wifiFields(context) + networkAuditRows(context)

/** Every Wi-Fi group. The application context is used because WifiManager leaks an Activity context before Android 7. */
internal fun wifiFields(context: Context): List<Field> {
    val wm = context.applicationContext.getSystemService(WifiManager::class.java)
        ?: return listOf(
            field("wifi.manager", context.getString(R.string.wifi_manager), "Context.getSystemService(WifiManager.class)") {
                FieldValue.Unavailable(context.getString(R.string.wifi_no_manager))
            },
        )
    return wifiConnectionFields(context, wm) + wifiDhcpFields(context, wm) + wifiSupportFields(context, wm) +
        wifiSettingFields(context, wm) + wifiScanFields(context, wm) + wifiPeerFields(context, wm)
}

internal const val NET_STATE = "android.permission.ACCESS_NETWORK_STATE"
internal const val WIFI_STATE = "android.permission.ACCESS_WIFI_STATE"
internal const val FINE_LOCATION = "android.permission.ACCESS_FINE_LOCATION"
internal const val NEARBY_WIFI = "android.permission.NEARBY_WIFI_DEVICES"

internal fun netGranted(context: Context, permission: String): Boolean =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/**
 * Rows of one group. idPrefix is the group id such as "net.0.wifi" or "wifi.connection". tag is added in
 * brackets to every label so rows of different networks can be told apart in search results.
 * access is the default tier of the rows; a row can override it.
 */
internal class NetRows(
    val context: Context,
    val idPrefix: String,
    val tag: String? = null,
    val access: Access = Access.NormalPermission(NET_STATE),
) {
    fun labelText(label: Int): String = context.getString(label).let { if (tag == null) it else "$it ($tag)" }

    /** Reads only when the permission is held, otherwise asks for it. checkSelfPermission answers for the app's own manifest. */
    inline fun gated(permission: String, read: () -> Any?): Any? =
        if (netGranted(context, permission)) read() else FieldValue.NeedsPermission(permission)

    @ChecksSdkIntAtLeast(parameter = 3, lambda = 7)
    inline fun row(
        name: String, label: Int, source: String, minSdk: Int = 0, sensitive: Boolean = false,
        stability: Stability? = null, access: Access = this.access, read: () -> Any?,
    ): Field = field("$idPrefix.$name", labelText(label), source, access, stability, sensitive, minSdk, read = read)
}

/** Android's stand-in address, given to apps in place of the real one, shown as withheld rather than as an address. */
internal fun macOrStandIn(context: Context, mac: String?): Any? =
    if (mac.equals(WIFI_PLACEHOLDER_BSSID, ignoreCase = true)) FieldValue.Unavailable(context.getString(R.string.mac_stand_in)) else mac
