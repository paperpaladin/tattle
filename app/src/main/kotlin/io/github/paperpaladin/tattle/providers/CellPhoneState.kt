// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.telephony.euicc.EuiccManager
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val MAX_NUMBERS = 40

/**
 * The reads that need the runtime READ_PHONE_STATE, each checked first so that an ungranted permission shows
 * "Grant to reveal" and not an exception, then the reads the spec files under it that really need a
 * privileged permission, which are attempted and show their refusal.
 */
@Suppress("DEPRECATION")
internal fun cellPhoneStateFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    fun tm() = cellTm(context)
    val user = Stability.USER_CHANGEABLE
    val rows = mutableListOf<Field>()
    fun phone(read: () -> Any?): Any? = cellGated(context, CELL_PHONE_STATE, read)

    rows += field("cell.phone_state.equivalent_plmns", s(R.string.cell_ps_equiv), "TelephonyManager.getEquivalentHomePlmns()", access = cellAccessPhone, sensitive = true, stability = user, minSdk = 31) {
        phone { tm().equivalentHomePlmns.map { cellPlmnText(it) ?: it }.ifEmpty { FieldValue.Unavailable(s(R.string.cell_none)) } }
    }
    rows += field("cell.phone_state.voicemail_number", s(R.string.cell_ps_voicemail), "TelephonyManager.getVoiceMailNumber()", access = cellAccessPhone, sensitive = true, stability = user) { phone { tm().voiceMailNumber } }
    rows += field("cell.phone_state.voicemail_tag", s(R.string.cell_ps_voicemail_tag), "TelephonyManager.getVoiceMailAlphaTag()", access = cellAccessPhone, sensitive = true, stability = user) { phone { tm().voiceMailAlphaTag } }
    rows += field("cell.phone_state.visual_voicemail", s(R.string.cell_ps_visual_voicemail), "TelephonyManager.getVisualVoicemailPackageName()", access = cellAccessPhone, sensitive = true, stability = user) { phone { tm().visualVoicemailPackageName } }
    rows += field("cell.phone_state.forbidden_plmns", s(R.string.cell_ps_forbidden), "TelephonyManager.getForbiddenPlmns()", access = cellAccessPhone, sensitive = true, stability = user, minSdk = 26) {
        phone { tm().forbiddenPlmns?.toList()?.map { cellPlmnText(it) ?: it }?.ifEmpty { FieldValue.Unavailable(s(R.string.cell_none)) } }
    }
    rows += field("cell.phone_state.group_id_level1", s(R.string.cell_ps_gid1), "TelephonyManager.getGroupIdLevel1()", access = cellAccessPhone, sensitive = true, stability = user) { phone { tm().groupIdLevel1 } }
    rows += field("cell.phone_state.preferred_opportunistic", s(R.string.cell_ps_opportunistic), "TelephonyManager.getPreferredOpportunisticDataSubscription()", access = cellAccessPhone, sensitive = true, stability = Stability.UNTIL_FACTORY_RESET, minSdk = 29) {
        phone { tm().preferredOpportunisticDataSubscription }
    }
    rows += field("cell.phone_state.euicc_memory", s(R.string.cell_ps_euicc_memory), "EuiccManager.getAvailableMemoryInBytes()", access = cellAccessPhone, minSdk = 35) {
        phone {
            val bytes = (context.getSystemService(EuiccManager::class.java) ?: error(s(R.string.cell_no_euicc_manager))).availableMemoryInBytes
            if (bytes < 0) FieldValue.Unavailable(s(R.string.cell_unset)) else FieldValue.Ok(bytes.toString(), "bytes")
        }
    }

    // getCallState() needs READ_PHONE_STATE only for apps that target API 31 or later (this app targets 37). An app
    // that targets 30 or lower reads whether the user is on a call with no permission at all.
    rows += field("cell.phone_state.call_state", s(R.string.cell_ps_call_state), "TelephonyManager.getCallState()", access = cellAccessPhone, sensitive = true) {
        phone { tm().callState.let { "${cellCallStateName(it)} ($it)" } }
    }
    rows += field("cell.phone_state.call_state_sub", s(R.string.cell_ps_call_state_sub), "TelephonyManager.getCallStateForSubscription()", access = cellAccessPhone, sensitive = true, minSdk = 31) {
        phone { tm().callStateForSubscription.let { "${cellCallStateName(it)} ($it)" } }
    }

    // Emergency numbers: counted and summarised. The list is the country's published numbers plus those from the SIM.
    @RequiresApi(29)
    fun list() = tm().emergencyNumberList.values.flatten()
    rows += field("cell.phone_state.emergency_count", s(R.string.cell_ps_emergency_count), "TelephonyManager.getEmergencyNumberList()", access = cellAccessPhone, sensitive = true, stability = user, minSdk = 29) {
        phone { list().size }
    }
    rows += field("cell.phone_state.emergency_numbers", s(R.string.cell_ps_emergency_numbers), "EmergencyNumber.getNumber()", access = cellAccessPhone, sensitive = true, stability = user, minSdk = 29) {
        phone {
            val numbers = list().map { it.number }.distinct().sorted()
            if (numbers.isEmpty()) FieldValue.Unavailable(s(R.string.cell_none))
            else numbers.take(MAX_NUMBERS).joinToString(", ") + if (numbers.size > MAX_NUMBERS) s(R.string.cell_more, numbers.size - MAX_NUMBERS) else ""
        }
    }
    rows += field("cell.phone_state.emergency_by_source", s(R.string.cell_ps_emergency_source), "EmergencyNumber.getEmergencyNumberSources()", access = cellAccessPhone, sensitive = true, stability = user, minSdk = 29) {
        phone { list().groupingBy { cellEmergencySources(it.emergencyNumberSources.fold(0) { a, b -> a or b }) }.eachCount().entries.joinToString("; ") { "${it.key}: ${it.value}" } }
    }
    rows += field("cell.phone_state.emergency_by_category", s(R.string.cell_ps_emergency_category), "EmergencyNumber.getEmergencyServiceCategories()", access = cellAccessPhone, sensitive = true, stability = user, minSdk = 29) {
        phone { list().groupingBy { cellEmergencyCategories(it.emergencyServiceCategories.fold(0) { a, b -> a or b }) }.eachCount().entries.joinToString("; ") { "${it.key}: ${it.value}" } }
    }

    // Privileged reads the spec files under READ_PHONE_STATE. They are attempted with no gate and show the refusal.
    // getNetworkSelectionMode and the two manual-selection reads need READ_PRECISE_PHONE_STATE or the privileged
    // permission; the others need READ_PRIVILEGED_PHONE_STATE (spec: READ_PHONE_STATE, which is wrong).
    rows += field("cell.privileged.network_selection_mode", s(R.string.cell_priv_selection_mode), "TelephonyManager.getNetworkSelectionMode()", access = cellAccessPrivileged, sensitive = true, stability = user, minSdk = 30) {
        tm().networkSelectionMode.let { "${cellSelectionModeName(it)} ($it)" }
    }
    rows += field("cell.privileged.manual_plmn", s(R.string.cell_priv_manual_plmn), "TelephonyManager.getManualNetworkSelectionPlmn()", access = cellAccessPrivileged, sensitive = true, stability = user, minSdk = 30) {
        tm().manualNetworkSelectionPlmn
    }
    rows += field("cell.privileged.manual_allowed", s(R.string.cell_priv_manual_allowed), "TelephonyManager.isManualNetworkSelectionAllowed()", access = cellAccessPrivileged, minSdk = 30) {
        tm().isManualNetworkSelectionAllowed
    }
    rows += field("cell.privileged.supported_radio_families", s(R.string.cell_priv_radio_families), "TelephonyManager.getSupportedRadioAccessFamily()", access = cellAccessPrivileged, stability = Stability.PERMANENT_HARDWARE, minSdk = 33) {
        cellNetworkTypeMask(tm().supportedRadioAccessFamily)
    }
    for ((reason, name) in listOf(0 to "user", 1 to "carrier")) {
        rows += field("cell.privileged.allowed_network_types.$name", s(R.string.cell_row, s(R.string.cell_priv_allowed_types), name),
            "TelephonyManager.getAllowedNetworkTypesForReason($reason)", access = cellAccessPrivileged, stability = user, minSdk = 33) {
            cellNetworkTypeMask(tm().getAllowedNetworkTypesForReason(reason))
        }
    }
    rows += field("cell.privileged.tty_mode", s(R.string.cell_priv_tty_mode), "TelephonyManager.getCurrentTtyMode()", access = cellAccessPrivileged, minSdk = 37) { tm().currentTtyMode }
    rows += field("cell.privileged.phone_account", s(R.string.cell_priv_phone_account), "TelephonyManager.getPhoneAccountHandle()", access = cellAccessPrivileged, sensitive = true, minSdk = 31) { tm().phoneAccountHandle }
    rows += field("cell.explanation.phone_state", s(R.string.cell_explain_phone_state_label), "Manifest.permission.READ_PHONE_STATE") { s(R.string.explain_cell_phone_state) }
    return rows
}
