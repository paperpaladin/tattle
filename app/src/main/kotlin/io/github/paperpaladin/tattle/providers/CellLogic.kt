// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import java.util.Locale

// Pure decoding for the cellular tab: number to name tables, MCC/MNC splitting and number formatting.
// No Context, nothing is read here. The numbers are written as literals, taken from the TelephonyManager,
// ServiceState, TelephonyDisplayInfo and related constants, so they can be tested without Android and so an
// unknown number is shown with its raw value instead of being dropped.

private fun cellUnknown(n: Int) = "unknown ($n)"

private fun cellName(table: Map<Int, String>, n: Int) = table[n] ?: cellUnknown(n)

private val simStates = mapOf(
    0 to "unknown", 1 to "absent", 2 to "PIN required", 3 to "PUK required", 4 to "network locked", 5 to "ready",
    6 to "not ready", 7 to "permanently disabled", 8 to "card I/O error", 9 to "card restricted", 10 to "loaded",
    11 to "present",
)

fun cellSimStateName(state: Int): String = cellName(simStates, state)

private val phoneTypes = mapOf(0 to "none", 1 to "GSM", 2 to "CDMA", 3 to "SIP")

fun cellPhoneTypeName(type: Int): String = cellName(phoneTypes, type)

private val networkTypes = mapOf(
    0 to "unknown", 1 to "GPRS", 2 to "EDGE", 3 to "UMTS", 4 to "CDMA", 5 to "EVDO rev. 0", 6 to "EVDO rev. A",
    7 to "1xRTT", 8 to "HSDPA", 9 to "HSUPA", 10 to "HSPA", 11 to "iDEN", 12 to "EVDO rev. B", 13 to "LTE",
    14 to "eHRPD", 15 to "HSPA+", 16 to "GSM", 17 to "TD-SCDMA", 18 to "IWLAN", 19 to "LTE-CA", 20 to "NR (5G)",
)

fun cellNetworkTypeName(type: Int): String = cellName(networkTypes, type)

// TelephonyDisplayInfo.getOverrideNetworkType(). Value 4 (NR NSA mmWave) is deprecated since API 33 and
// reported as NR_ADVANCED (5) by newer modems; both are shown.
private val overrideTypes = mapOf(
    0 to "none", 1 to "LTE-CA", 2 to "LTE Advanced Pro", 3 to "NR NSA", 4 to "NR NSA mmWave", 5 to "NR Advanced",
)

fun cellOverrideTypeName(type: Int): String = cellName(overrideTypes, type)

/**
 * What the status bar icon of a 5G phone means. LTE with an NR NSA override is 5G non-standalone, where the
 * phone is attached to an LTE anchor cell. NR as the network type is standalone (SA).
 */
fun cellFiveGMode(networkType: Int, overrideType: Int): String = when {
    networkType == 20 -> "5G standalone (SA)"
    networkType == 13 && overrideType == 3 -> "5G non-standalone (NSA), sub-6 GHz"
    networkType == 13 && overrideType == 4 -> "5G non-standalone (NSA), mmWave"
    networkType == 13 && overrideType == 5 -> "5G non-standalone (NSA), advanced"
    networkType == 13 && overrideType == 1 -> "LTE carrier aggregation"
    networkType == 13 && overrideType == 2 -> "LTE Advanced Pro"
    networkType == 13 -> "LTE"
    else -> "not 5G"
}

private val dataStates = mapOf(
    -1 to "unknown", 0 to "disconnected", 1 to "connecting", 2 to "connected", 3 to "suspended",
    4 to "disconnecting", 5 to "handover in progress",
)

fun cellDataStateName(state: Int): String = cellName(dataStates, state)

private val dataActivities = mapOf(0 to "none", 1 to "receiving", 2 to "sending", 3 to "sending and receiving", 4 to "dormant")

fun cellDataActivityName(activity: Int): String = cellName(dataActivities, activity)

private val serviceStates = mapOf(0 to "in service", 1 to "out of service", 2 to "emergency calls only", 3 to "radio off")

fun cellServiceStateName(state: Int): String = cellName(serviceStates, state)

private val duplexModes = mapOf(0 to "unknown", 1 to "FDD", 2 to "TDD")

fun cellDuplexName(mode: Int): String = cellName(duplexModes, mode)

private val callStates = mapOf(0 to "idle", 1 to "ringing", 2 to "off hook (in a call)")

fun cellCallStateName(state: Int): String = cellName(callStates, state)

private val selectionModes = mapOf(0 to "unknown", 1 to "automatic", 2 to "manual")

fun cellSelectionModeName(mode: Int): String = cellName(selectionModes, mode)

private val roamingTypes = mapOf(0 to "not roaming", 1 to "roaming, type unknown", 2 to "domestic roaming", 3 to "international roaming")

fun cellRoamingTypeName(type: Int): String = cellName(roamingTypes, type)

private val accessTechnologies = mapOf(0 to "unknown", 1 to "GERAN (2G)", 2 to "UTRAN (3G)", 3 to "E-UTRAN (4G)", 4 to "CDMA2000", 5 to "IWLAN", 6 to "NG-RAN (5G)")

fun cellAccessNetworkName(type: Int): String = cellName(accessTechnologies, type)

private val domains = mapOf(1 to "circuit switched (voice)", 2 to "packet switched (data)")

fun cellDomainName(domain: Int): String = cellName(domains, domain)

private val transports = mapOf(1 to "cellular (WWAN)", 2 to "Wi-Fi (WLAN)")

fun cellTransportName(type: Int): String = cellName(transports, type)

