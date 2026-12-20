// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import android.telephony.TelephonyManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * Everything the reference says READ_BASIC_PHONE_STATE unlocks. It is a normal permission from API 33, so it
 * is granted at install with no prompt. The manifest of this app did not declare it when this file was
 * written: until it does, each row shows the SecurityException the system throws. Before API 33 the
 * permission does not exist and the same reads need the runtime READ_PHONE_STATE, so the rows also show a
 * refusal there. The spec lists these under the runtime READ_PHONE_STATE; the documentation says otherwise.
 */
@Suppress("DEPRECATION")
internal fun cellBasicPhoneStateFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    fun tm() = cellTm(context)
    val user = Stability.USER_CHANGEABLE
    val rows = mutableListOf<Field>()

    rows += field("cell.basic.data_network_type", s(R.string.cell_basic_data_type), "TelephonyManager.getDataNetworkType()", access = cellAccessBasic, sensitive = true, stability = user, minSdk = 24) {
        tm().dataNetworkType.let { "${cellNetworkTypeName(it)} ($it)" }
    }
    rows += field("cell.basic.voice_network_type", s(R.string.cell_basic_voice_type), "TelephonyManager.getVoiceNetworkType()", access = cellAccessBasic, sensitive = true, stability = user, minSdk = 24) {
        tm().voiceNetworkType.let { "${cellNetworkTypeName(it)} ($it)" }
    }
    // The last two digits of the IMEI SV are the software version of the modem firmware, so it changes with updates.
    rows += field("cell.basic.imei_sv", s(R.string.cell_basic_imei_sv), "TelephonyManager.getDeviceSoftwareVersion()", access = cellAccessBasic, sensitive = true, stability = user) {
        tm().deviceSoftwareVersion
    }
    rows += field("cell.basic.multi_sim", s(R.string.cell_basic_multi_sim), "TelephonyManager.isMultiSimSupported()", access = cellAccessBasic, stability = Stability.PERMANENT_HARDWARE, minSdk = 29) {
        tm().isMultiSimSupported.let { "${cellMultiSimName(it)} ($it)" }
    }
    for (slot in 0 until runCatching { cellSlotCount(tm()) }.getOrDefault(1)) {
        rows += field("cell.basic.modem_enabled.slot$slot", s(R.string.cell_row, s(R.string.cell_basic_modem_enabled), s(R.string.cell_slot, slot)),
            "TelephonyManager.isModemEnabledForSlot($slot)", access = cellAccessBasic, stability = user, minSdk = 30) {
            tm().isModemEnabledForSlot(slot)
        }
    }
    // isPremiumCapabilityAvailableForPurchase is API 34 in api-versions.xml (the audit says 33). The premium capability 34 is PREMIUM_CAPABILITY_PRIORITIZE_LATENCY, the only one in the reference.
    rows += field("cell.basic.premium_capability", s(R.string.cell_basic_premium), "TelephonyManager.isPremiumCapabilityAvailableForPurchase(34)", access = cellAccessBasic, minSdk = 34) {
        tm().isPremiumCapabilityAvailableForPurchase(TelephonyManager.PREMIUM_CAPABILITY_PRIORITIZE_LATENCY)
    }
    // The default eUICC card id and this TelephonyManager's card information. SIM card information is the list of
    // cards (physical and eSIM) with their slots. Identifiers of the cards that need privileges come back empty.
    rows += field("cell.basic.card_id_default_euicc", s(R.string.cell_basic_card_default), "TelephonyManager.getCardIdForDefaultEuicc()", sensitive = true, stability = Stability.PERMANENT_HARDWARE, minSdk = 29) {
        tm().cardIdForDefaultEuicc
    }
    val cards = try {
        if (Build.VERSION.SDK_INT >= 29) tm().uiccCardsInfo else null
    } catch (t: Throwable) {
        rows += field("cell.basic.cards.count", s(R.string.cell_basic_cards), "TelephonyManager.getUiccCardsInfo()", access = cellAccessBasic, minSdk = 29) { throw t }
        null
    }
    if (cards != null || Build.VERSION.SDK_INT < 29) {
        rows += field("cell.basic.cards.count", s(R.string.cell_basic_cards), "TelephonyManager.getUiccCardsInfo()", access = cellAccessBasic, stability = user, minSdk = 29) { cards?.size }
    }
    cards?.forEachIndexed { i, c ->
        fun label(what: Int) = s(R.string.cell_row, s(what), s(R.string.cell_card, i))
        val id = "cell.basic.card.$i"
        val src = "UiccCardInfo"
        rows += field("$id.card_id", label(R.string.cell_basic_card_id), "$src.getCardId()", access = cellAccessBasic, sensitive = true, stability = Stability.PERMANENT_HARDWARE, minSdk = 29) { c.cardId }
        rows += field("$id.euicc", label(R.string.cell_basic_card_euicc), "$src.isEuicc()", access = cellAccessBasic, stability = Stability.PERMANENT_HARDWARE, minSdk = 29) { c.isEuicc }
        rows += field("$id.removable", label(R.string.cell_basic_card_removable), "$src.isRemovable()", access = cellAccessBasic, stability = Stability.PERMANENT_HARDWARE, minSdk = 29) { c.isRemovable }
        rows += field("$id.slot", label(R.string.cell_basic_card_slot), "$src.getPhysicalSlotIndex()", access = cellAccessBasic, stability = Stability.PERMANENT_HARDWARE, minSdk = 33) { c.physicalSlotIndex }
        rows += field("$id.ports", label(R.string.cell_basic_card_ports), "$src.getPorts()", access = cellAccessBasic, stability = Stability.PERMANENT_HARDWARE, minSdk = 33) { c.ports.size }
        rows += field("$id.multiple_profiles", label(R.string.cell_basic_card_profiles), "$src.isMultipleEnabledProfilesSupported()", access = cellAccessBasic, stability = Stability.PERMANENT_HARDWARE, minSdk = 33) { c.isMultipleEnabledProfilesSupported }
        // The EID and ICCID of a card are redacted for an ordinary app; the getters are shown to prove it.
        rows += field("$id.eid", label(R.string.cell_basic_card_eid), "$src.getEid()", access = cellAccessBasic, sensitive = true, stability = Stability.PERMANENT_HARDWARE, minSdk = 29) {
            c.eid ?: FieldValue.Unavailable(s(R.string.cell_redacted))
        }
        rows += field("$id.iccid", label(R.string.cell_basic_card_iccid), "$src.getIccId()", access = cellAccessBasic, sensitive = true, stability = user, minSdk = 29) {
            c.iccId.takeUnless { it.isNullOrEmpty() } ?: FieldValue.Unavailable(s(R.string.cell_redacted))
        }
    }
    rows += field("cell.explanation.basic", s(R.string.cell_explain_basic_label), "Manifest.permission.READ_BASIC_PHONE_STATE") { s(R.string.explain_cell_basic) }
    return rows
}
