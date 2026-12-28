// SPDX-License-Identifier: GPL-3.0-or-later
@file:SuppressLint("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager

// Pure decoding for the network tab (connectivity, interfaces, traffic and Wi-Fi rows): number to name tables
// and small formatters. No Context, nothing is read here. The constants are inlined by the compiler, so an
// unknown number is shown with its raw value rather than dropped.

/** A public NetworkCapabilities constant: its number, a plain name and the API level that added it. */
internal data class NetCapability(val id: Int, val name: String, val since: Int)

/** Every NET_CAPABILITY_* constant in the public SDK 37.2 api-versions.xml. Levels are from that file (none stated means 21). */
internal val netCapabilityTable: List<NetCapability> = listOf(
    NetCapability(NetworkCapabilities.NET_CAPABILITY_MMS, "MMS", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_SUPL, "SUPL", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_DUN, "DUN", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_FOTA, "FOTA", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_IMS, "IMS", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_CBS, "CBS", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_WIFI_P2P, "Wi-Fi P2P", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_IA, "initial attach", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_RCS, "RCS", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_XCAP, "XCAP", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_EIMS, "emergency IMS", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED, "not metered", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET, "internet", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED, "not restricted", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_TRUSTED, "trusted", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN, "not VPN", 21),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED, "validated", 23),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL, "captive portal", 23),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING, "not roaming", 28),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_FOREGROUND, "foreground", 28),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_NOT_CONGESTED, "not congested", 28),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED, "not suspended", 28),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_MCX, "mission critical", 29),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED, "temporarily not metered", 30),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_ENTERPRISE, "enterprise", 31),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_HEAD_UNIT, "head unit", 31),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_MMTEL, "MMTEL", 33),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_PRIORITIZE_LATENCY, "prioritise latency", 33),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_PRIORITIZE_BANDWIDTH, "prioritise bandwidth", 33),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_LOCAL_NETWORK, "local network", 35),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_NOT_BANDWIDTH_CONSTRAINED, "not bandwidth constrained", 36),
    NetCapability(NetworkCapabilities.NET_CAPABILITY_PRIORITIZE_UNIFIED_COMMUNICATIONS, "prioritise unified communications", 37),
)

internal fun netCapabilityName(id: Int): String =
    netCapabilityTable.firstOrNull { it.id == id }?.let { "${it.name} (API ${it.since})" } ?: "capability $id (not public)"

/** The capabilities set on a network, as names with their API level. */
internal fun netPresentCapabilities(has: (Int) -> Boolean, sdkInt: Int): List<String> =
    netCapabilityTable.filter { it.since <= sdkInt && has(it.id) }.map { "${it.name} (API ${it.since})" }

/** Public capabilities this Android knows about and the network does not have. Absence means something: "not metered" missing is metered. */
internal fun netAbsentCapabilities(has: (Int) -> Boolean, sdkInt: Int): List<String> =
    netCapabilityTable.filter { it.since <= sdkInt && !has(it.id) }.map { "${it.name} (API ${it.since})" }

internal data class NetTransport(val id: Int, val name: String, val since: Int)

internal val netTransportTable: List<NetTransport> = listOf(
    NetTransport(NetworkCapabilities.TRANSPORT_CELLULAR, "cellular", 21),
    NetTransport(NetworkCapabilities.TRANSPORT_WIFI, "Wi-Fi", 21),
    NetTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH, "Bluetooth", 21),
    NetTransport(NetworkCapabilities.TRANSPORT_ETHERNET, "Ethernet", 21),
    NetTransport(NetworkCapabilities.TRANSPORT_VPN, "VPN", 21),
    NetTransport(NetworkCapabilities.TRANSPORT_WIFI_AWARE, "Wi-Fi Aware", 26),
    NetTransport(NetworkCapabilities.TRANSPORT_LOWPAN, "LoWPAN", 27),
    NetTransport(NetworkCapabilities.TRANSPORT_USB, "USB", 31),
    NetTransport(NetworkCapabilities.TRANSPORT_THREAD, "Thread", 34),
    NetTransport(NetworkCapabilities.TRANSPORT_SATELLITE, "satellite", 35),
)

internal fun netTransportNames(has: (Int) -> Boolean, sdkInt: Int): List<String> =
    netTransportTable.filter { it.since <= sdkInt && has(it.id) }.map { it.name }

/** A short id-safe word for a network's group id. VPN wins, as a VPN network also reports the transport it rides on. */
internal fun netSlug(names: List<String>): String {
    val pick = names.firstOrNull { it == "VPN" } ?: names.firstOrNull() ?: "unknown"
    return pick.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
}

