// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.CarrierConfigManager
import android.telephony.SubscriptionManager
import android.telephony.ims.ImsManager
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * IMS, VoLTE and VoWiFi status, the carrier configuration and the Telecom defaults. Most IMS reads are
 * attempts that are refused: the ImsMmTelManager setting getters and the state callbacks need
 * READ_PRECISE_PHONE_STATE or READ_PRIVILEGED_PHONE_STATE, which an ordinary app cannot hold. ImsMmTelManager
 * .isAvailable() and its registration callbacks are system APIs that are not in the public SDK, so they are
 * listed as unavailable without reflection. The carrier configuration needs READ_PHONE_STATE.
 */
@Suppress("DEPRECATION")
internal fun cellImsFields(context: Context, live: CellLive): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val rows = mutableListOf<Field>()
    val priv = cellAccessPrivileged
    @RequiresApi(30)
    fun mmtel() = (context.getSystemService(ImsManager::class.java) ?: error(s(R.string.cell_no_ims_manager)))
        .getImsMmTelManager(SubscriptionManager.getDefaultSubscriptionId())
    val src = "ImsMmTelManager"

    rows += field("cell.ims.is_available", s(R.string.cell_ims_available), "ImsMmTelManager.isAvailable()", access = priv, minSdk = 30) {
        FieldValue.Unavailable(s(R.string.cell_ims_system_api))
    }
    rows += field("cell.ims.volte_setting", s(R.string.cell_ims_volte), "$src.isAdvancedCallingSettingEnabled()", access = priv, sensitive = true, stability = Stability.USER_CHANGEABLE, minSdk = 30) { mmtel().isAdvancedCallingSettingEnabled }
    rows += field("cell.ims.vowifi_setting", s(R.string.cell_ims_vowifi), "$src.isVoWiFiSettingEnabled()", access = priv, sensitive = true, stability = Stability.USER_CHANGEABLE, minSdk = 30) { mmtel().isVoWiFiSettingEnabled }
    rows += field("cell.ims.vowifi_roaming_setting", s(R.string.cell_ims_vowifi_roaming), "$src.isVoWiFiRoamingSettingEnabled()", access = priv, sensitive = true, stability = Stability.USER_CHANGEABLE, minSdk = 30) { mmtel().isVoWiFiRoamingSettingEnabled }
    rows += field("cell.ims.vt_setting", s(R.string.cell_ims_vt), "$src.isVtSettingEnabled()", access = priv, sensitive = true, stability = Stability.USER_CHANGEABLE, minSdk = 30) { mmtel().isVtSettingEnabled }
    rows += field("cell.ims.vowifi_mode", s(R.string.cell_ims_vowifi_mode), "$src.getVoWiFiModeSetting()", access = priv, sensitive = true, stability = Stability.USER_CHANGEABLE, minSdk = 30) {
        mmtel().voWiFiModeSetting.let { "${cellWifiCallingModeName(it)} ($it)" }
    }
    rows += field("cell.ims.cross_sim", s(R.string.cell_ims_cross_sim), "$src.isCrossSimCallingEnabled()", access = priv, sensitive = true, minSdk = 31) { mmtel().isCrossSimCallingEnabled }
    rows += field("cell.ims.tty_over_volte", s(R.string.cell_ims_tty), "$src.isTtyOverVolteEnabled()", access = priv, sensitive = true, minSdk = 30) { mmtel().isTtyOverVolteEnabled }
    rows += field("cell.ims.mmtel_state", s(R.string.cell_ims_mmtel_state), "$src.registerImsStateCallback()", access = priv, sensitive = true, minSdk = 33) {
        live.get("ims_mmtel") ?: FieldValue.Unavailable(s(R.string.cell_live_nothing))
    }
    rows += field("cell.ims.rcs_state", s(R.string.cell_ims_rcs_state), "ImsRcsManager.registerImsStateCallback()", access = priv, sensitive = true, minSdk = 33) {
        live.get("ims_rcs") ?: FieldValue.Unavailable(s(R.string.cell_live_nothing))
    }
    rows += field("cell.ims.rcs_registration", s(R.string.cell_ims_rcs_registration), "ImsRcsManager.getRegistrationState()", access = priv, sensitive = true, minSdk = 33) {
        live.get("ims_rcs_registration") ?: FieldValue.Unavailable(s(R.string.cell_live_nothing))
    }
    rows += field("cell.explanation.ims", s(R.string.cell_explain_ims_label), src) { s(R.string.explain_cell_ims) }

    rows += cellCarrierConfigFields(context)
    rows += cellTelecomFields(context)
    return rows
}

/** The documented keys read from the carrier configuration. The full bundle has several hundred keys. */
private val carrierKeys = listOf(
    CarrierConfigManager.KEY_CARRIER_NAME_STRING,
    CarrierConfigManager.KEY_CARRIER_CONFIG_VERSION_STRING,
    CarrierConfigManager.KEY_CARRIER_VOLTE_AVAILABLE_BOOL,
    CarrierConfigManager.KEY_CARRIER_WFC_IMS_AVAILABLE_BOOL,
    CarrierConfigManager.KEY_CARRIER_VT_AVAILABLE_BOOL,
    CarrierConfigManager.KEY_SHOW_4G_FOR_LTE_DATA_ICON_BOOL,
    CarrierConfigManager.KEY_CARRIER_USE_IMS_FIRST_FOR_EMERGENCY_BOOL,
)

