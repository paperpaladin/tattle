// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import android.telephony.ServiceState
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

/**
 * TelephonyManager.getServiceState() (API 26) needs READ_PHONE_STATE and a location permission; for an app that
 * targets 29 or later the location permission is the fine one (the Android 10 privacy page). Without both the
 * state cannot be read, so a single row asks for the first missing permission. The operator names and the
 * channel and bandwidth values reveal the serving cell, so every row is sensitive.
 */
@Suppress("DEPRECATION")
internal fun cellServiceFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val source = "TelephonyManager.getServiceState()"
    val needed = listOf(CELL_PHONE_STATE, CELL_FINE_LOCATION)
    val missing = needed.firstOrNull { !cellGranted(context, it) }
    val explain = field("cell.explanation.service", s(R.string.cell_explain_service_label), source) { s(R.string.explain_cell_service) }
    if (missing != null) {
        return listOf(
            field("cell.service.state", s(R.string.cell_service_state), source, access = cellAccessPhone, sensitive = true, minSdk = 26) { FieldValue.NeedsPermission(missing) },
            explain,
        )
    }
    val state: ServiceState? = try {
        cellTm(context).serviceState
    } catch (t: Throwable) {
        return listOf(field("cell.service.state", s(R.string.cell_service_state), source, access = cellAccessPhone, sensitive = true, minSdk = 26) { throw t }, explain)
    }
    val none = { FieldValue.Unavailable(s(R.string.cell_service_none)) }
    val rows = mutableListOf<Field>()
    val acc = cellAccessPhone
    rows += field("cell.service.state", s(R.string.cell_service_state), source, access = acc, sensitive = true, minSdk = 26) {
        state?.state?.let { "${cellServiceStateName(it)} ($it)" } ?: none()
    }
    rows += field("cell.service.roaming", s(R.string.cell_service_roaming), "ServiceState.getRoaming()", access = acc, sensitive = true, minSdk = 26) { state?.roaming ?: none() }
    rows += field("cell.service.operator_long", s(R.string.cell_service_op_long), "ServiceState.getOperatorAlphaLong()", access = acc, sensitive = true, minSdk = 26) { state?.operatorAlphaLong }
    rows += field("cell.service.operator_short", s(R.string.cell_service_op_short), "ServiceState.getOperatorAlphaShort()", access = acc, sensitive = true, minSdk = 26) { state?.operatorAlphaShort }
    rows += field("cell.service.operator_numeric", s(R.string.cell_service_op_numeric), "ServiceState.getOperatorNumeric()", access = acc, sensitive = true, minSdk = 26) {
        state?.operatorNumeric?.let { cellPlmnText(it) ?: it }
    }
    rows += field("cell.service.manual_selection", s(R.string.cell_service_manual), "ServiceState.getIsManualSelection()", access = acc, sensitive = true, minSdk = 26) { state?.isManualSelection ?: none() }
    rows += field("cell.service.searching", s(R.string.cell_service_searching), "ServiceState.isSearching()", access = acc, sensitive = true, minSdk = 30) { state?.isSearching ?: none() }
    rows += field("cell.service.channel", s(R.string.cell_service_channel), "ServiceState.getChannelNumber()", access = acc, sensitive = true, minSdk = 28) {
        state?.channelNumber?.let { cellNum(it) }?.let { FieldValue.Ok(it, "ARFCN") }
    }
    rows += field("cell.service.bandwidths", s(R.string.cell_service_bandwidths), "ServiceState.getCellBandwidths()", access = acc, sensitive = true, minSdk = 28) {
        state?.cellBandwidths?.takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { FieldValue.Ok(it, "kHz") }
    }
    rows += field("cell.service.duplex", s(R.string.cell_service_duplex), "ServiceState.getDuplexMode()", access = acc, sensitive = true, minSdk = 28) {
        state?.duplexMode?.let { "${cellDuplexName(it)} ($it)" }
    }
    rows += field("cell.service.ntn", s(R.string.cell_service_ntn), "ServiceState.isUsingNonTerrestrialNetwork()", access = acc, sensitive = true, minSdk = 35) { state?.isUsingNonTerrestrialNetwork ?: none() }

    // Network registration info: one entry per transport (cellular, Wi-Fi calling) and domain (voice, data).
    val infos = if (Build.VERSION.SDK_INT >= 30) state?.networkRegistrationInfoList.orEmpty() else emptyList()
    rows += field("cell.service.registrations", s(R.string.cell_service_regs), "ServiceState.getNetworkRegistrationInfoList()", access = acc, sensitive = true, minSdk = 30) { infos.size }
    infos.forEachIndexed { i, nri ->
        val id = "cell.service.registration.$i"
        fun lab(what: Int) = s(R.string.cell_row, s(what), s(R.string.cell_registration, i))
        val src = "NetworkRegistrationInfo"
        rows += field("$id.transport", lab(R.string.cell_reg_transport), "$src.getTransportType()", access = acc, sensitive = true, minSdk = 30) { nri.transportType.let { "${cellTransportName(it)} ($it)" } }
        rows += field("$id.domain", lab(R.string.cell_reg_domain), "$src.getDomain()", access = acc, sensitive = true, minSdk = 30) {
            // The domain is a bit mask: 1 circuit switched, 2 packet switched.
            listOf(1, 2).filter { nri.domain and it != 0 }.joinToString(", ") { cellDomainName(it) }.ifEmpty { "unknown (${nri.domain})" }
        }
        rows += field("$id.technology", lab(R.string.cell_reg_technology), "$src.getAccessNetworkTechnology()", access = acc, sensitive = true, minSdk = 30) {
            nri.accessNetworkTechnology.let { "${cellNetworkTypeName(it)} ($it)" }
        }
        rows += field("$id.registered", lab(R.string.cell_reg_registered), "$src.isRegistered()", access = acc, sensitive = true, minSdk = 30) { nri.isRegistered }
        rows += field("$id.roaming", lab(R.string.cell_reg_roaming), "$src.isRoaming()", access = acc, sensitive = true, minSdk = 30) { nri.isRoaming }
        rows += field("$id.plmn", lab(R.string.cell_reg_plmn), "$src.getRegisteredPlmn()", access = acc, sensitive = true, minSdk = 30) { nri.registeredPlmn?.let { cellPlmnText(it) ?: it } }
        rows += field("$id.reject_cause", lab(R.string.cell_reg_reject), "$src.getRejectCause()", access = acc, sensitive = true, minSdk = 35) { nri.rejectCause }
        rows += field("$id.services", lab(R.string.cell_reg_services), "$src.getAvailableServices()", access = acc, sensitive = true, minSdk = 30) {
            nri.availableServices.joinToString(", ") { cellServiceTypeName(it) }.ifEmpty { null }
        }
        rows += field("$id.cell_identity", lab(R.string.cell_reg_identity), "$src.getCellIdentity()", access = acc, sensitive = true, minSdk = 30) {
            nri.cellIdentity?.let { cellRatName(it.javaClass.simpleName) } ?: FieldValue.Unavailable(s(R.string.cell_reg_no_identity))
        }
        rows += field("$id.ntn", lab(R.string.cell_reg_ntn), "$src.isNonTerrestrialNetwork()", access = acc, sensitive = true, minSdk = 35) { nri.isNonTerrestrialNetwork }
    }
    rows += explain
    return rows
}
