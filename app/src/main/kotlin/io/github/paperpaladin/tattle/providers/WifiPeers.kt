// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import android.net.wifi.WifiAvailableChannel
import android.net.wifi.WifiManager
import android.net.wifi.aware.Characteristics
import android.net.wifi.aware.WifiAwareManager
import android.net.wifi.rtt.WifiRttManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

/**
 * Wi-Fi Aware and Wi-Fi RTT availability and limits, and the usable channels. isAvailable() answers with
 * ACCESS_WIFI_STATE only and means "the hardware could be used right now": it is false while Wi-Fi is off or
 * the location switch is off, even on a phone that has the feature (the system-feature rows say that).
 * The characteristics and RTT characteristics need ACCESS_WIFI_STATE (docs audit row 58). NEARBY_WIFI_DEVICES
 * (33) is the runtime permission the channel lists (34) are documented to need (docs audit row 59), so those
 * rows show "Grant to reveal" until the manifest declares it.
 */
internal fun wifiPeerFields(context: Context, wm: WifiManager): List<Field> {
    fun s(id: Int) = context.getString(id)
    val base = Access.NormalPermission(WIFI_STATE)
    val perm = Stability.PERMANENT_HARDWARE
    val aware = context.applicationContext.getSystemService(WifiAwareManager::class.java)
    val rtt = if (Build.VERSION.SDK_INT >= 28) context.applicationContext.getSystemService(WifiRttManager::class.java) else null
    val a = NetRows(context, "wifi.aware", access = base)
    val noAware = s(R.string.wifi_no_aware)
    fun aware() = aware ?: throw IllegalStateException(noAware)
    fun chars(): Characteristics = aware().characteristics ?: throw IllegalStateException(s(R.string.wifi_aware_no_characteristics))
    val rows = mutableListOf<Field>()
    rows += a.row("available", R.string.wifi_aware_available, "WifiAwareManager.isAvailable()", stability = Stability.USER_CHANGEABLE) { aware().isAvailable }
    rows += a.row("instant_communication", R.string.wifi_aware_instant, "WifiAwareManager.isInstantCommunicationModeEnabled()", minSdk = 31, stability = Stability.USER_CHANGEABLE) { aware().isInstantCommunicationModeEnabled }
    rows += a.row("max_service_name", R.string.wifi_aware_max_name, "Characteristics.getMaxServiceNameLength()", stability = perm) { FieldValue.Ok(chars().maxServiceNameLength.toString(), "bytes") }
    rows += a.row("max_service_info", R.string.wifi_aware_max_info, "Characteristics.getMaxServiceSpecificInfoLength()", stability = perm) { FieldValue.Ok(chars().maxServiceSpecificInfoLength.toString(), "bytes") }
    rows += a.row("max_match_filter", R.string.wifi_aware_max_filter, "Characteristics.getMaxMatchFilterLength()", stability = perm) { FieldValue.Ok(chars().maxMatchFilterLength.toString(), "bytes") }
    rows += a.row("cipher_suites", R.string.wifi_aware_ciphers, "Characteristics.getSupportedCipherSuites()", minSdk = 30, stability = perm) { "0x" + chars().supportedCipherSuites.toString(16) }
    rows += a.row("data_paths", R.string.wifi_aware_data_paths, "Characteristics.getNumberOfSupportedDataPaths()", minSdk = 33, stability = perm) { chars().numberOfSupportedDataPaths }
    rows += a.row("publish_sessions", R.string.wifi_aware_publish, "Characteristics.getNumberOfSupportedPublishSessions()", minSdk = 33, stability = perm) { chars().numberOfSupportedPublishSessions }
    rows += a.row("subscribe_sessions", R.string.wifi_aware_subscribe, "Characteristics.getNumberOfSupportedSubscribeSessions()", minSdk = 33, stability = perm) { chars().numberOfSupportedSubscribeSessions }
    rows += a.row("pairing", R.string.wifi_aware_pairing, "Characteristics.isAwarePairingSupported()", minSdk = 34, stability = perm) { chars().isAwarePairingSupported }
    rows += a.row("suspension", R.string.wifi_aware_suspension, "Characteristics.isSuspensionSupported()", minSdk = 34, stability = perm) { chars().isSuspensionSupported }

    rows += a.row("free_resources", R.string.wifi_aware_free, "WifiAwareManager.getAvailableAwareResources()", minSdk = 31, stability = Stability.USER_CHANGEABLE) {
        val free = aware().availableAwareResources ?: return@row FieldValue.Unavailable(s(R.string.wifi_aware_no_characteristics))
        s(R.string.wifi_aware_free_value).format(free.availableDataPathsCount, free.availablePublishSessionsCount, free.availableSubscribeSessionsCount)
    }

    val r = NetRows(context, "wifi.rtt", access = base)
    rows += r.row("available", R.string.wifi_rtt_available, "WifiRttManager.isAvailable()", minSdk = 28, stability = Stability.USER_CHANGEABLE) {
        (rtt ?: throw IllegalStateException(s(R.string.wifi_no_rtt))).isAvailable
    }
    rows += r.row("characteristics", R.string.wifi_rtt_characteristics, "WifiRttManager.getRttCharacteristics()", minSdk = 34, stability = perm) {
        val b = (rtt ?: throw IllegalStateException(s(R.string.wifi_no_rtt))).rttCharacteristics
        b.keySet().sorted().joinToString(", ") { key -> @Suppress("DEPRECATION") "$key=${b.get(key)}" }
            .ifEmpty { FieldValue.Unavailable(s(R.string.net_none)) }
    }

    // Channel lists: the regulatory channels the radio may use now, which depend on the country the device believes it is in.
    val ch = NetRows(context, "wifi.channels", access = Access.RuntimePermission(NEARBY_WIFI))
    // The band numbers are the WifiScanner constants (1, 2, 8) and are not checked against the SDK; the mode is OP_MODE_STA.
    for ((key, label, band) in listOf(Triple("24", R.string.wifi_channels_24, 1), Triple("5", R.string.wifi_channels_5, 2), Triple("6", R.string.wifi_channels_6, 8))) {
        rows += ch.row("usable_$key", label, "WifiManager.getUsableChannels(int, int)", minSdk = 34, stability = Stability.USER_CHANGEABLE) {
            ch.gated(NEARBY_WIFI) { wm.getUsableChannels(band, WifiAvailableChannel.OP_MODE_STA).size }
        }
    }
    return rows
}