/**
 * CarrierConfigManager.getConfigForSubId() needs READ_PHONE_STATE. From API 34 the overload that takes the keys
 * is used, which is the one the reference recommends; before that the whole bundle is read.
 */
@Suppress("DEPRECATION")
private fun cellCarrierConfigFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val source = "CarrierConfigManager.getConfigForSubId()"
    // Fetched once for all rows. Null with no SIM: for subscription -1 Android returns its generic defaults,
    // which would read as the carrier's own settings.
    val bundle by lazy {
        val subId = SubscriptionManager.getDefaultSubscriptionId()
        if (subId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) return@lazy null
        val ccm = context.getSystemService(CarrierConfigManager::class.java) ?: error(s(R.string.cell_no_carrier_config))
        (if (Build.VERSION.SDK_INT >= 34) ccm.getConfigForSubId(subId, *carrierKeys.toTypedArray()) else ccm.getConfigForSubId(subId))
            ?: error(s(R.string.cell_config_none))
    }
    val rows = mutableListOf<Field>()
    rows += field("cell.carrier_config.count", s(R.string.cell_config_count), source, access = cellAccessPhone, sensitive = true) {
        cellGated(context, CELL_PHONE_STATE) { bundle?.size() ?: FieldValue.Unavailable(s(R.string.cell_config_no_sim)) }
    }
    for (key in carrierKeys) {
        rows += field("cell.carrier_config.$key", s(R.string.cell_row, s(R.string.cell_config_key), key), source, access = cellAccessPhone, sensitive = true) {
            cellGated(context, CELL_PHONE_STATE) {
                val b: PersistableBundle = bundle ?: return@cellGated FieldValue.Unavailable(s(R.string.cell_config_no_sim))
                if (!b.containsKey(key)) FieldValue.Unavailable(s(R.string.cell_config_missing)) else b.get(key).let { if (it is IntArray) it.joinToString(", ") else it }
            }
        }
    }
    return rows
}

/** Telecom reads: the first group needs no permission, the rest READ_PHONE_STATE. getPhoneAccountHandle is in the privileged rows. */
private fun cellTelecomFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    fun telecom() = context.getSystemService(TelecomManager::class.java) ?: error(s(R.string.cell_no_telecom))
    fun handles(list: List<PhoneAccountHandle>?): Any? =
        list?.map { "${it.componentName.packageName} / ${it.id}" }?.ifEmpty { null }
    val user = Stability.USER_CHANGEABLE
    val src = "TelecomManager"
    val rows = mutableListOf<Field>()
    rows += field("cell.telecom.default_dialer", s(R.string.cell_telecom_dialer), "$src.getDefaultDialerPackage()", stability = user, minSdk = 23) { telecom().defaultDialerPackage }
    rows += field("cell.telecom.system_dialer", s(R.string.cell_telecom_system_dialer), "$src.getSystemDialerPackage()", stability = Stability.PERMANENT_HARDWARE, minSdk = 29) { telecom().systemDialerPackage }
    rows += field("cell.telecom.sim_call_manager", s(R.string.cell_telecom_sim_manager), "$src.getSimCallManager()", stability = user, minSdk = 23) {
        telecom().simCallManager?.let { "${it.componentName.packageName} / ${it.id}" }
    }
    rows += field("cell.telecom.capable_accounts", s(R.string.cell_telecom_accounts), "$src.getCallCapablePhoneAccounts()", access = cellAccessPhone, sensitive = true, stability = user, minSdk = 23) {
        cellGated(context, CELL_PHONE_STATE) { handles(telecom().callCapablePhoneAccounts) }
    }
    rows += field("cell.telecom.self_managed_accounts", s(R.string.cell_telecom_self_managed), "$src.getSelfManagedPhoneAccounts()", access = cellAccessPhone, sensitive = true, stability = user, minSdk = 26) {
        cellGated(context, CELL_PHONE_STATE) { handles(telecom().selfManagedPhoneAccounts) }
    }
    rows += field("cell.telecom.in_call", s(R.string.cell_telecom_in_call), "$src.isInCall()", access = cellAccessPhone, sensitive = true) {
        cellGated(context, CELL_PHONE_STATE) { telecom().isInCall }
    }
    rows += field("cell.telecom.in_managed_call", s(R.string.cell_telecom_in_managed_call), "$src.isInManagedCall()", access = cellAccessPhone, sensitive = true, minSdk = 26) {
        cellGated(context, CELL_PHONE_STATE) { telecom().isInManagedCall }
    }
    rows += field("cell.telecom.tty_supported", s(R.string.cell_telecom_tty), "$src.isTtySupported()", access = cellAccessPhone, minSdk = 28) {
        cellGated(context, CELL_PHONE_STATE) { telecom().isTtySupported }
    }
    return rows
}