private val serviceTypes = mapOf(0 to "unknown", 1 to "voice", 2 to "data", 3 to "SMS", 4 to "video", 5 to "emergency")

fun cellServiceTypeName(type: Int): String = cellName(serviceTypes, type)

private val subscriptionTypes = mapOf(0 to "local SIM", 1 to "remote SIM")

fun cellSubscriptionTypeName(type: Int): String = cellName(subscriptionTypes, type)

private val usageSettings = mapOf(-1 to "unknown", 0 to "default", 1 to "voice centric", 2 to "data centric")

fun cellUsageSettingName(setting: Int): String = cellName(usageSettings, setting)

private val connectionStatuses = mapOf(0 to "not serving", 1 to "primary serving", 2 to "secondary serving", Int.MAX_VALUE to "unknown")

fun cellConnectionStatusName(status: Int): String = cellName(connectionStatuses, status)

private val wifiModes = mapOf(0 to "Wi-Fi only", 1 to "cellular preferred", 2 to "Wi-Fi preferred")

fun cellWifiCallingModeName(mode: Int): String = cellName(wifiModes, mode)

// ImsStateCallback.REASON_* values.
private val imsStateReasons = mapOf(
    1 to "unknown temporary error", 2 to "unknown permanent error", 3 to "IMS service disconnected",
    4 to "no IMS service configured", 5 to "subscription inactive", 6 to "IMS service not ready",
)

fun cellImsReasonName(reason: Int): String = cellName(imsStateReasons, reason)

private val carrierRestrictions = mapOf(0 to "unknown", 1 to "not restricted", 2 to "restricted", 3 to "restricted to caller")

fun cellCarrierRestrictionName(status: Int): String = cellName(carrierRestrictions, status)

private val multiSim = mapOf(0 to "supported", 1 to "not supported by the device", 2 to "not supported by the carrier")

fun cellMultiSimName(status: Int): String = cellName(multiSim, status)

/** The radio technology of a CellInfo, CellIdentity or CellSignalStrength class, from its simple class name. */
fun cellRatName(simpleClassName: String): String {
    val rat = simpleClassName.removePrefix("CellInfo").removePrefix("CellIdentity").removePrefix("CellSignalStrength")
    return when (rat) {
        "Gsm" -> "GSM"
        "Cdma" -> "CDMA"
        "Wcdma" -> "WCDMA"
        "Tdscdma" -> "TD-SCDMA"
        "Lte" -> "LTE"
        "Nr" -> "NR"
        else -> rat.ifEmpty { simpleClassName }
    }
}

/** MCC and MNC from a PLMN string such as "302220" or "23410". Null when it is not 5 or 6 digits. */
fun cellSplitPlmn(plmn: String?): Pair<String, String>? {
    if (plmn == null || plmn.length !in 5..6 || !plmn.all { it in '0'..'9' }) return null
    return plmn.substring(0, 3) to plmn.substring(3)
}

fun cellPlmnText(plmn: String?): String? = cellSplitPlmn(plmn)?.let { "MCC ${it.first}, MNC ${it.second}" }

/** CellInfo and SignalStrength report Integer.MAX_VALUE for a value the modem did not give. */
fun cellIsUnset(value: Int): Boolean = value == Int.MAX_VALUE || value == Int.MIN_VALUE

fun cellNum(value: Int): String? = if (cellIsUnset(value)) null else value.toString()

fun cellNum(value: Long): String? = if (value == Long.MAX_VALUE || value == Long.MIN_VALUE) null else value.toString()

/** A signal level as a short text, 0 (none) to 4 (great). */
fun cellLevelText(level: Int): String = when (level) {
    0 -> "0 of 4 (none or unknown)"
    1, 2, 3, 4 -> "$level of 4"
    else -> cellUnknown(level)
}

/** A frequency given in kHz, shown in MHz. */
fun cellKhzToMhz(khz: Int): String? = if (cellIsUnset(khz) || khz <= 0) null else String.format(Locale.ROOT, "%.1f", khz / 1000.0)

/** Band numbers as a list, or null when the modem gave none. */
fun cellBandsText(bands: IntArray?): String? = bands?.takeIf { it.isNotEmpty() }?.joinToString(", ")

private val serviceCategories = listOf(
    1 to "police", 2 to "ambulance", 4 to "fire brigade", 8 to "marine guard", 16 to "mountain rescue",
    32 to "manually dialled eCall", 64 to "automatic eCall",
)

/** EmergencyNumber service category bit mask. Zero means the number is not tied to one service. */
fun cellEmergencyCategories(mask: Int): String =
    if (mask == 0) "unspecified" else serviceCategories.filter { mask and it.first != 0 }.joinToString(", ") { it.second }

private val numberSources = listOf(1 to "network signalling", 2 to "SIM", 4 to "database", 8 to "modem configuration", 16 to "default")

fun cellEmergencySources(mask: Int): String =
    if (mask == 0) "none" else numberSources.filter { mask and it.first != 0 }.joinToString(", ") { it.second }

/** A TelephonyManager.NETWORK_TYPE_BITMASK_* value as network type names. Bit n - 1 is network type n. */
fun cellNetworkTypeMask(mask: Long): String {
    if (mask == 0L) return "none (0)"
    return (1..20).filter { mask and (1L shl (it - 1)) != 0L }.joinToString(", ") { cellNetworkTypeName(it) }
}

private val imsRegistrations = mapOf(0 to "not registered", 1 to "registering", 2 to "registered")

fun cellImsRegistrationName(state: Int): String = cellName(imsRegistrations, state)