internal fun netRestrictBackgroundName(status: Int): String = when (status) {
    ConnectivityManager.RESTRICT_BACKGROUND_STATUS_DISABLED -> "data saver off"
    ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED -> "data saver on, this app is restricted"
    ConnectivityManager.RESTRICT_BACKGROUND_STATUS_WHITELISTED -> "data saver on, this app is allowed"
    else -> "unknown ($status)"
}

internal fun netMultipathName(flags: Int): String {
    if (flags == 0) return "none"
    val names = listOfNotNull(
        "handover".takeIf { flags and ConnectivityManager.MULTIPATH_PREFERENCE_HANDOVER != 0 },
        "reliability".takeIf { flags and ConnectivityManager.MULTIPATH_PREFERENCE_RELIABILITY != 0 },
        "performance".takeIf { flags and ConnectivityManager.MULTIPATH_PREFERENCE_PERFORMANCE != 0 },
    )
    return if (names.isEmpty()) "unknown ($flags)" else names.joinToString(", ")
}

/**
 * The bits of WifiInfo.getApplicableRedactions(). The REDACT_FOR_* constants are not public, so these numbers
 * come from the framework source (NetworkCapabilities, Android 12 to 16) and are not checked against the SDK.
 */
internal fun netRedactionNames(mask: Long): String {
    if (mask == 0L) return "none"
    val names = listOfNotNull(
        "fine location".takeIf { mask and 1L != 0L },
        "local MAC address".takeIf { mask and 2L != 0L },
        "network settings".takeIf { mask and 4L != 0L },
    )
    return names.joinToString(", ").ifEmpty { "unknown (0x${mask.toString(16)})" }
}

/** DhcpInfo stores an IPv4 address as an int in the byte order of a little-endian device: the first octet is the low byte. */
internal fun netIpv4(value: Int): String =
    "${value and 0xff}.${value shr 8 and 0xff}.${value shr 16 and 0xff}.${value shr 24 and 0xff}"

/** Address and prefix length as "address/length". */
internal fun netPrefix(address: String, length: Int) = "$address/$length"

/** True for a link-local IPv6 address (fe80::/10). */
internal fun netIsLinkLocal6(raw: ByteArray): Boolean =
    raw.size == 16 && (raw[0].toInt() and 0xff) == 0xfe && (raw[1].toInt() and 0xc0) == 0x80

/**
 * True when the interface identifier looks like EUI-64: bytes 11 and 12 are ff:fe. Such an identifier is the
 * hardware address with the universal/local bit flipped and ff:fe inserted, so it contains the MAC address.
 * Only link-local addresses are tested, as a global one may be an unrelated privacy address.
 */
internal fun netIsEui64(raw: ByteArray): Boolean =
    netIsLinkLocal6(raw) && (raw[11].toInt() and 0xff) == 0xff && (raw[12].toInt() and 0xff) == 0xfe

/** The MAC address an EUI-64 identifier encodes, or null when the address is not EUI-64. */
internal fun netEui64Mac(raw: ByteArray): String? {
    if (!netIsEui64(raw)) return null
    val b = intArrayOf(raw[8].toInt() xor 0x02, raw[9].toInt(), raw[10].toInt(), raw[13].toInt(), raw[14].toInt(), raw[15].toInt())
    return b.joinToString(":") { "%02x".format(it and 0xff) }
}

// ---- Wi-Fi ----

internal fun wifiStateName(state: Int): String = when (state) {
    WifiManager.WIFI_STATE_DISABLING -> "disabling"
    WifiManager.WIFI_STATE_DISABLED -> "disabled"
    WifiManager.WIFI_STATE_ENABLING -> "enabling"
    WifiManager.WIFI_STATE_ENABLED -> "enabled"
    WifiManager.WIFI_STATE_UNKNOWN -> "unknown"
    else -> "unknown ($state)"
}

internal fun wifiBandName(freqMhz: Int): String = when (freqMhz) {
    in 2400..2500 -> "2.4 GHz"
    in 4900..5900 -> "5 GHz"
    in 5925..7125 -> "6 GHz"
    in 57000..71000 -> "60 GHz"
    else -> "unknown"
}

