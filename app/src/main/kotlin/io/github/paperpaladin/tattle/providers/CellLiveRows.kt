// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.telephony.TelephonyDisplayInfo
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

/**
 * Rows from the one short callback window (see cellLiveRead). The 5G rows show the difference between 5G
 * non-standalone, where the phone uses an LTE anchor cell and the status bar says 5G, and 5G standalone.
 * That needs TelephonyDisplayInfo, which only a callback delivers; there is no getter. The reference states no
 * permission for the display info, data connection, data activity and user mobile data listeners.
 */
internal fun cellLiveFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val live = cellLiveRead(context)
    fun value(key: String): Any? = live.get(key) ?: FieldValue.Unavailable(s(R.string.cell_live_nothing))
    val rows = mutableListOf<Field>()
    val cb = "TelephonyCallback.DisplayInfoListener.onDisplayInfoChanged()"

    rows += field("cell.live.display.network_type", s(R.string.cell_live_display_type), cb, sensitive = true, minSdk = 30) {
        (value("display") as? TelephonyDisplayInfo)?.networkType?.let { "${cellNetworkTypeName(it)} ($it)" } ?: value("display")
    }
    rows += field("cell.live.display.override_type", s(R.string.cell_live_display_override), cb, sensitive = true, minSdk = 30) {
        (value("display") as? TelephonyDisplayInfo)?.overrideNetworkType?.let { "${cellOverrideTypeName(it)} ($it)" } ?: value("display")
    }
    rows += field("cell.live.display.five_g", s(R.string.cell_live_five_g), cb, sensitive = true, minSdk = 30) {
        (value("display") as? TelephonyDisplayInfo)?.let { cellFiveGMode(it.networkType, it.overrideNetworkType) } ?: value("display")
    }
    rows += field("cell.live.display.roaming", s(R.string.cell_live_display_roaming), "TelephonyDisplayInfo.isRoaming()", sensitive = true, minSdk = 34) {
        (value("display") as? TelephonyDisplayInfo)?.isRoaming ?: value("display")
    }
    val dcs = "TelephonyCallback.DataConnectionStateListener.onDataConnectionStateChanged()"
    rows += field("cell.live.data_connection.state", s(R.string.cell_live_dc_state), dcs, sensitive = true, minSdk = 30) {
        (value("data_connection") as? Pair<*, *>)?.let { "${cellDataStateName(it.first as Int)} (${it.first})" } ?: value("data_connection")
    }
    rows += field("cell.live.data_connection.network_type", s(R.string.cell_live_dc_type), dcs, sensitive = true, minSdk = 30) {
        (value("data_connection") as? Pair<*, *>)?.let { "${cellNetworkTypeName(it.second as Int)} (${it.second})" } ?: value("data_connection")
    }
    rows += field("cell.live.data_activity", s(R.string.cell_live_activity), "TelephonyCallback.DataActivityListener.onDataActivity()", sensitive = true, minSdk = 30) {
        (value("data_activity") as? Int)?.let { "${cellDataActivityName(it)} ($it)" } ?: value("data_activity")
    }
    rows += field("cell.live.user_mobile_data", s(R.string.cell_live_user_data), "TelephonyCallback.UserMobileDataStateListener.onUserMobileDataStateChanged()", sensitive = true, minSdk = 30) {
        value("user_mobile_data")
    }

    // The callbacks below need READ_PHONE_STATE and are registered only when it is granted.
    fun phone(key: String, id: String, label: Int, source: String, decode: (Any) -> Any = { it }) =
        field("cell.live.$id", s(label), source, access = cellAccessPhone, sensitive = true, minSdk = 31) {
            cellGated(context, CELL_PHONE_STATE) { live.get(key)?.let(decode) ?: FieldValue.Unavailable(s(R.string.cell_live_nothing)) }
        }
    rows += phone("active_data_sub", "active_data_subscription", R.string.cell_live_active_sub, "TelephonyCallback.ActiveDataSubscriptionIdListener")
    rows += phone("call_state", "call_state", R.string.cell_live_call_state, "TelephonyCallback.CallStateListener") { "${cellCallStateName(it as Int)} ($it)" }
    rows += phone("message_waiting", "message_waiting", R.string.cell_live_mwi, "TelephonyCallback.MessageWaitingIndicatorListener")
    rows += phone("call_forwarding", "call_forwarding", R.string.cell_live_cfi, "TelephonyCallback.CallForwardingIndicatorListener")

    rows += field("cell.live.carrier_restriction", s(R.string.cell_live_restriction), "TelephonyManager.getCarrierRestrictionStatus()", access = cellAccessBasic, sensitive = true, minSdk = 34) {
        (value("carrier_restriction") as? Int)?.let { "${cellCarrierRestrictionName(it)} ($it)" } ?: value("carrier_restriction")
    }
    rows += field("cell.live.satellite_enabled", s(R.string.cell_live_satellite), "SatelliteManager.registerStateChangeListener()", access = cellAccessBasic, sensitive = true, minSdk = 36) {
        (value("satellite") as? Boolean)?.let { if (it) "enabled" else "disabled" } ?: value("satellite")
    }
    rows += field("cell.live.window", s(R.string.cell_live_window), "TelephonyManager.registerTelephonyCallback()") {
        FieldValue.Ok(live.waitedMs.toString(), "ms")
    }
    rows += field("cell.explanation.live", s(R.string.cell_explain_live_label), "TelephonyManager.registerTelephonyCallback()") { s(R.string.explain_cell_live) }
    rows += cellImsFields(context, live)
    return rows
}
