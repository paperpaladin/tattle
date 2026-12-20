// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * The active subscriptions, one block per SIM or eSIM profile. SubscriptionManager.getActiveSubscriptionInfoList()
 * needs the runtime READ_PHONE_STATE. Without it the list cannot be built, so a single row asks for the permission.
 * The number is read through SubscriptionManager.getPhoneNumber(subId) (API 33), which needs READ_PHONE_NUMBERS;
 * SubscriptionInfo.getNumber() is deprecated and, for an app that targets 30 or later, returns an empty string.
 * Everything here identifies the user's SIM or reveals the carrier, so every row is sensitive. The subscription id
 * is stable for a SIM until a factory reset.
 */
@Suppress("DEPRECATION")
internal fun cellSubscriptionFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val sm = { context.getSystemService(SubscriptionManager::class.java) ?: error(s(R.string.cell_no_subscription_manager)) }
    val rows = mutableListOf<Field>()
    val source = "SubscriptionManager.getActiveSubscriptionInfoList()"
    rows += field("cell.subscriptions.active_count", s(R.string.cell_subs_count), "SubscriptionManager.getActiveSubscriptionInfoCount()", access = cellAccessPhone, sensitive = true, stability = Stability.USER_CHANGEABLE) {
        cellGated(context, CELL_PHONE_STATE) { sm().activeSubscriptionInfoCount }
    }
    if (!cellGranted(context, CELL_PHONE_STATE)) {
        rows += field("cell.subscriptions.list", s(R.string.cell_subs_list), source, access = cellAccessPhone, sensitive = true) {
            FieldValue.NeedsPermission(CELL_PHONE_STATE)
        }
        rows += cellSubscriptionExplanation(context)
        return rows
    }
    val list: List<SubscriptionInfo> = try {
        sm().activeSubscriptionInfoList.orEmpty()
    } catch (t: Throwable) {
        rows += field("cell.subscriptions.list", s(R.string.cell_subs_list), source, access = cellAccessPhone, sensitive = true) { throw t }
        rows += cellSubscriptionExplanation(context)
        return rows
    }
    rows += field("cell.subscriptions.list", s(R.string.cell_subs_list), source, access = cellAccessPhone, sensitive = true) {
        list.size.takeIf { it > 0 } ?: FieldValue.Unavailable(s(R.string.cell_none))
    }
    list.forEachIndexed { i, sub ->
        val id = "cell.subscription.$i"
        val tag = s(R.string.cell_subs_tag, i, sub.subscriptionId)
        val perm = cellAccessPhone
        fun lab(what: Int) = s(R.string.cell_row, s(what), tag)
        val stab = Stability.UNTIL_FACTORY_RESET
        rows += field("$id.id", lab(R.string.cell_subs_id), "SubscriptionInfo.getSubscriptionId()", access = perm, sensitive = true, stability = stab) { sub.subscriptionId }
        rows += field("$id.slot", lab(R.string.cell_subs_slot), "SubscriptionInfo.getSimSlotIndex()", access = perm, sensitive = true) { sub.simSlotIndex }
        rows += field("$id.display_name", lab(R.string.cell_subs_display), "SubscriptionInfo.getDisplayName()", access = perm, sensitive = true, stability = Stability.USER_CHANGEABLE) { sub.displayName?.toString() }
        rows += field("$id.carrier_name", lab(R.string.cell_subs_carrier), "SubscriptionInfo.getCarrierName()", access = perm, sensitive = true, stability = Stability.USER_CHANGEABLE) { sub.carrierName?.toString() }
        // The number needs READ_PHONE_NUMBERS on its own. READ_PHONE_STATE alone does not unlock it for an app targeting 30 or later.
        rows += field("$id.number", lab(R.string.cell_subs_number), "SubscriptionManager.getPhoneNumber(${sub.subscriptionId})", access = cellAccessNumbers, sensitive = true, stability = Stability.USER_CHANGEABLE, minSdk = 33) {
            cellGated(context, CELL_PHONE_NUMBERS) { sm().getPhoneNumber(sub.subscriptionId) }
        }
        rows += field("$id.mcc_mnc", lab(R.string.cell_subs_plmn), "SubscriptionInfo.getMccString(), getMncString()", access = perm, sensitive = true, stability = Stability.USER_CHANGEABLE, minSdk = 29) {
            val mcc = sub.mccString
            val mnc = sub.mncString
            if (mcc == null || mnc == null) null else "MCC $mcc, MNC $mnc"
        }
        rows += field("$id.country", lab(R.string.cell_subs_country), "SubscriptionInfo.getCountryIso()", access = perm, sensitive = true) { sub.countryIso }
        rows += field("$id.carrier_id", lab(R.string.cell_subs_carrier_id), "SubscriptionInfo.getCarrierId()", access = perm, sensitive = true, minSdk = 29) { sub.carrierId }
        rows += field("$id.embedded", lab(R.string.cell_subs_embedded), "SubscriptionInfo.isEmbedded()", access = perm, sensitive = true, minSdk = 28) { sub.isEmbedded }
        rows += field("$id.opportunistic", lab(R.string.cell_subs_opportunistic), "SubscriptionInfo.isOpportunistic()", access = perm, sensitive = true, minSdk = 29) { sub.isOpportunistic }
        rows += field("$id.card_id", lab(R.string.cell_subs_card), "SubscriptionInfo.getCardId()", access = perm, sensitive = true, minSdk = 29) { sub.cardId }
        rows += field("$id.port_index", lab(R.string.cell_subs_port), "SubscriptionInfo.getPortIndex()", access = perm, sensitive = true, minSdk = 33) { sub.portIndex }
        rows += field("$id.type", lab(R.string.cell_subs_type), "SubscriptionInfo.getSubscriptionType()", access = perm, sensitive = true, minSdk = 29) {
            sub.subscriptionType.let { "${cellSubscriptionTypeName(it)} ($it)" }
        }
        rows += field("$id.usage_setting", lab(R.string.cell_subs_usage), "SubscriptionInfo.getUsageSetting()", access = perm, sensitive = true, minSdk = 33) {
            sub.usageSetting.let { "${cellUsageSettingName(it)} ($it)" }
        }
        rows += field("$id.group_uuid", lab(R.string.cell_subs_group), "SubscriptionInfo.getGroupUuid()", access = perm, sensitive = true, stability = stab, minSdk = 29) {
            sub.groupUuid?.toString() ?: FieldValue.Unavailable(s(R.string.cell_subs_no_group))
        }
        rows += field("$id.data_roaming", lab(R.string.cell_subs_roaming), "SubscriptionInfo.getDataRoaming()", access = perm, sensitive = true) {
            if (sub.dataRoaming == SubscriptionManager.DATA_ROAMING_ENABLE) "enabled" else "disabled"
        }
        // The ICCID is redacted for an app that targets 29 or later without carrier privileges; the row shows what comes back.
        rows += field("$id.iccid", lab(R.string.cell_subs_iccid), "SubscriptionInfo.getIccId()", access = perm, sensitive = true, stability = Stability.USER_CHANGEABLE) {
            sub.iccId.takeUnless { it.isNullOrEmpty() } ?: FieldValue.Unavailable(s(R.string.cell_redacted))
        }
        rows += field("$id.service_capabilities", lab(R.string.cell_subs_capabilities), "SubscriptionInfo.getServiceCapabilities()", access = perm, sensitive = true, minSdk = 35) {
            sub.serviceCapabilities.joinToString(", ").ifEmpty { null }
        }
        rows += field("$id.only_ntn", lab(R.string.cell_subs_ntn), "SubscriptionInfo.isOnlyNonTerrestrialNetwork()", access = perm, sensitive = true, minSdk = 35) { sub.isOnlyNonTerrestrialNetwork }
    }
    rows += cellSubscriptionExplanation(context)
    return rows
}

private fun cellSubscriptionExplanation(context: Context): Field =
    field("cell.explanation.subscriptions", context.getString(R.string.cell_explain_subs_label), "SubscriptionManager.getActiveSubscriptionInfoList()") {
        context.getString(R.string.explain_cell_subs)
    }
