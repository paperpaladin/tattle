// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

private const val SCAN_SOURCE = "WifiManager.getScanResults()"
private const val MAX_SCAN_ROWS = 20

/**
 * The scan results the system already holds: reading them starts no scan (startScan() is never called, and it
 * would be throttled to four a minute in the foreground anyway).
 *
 * Documentation against the spec: the spec says "NEARBY_WIFI_DEVICES (33) or location". The Wi-Fi permissions
 * guide says getScanResults() still needs ACCESS_FINE_LOCATION on Android 13 and later, plus ACCESS_WIFI_STATE
 * and location services switched on from Android 10. NEARBY_WIFI_DEVICES replaces location only for local-only
 * hotspot, Wi-Fi Aware, Wi-Fi Direct and RTT ranging. Until fine location is granted these rows show
 * "Grant to reveal". When the permission is held but location is off, the call throws and the exception text is
 * shown. Every network name and address here belongs to someone else's equipment, so each row is sensitive.
 *
 * getConfiguredNetworks() is deprecated in API 29. For an app targeting 29 or later it returns an empty list
 * (and for any app that does not hold the system's network settings permission). It is shown as it answers.
 */
internal fun wifiScanFields(context: Context, wm: WifiManager): List<Field> {
    fun s(id: Int) = context.getString(id)
    val fine = Access.RuntimePermission(FINE_LOCATION)
    val g = NetRows(context, "wifi.scan", access = fine)
    val rows = mutableListOf<Field>()
    rows += g.row("explain", R.string.wifi_scan_explain_label, SCAN_SOURCE, access = Access.None) { s(R.string.explain_wifi_scan) }
    rows += g.row("count", R.string.wifi_scan_count, SCAN_SOURCE, stability = Stability.USER_CHANGEABLE) {
        g.gated(FINE_LOCATION) { wm.scanResults.size }
    }
    if (!netGranted(context, FINE_LOCATION)) {
        rows += g.row("results", R.string.wifi_scan_results, SCAN_SOURCE, sensitive = true) { FieldValue.NeedsPermission(FINE_LOCATION) }
    } else {
        val results = runCatching { wm.scanResults.sortedByDescending { it.level } }
        rows += g.row("results", R.string.wifi_scan_results, SCAN_SOURCE, sensitive = true, stability = Stability.USER_CHANGEABLE) {
            results.getOrThrow().size.let { n -> if (n > MAX_SCAN_ROWS) s(R.string.wifi_scan_truncated).format(n, MAX_SCAN_ROWS) else n.toString() }
        }
        results.getOrNull()?.take(MAX_SCAN_ROWS)?.forEachIndexed { i, r ->
            val one = NetRows(context, "wifi.scan.$i", tag = "#$i", access = fine)
            rows += one.row("summary", R.string.wifi_scan_summary, SCAN_SOURCE, sensitive = true, stability = Stability.USER_CHANGEABLE) { wifiScanSummary(context, r) }
        }
    }

    val c = NetRows(context, "wifi.configured", access = Access.NormalPermission(WIFI_STATE))
    rows += c.row("count", R.string.wifi_configured_count, "WifiManager.getConfiguredNetworks() (deprecated in API 29)", stability = Stability.USER_CHANGEABLE) {
        @Suppress("DEPRECATION")
        val list = wm.configuredNetworks ?: return@row FieldValue.Unavailable(s(R.string.wifi_configured_null))
        // Android 10 hides the saved networks from apps; before it an empty list means none are saved.
        if (list.isEmpty()) s(if (Build.VERSION.SDK_INT >= 29) R.string.wifi_configured_empty else R.string.wifi_configured_none) else list.size.toString()
    }
    rows += c.row("suggestions", R.string.wifi_suggestions_count, "WifiManager.getNetworkSuggestions()", minSdk = 30) { wm.networkSuggestions.size }
    rows += c.row("caller_configured", R.string.wifi_caller_configured_count, "WifiManager.getCallerConfiguredNetworks()", minSdk = 31) { wm.callerConfiguredNetworks.size }
    return rows
}

/** One line per scan result: name, address, strength, channel, width, standard and security flags. */
private fun wifiScanSummary(context: Context, r: ScanResult): String {
    @Suppress("DEPRECATION")
    val ssid = r.SSID.ifEmpty { context.getString(R.string.wifi_scan_hidden) }
    val channel = wifiChannel(r.frequency)?.let { "ch $it, " }.orEmpty()
    val standard = if (Build.VERSION.SDK_INT >= 30) ", ${wifiStandardName(r.wifiStandard)}" else ""
    return "$ssid, ${r.BSSID}, ${r.level} dBm, ${r.frequency} MHz (${channel}${wifiBandName(r.frequency)}), " +
        "${wifiChannelWidthName(r.channelWidth)}$standard, ${r.capabilities}"
}