/** The channel number for a centre frequency, or null when it does not map to one. */
internal fun wifiChannel(freqMhz: Int): Int? = when (freqMhz) {
    2484 -> 14
    in 2412..2472 -> if ((freqMhz - 2407) % 5 == 0) (freqMhz - 2407) / 5 else null
    5935 -> 2
    // Japan's 4.9 GHz channels 180 to 199 count from 4000 MHz.
    in 4900..4995 -> if (freqMhz % 5 == 0) (freqMhz - 4000) / 5 else null
    in 5000..5900 -> if (freqMhz % 5 == 0) (freqMhz - 5000) / 5 else null
    in 5955..7115 -> if ((freqMhz - 5950) % 5 == 0) (freqMhz - 5950) / 5 else null
    in 57000..71000 -> ((freqMhz - 58320) / 2160 + 1).takeIf { (freqMhz - 58320) % 2160 == 0 && it > 0 }
    else -> null
}

internal fun wifiStandardName(standard: Int): String = when (standard) {
    ScanResult.WIFI_STANDARD_UNKNOWN -> "unknown"
    ScanResult.WIFI_STANDARD_LEGACY -> "802.11a/b/g (legacy)"
    ScanResult.WIFI_STANDARD_11N -> "802.11n (Wi-Fi 4)"
    ScanResult.WIFI_STANDARD_11AC -> "802.11ac (Wi-Fi 5)"
    ScanResult.WIFI_STANDARD_11AX -> "802.11ax (Wi-Fi 6)"
    ScanResult.WIFI_STANDARD_11AD -> "802.11ad (60 GHz)"
    ScanResult.WIFI_STANDARD_11BE -> "802.11be (Wi-Fi 7)"
    else -> "unknown ($standard)"
}

internal fun wifiSecurityName(type: Int): String = when (type) {
    WifiInfo.SECURITY_TYPE_UNKNOWN -> "unknown"
    WifiInfo.SECURITY_TYPE_OPEN -> "open"
    WifiInfo.SECURITY_TYPE_WEP -> "WEP"
    WifiInfo.SECURITY_TYPE_PSK -> "WPA/WPA2 personal"
    WifiInfo.SECURITY_TYPE_EAP -> "WPA/WPA2 enterprise"
    WifiInfo.SECURITY_TYPE_SAE -> "WPA3 personal (SAE)"
    WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE_192_BIT -> "WPA3 enterprise 192-bit"
    WifiInfo.SECURITY_TYPE_OWE -> "enhanced open (OWE)"
    WifiInfo.SECURITY_TYPE_WAPI_PSK -> "WAPI personal"
    WifiInfo.SECURITY_TYPE_WAPI_CERT -> "WAPI certificate"
    WifiInfo.SECURITY_TYPE_EAP_WPA3_ENTERPRISE -> "WPA3 enterprise"
    WifiInfo.SECURITY_TYPE_OSEN -> "OSEN (Hotspot 2.0 online sign-up)"
    WifiInfo.SECURITY_TYPE_PASSPOINT_R1_R2 -> "Passpoint R1/R2"
    WifiInfo.SECURITY_TYPE_PASSPOINT_R3 -> "Passpoint R3"
    WifiInfo.SECURITY_TYPE_DPP -> "Easy Connect (DPP)"
    else -> "unknown ($type)"
}

internal fun wifiChannelWidthName(width: Int): String = when (width) {
    ScanResult.CHANNEL_WIDTH_20MHZ -> "20 MHz"
    ScanResult.CHANNEL_WIDTH_40MHZ -> "40 MHz"
    ScanResult.CHANNEL_WIDTH_80MHZ -> "80 MHz"
    ScanResult.CHANNEL_WIDTH_160MHZ -> "160 MHz"
    ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> "80+80 MHz"
    ScanResult.CHANNEL_WIDTH_320MHZ -> "320 MHz"
    else -> "unknown ($width)"
}

/** WifiManager.getStaConcurrencyForMultiInternetMode(): 0 disabled, 1 dual band simultaneous, 2 multi band. */
internal fun wifiMultiInternetModeName(mode: Int): String = when (mode) {
    0 -> "disabled"
    1 -> "dual band simultaneous"
    2 -> "multi band"
    else -> "unknown ($mode)"
}

/** The placeholder values an app gets in place of the real ones. */
internal const val WIFI_UNKNOWN_SSID = "<unknown ssid>"
internal const val WIFI_PLACEHOLDER_BSSID = "02:00:00:00:00:00"

internal fun wifiIsRedacted(ssid: String?, bssid: String?): Boolean =
    ssid == WIFI_UNKNOWN_SSID || bssid == WIFI_PLACEHOLDER_BSSID

/** WifiInfo reports -1 for an unknown link speed. */
internal fun wifiSpeedOrNull(mbps: Int): Int? = mbps.takeIf { it >= 0 }
