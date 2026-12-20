// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.model.Field

/**
 * Tab 12, the cellular part (Wi-Fi, Bluetooth, NFC and the rest of the network tab are separate providers).
 * Rows are grouped by what they need, so the user can compare before and after a grant:
 * no permission, READ_BASIC_PHONE_STATE (normal), READ_PHONE_STATE, fine location and READ_PHONE_NUMBERS
 * (runtime), and values that need a privileged permission and so always show a refusal.
 *
 * Not repeated here, because they already exist elsewhere: the IMEI, MEID, IMSI, ICCID, EID, TAC,
 * manufacturer code and phone number rows are id.telephony.* in the identifiers tab, and the operator,
 * SIM and phone type getters are also read as fp.telephony.* in the fingerprint tab (see
 * FingerprintPersonal.kt). The rows here read the same getters again only where they add decoding.
 *
 * API levels and permissions were checked against the SDK 37.2 api-versions.xml and annotations.zip in
 * December 2026. Differences from the spec inventory, where the documentation is followed:
 * - READ_BASIC_PHONE_STATE is a normal permission (API 33). It unlocks the data and voice network type,
 *   IMEI SV, multi-SIM support, SIM card information, the modem-enabled flag and the data-roaming switch.
 *   The spec puts these behind the runtime READ_PHONE_STATE, which is only needed on Android 12 and older.
 * - getSupportedRadioAccessFamily() and getAllowedNetworkTypesForReason() (both API 33) need the privileged
 *   READ_PRIVILEGED_PHONE_STATE, not READ_PHONE_STATE.
 * - getNetworkSelectionMode(), getManualNetworkSelectionPlmn() and isManualNetworkSelectionAllowed() (API 30)
 *   need READ_PRECISE_PHONE_STATE or the privileged permission, not READ_PHONE_STATE. So do all the
 *   ImsMmTelManager setting getters.
 * - getPhoneAccountHandle() (API 31) needs READ_PRIVILEGED_PHONE_STATE.
 * - getServiceState() needs READ_PHONE_STATE and a location permission; getAllCellInfo() needs only
 *   ACCESS_FINE_LOCATION (the audit says apps targeting 29 or later need fine, not coarse).
 * - isDataEnabled(), isDataRoamingEnabled() and isDataConnectionAllowed() accept the normal permission
 *   ACCESS_NETWORK_STATE, not only READ_PHONE_STATE.
 * - TelephonyManager.getCallState() needs READ_PHONE_STATE only for apps targeting 31 or later; this app
 *   targets 37, so it is refused. An app targeting 30 or lower reads it with no permission.
 * - TelephonyManager.isTtyModeSupported(), isSmsCapable() and isVoiceCapable() are deprecated but work.
 * - ImsMmTelManager.isAvailable() and the registration callbacks of ImsMmTelManager are system APIs, not in
 *   the public SDK, so they are listed as unavailable with that reason rather than reflected into.
 * - SatelliteManager (API 36) exposes only a state listener in the public SDK, and registering it needs
 *   READ_BASIC_PHONE_STATE or a privileged permission.
 * Restrictions that depend on targetSdk: getCallState (31), phone number (READ_PHONE_NUMBERS, 30), cell
 * location calls (fine location, 29), serial and IMEI (29). Everything else depends only on the Android version.
 */
fun cellularFields(context: Context): List<Field> =
    cellBasicFields(context) + cellSignalFields(context) + cellBasicPhoneStateFields(context) +
        cellPhoneStateFields(context) + cellSubscriptionFields(context) +
        cellServiceFields(context) + cellCellInfoFields(context) + cellLiveFields(context) + cellAuditRows(context)
