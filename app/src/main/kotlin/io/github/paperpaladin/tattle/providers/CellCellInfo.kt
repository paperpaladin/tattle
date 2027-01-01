// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import android.telephony.CellIdentity
import android.telephony.CellInfo
import android.telephony.CellInfoCdma
import android.telephony.CellSignalStrength
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoTdscdma
import android.telephony.CellInfoWcdma
import android.telephony.CellIdentityCdma
import android.telephony.CellIdentityGsm
import android.telephony.CellIdentityLte
import android.telephony.CellIdentityNr
import android.telephony.CellIdentityTdscdma
import android.telephony.CellIdentityWcdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthWcdma
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

private const val MAX_CELLS = 12

/**
 * TelephonyManager.getAllCellInfo() (API 17) needs ACCESS_FINE_LOCATION, and on Android 9 and later it returns
 * an empty list while the device location switch is off. The cells the phone can hear, with their identities,
 * are location data: a public database maps a cell id to a place. So every row is sensitive.
 * Without the permission only one row is shown, asking for it. At most 12 cells are listed.
 */
@Suppress("DEPRECATION")
internal fun cellCellInfoFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val source = "TelephonyManager.getAllCellInfo()"
    val explain = field("cell.explanation.cells", s(R.string.cell_explain_cells_label), source) { s(R.string.explain_cell_cells) }
    if (!cellGranted(context, CELL_FINE_LOCATION)) {
        return listOf(field("cell.cells.count", s(R.string.cell_cells_count), source, access = cellAccessFine, sensitive = true) { FieldValue.NeedsPermission(CELL_FINE_LOCATION) }, explain)
    }
    val cells: List<CellInfo> = try {
        cellTm(context).allCellInfo.orEmpty()
    } catch (t: Throwable) {
        return listOf(field("cell.cells.count", s(R.string.cell_cells_count), source, access = cellAccessFine, sensitive = true) { throw t }, explain)
    }
    val rows = mutableListOf<Field>()
    rows += field("cell.cells.count", s(R.string.cell_cells_count), source, access = cellAccessFine, sensitive = true) {
        cells.size.takeIf { it > 0 } ?: FieldValue.Unavailable(s(R.string.cell_cells_empty))
    }
    cells.take(MAX_CELLS).forEachIndexed { i, info ->
        val rat = cellRatName(info.javaClass.simpleName)
        val tag = "$i, $rat"
        val prefix = "cell.cells.$i.${rat.lowercase().replace("-", "")}"
        fun row(key: String, label: Int, src: String, read: () -> Any?) =
            field("$prefix.$key", s(R.string.cell_row, s(label), tag), src, access = cellAccessFine, sensitive = true, read = read)
        fun num(value: Int, unit: String? = null): Any? = cellNum(value)?.let { FieldValue.Ok(it, unit) } ?: FieldValue.Unavailable(s(R.string.cell_unset))
        fun plmn(mcc: String?, mnc: String?): Any? = if (mcc == null || mnc == null) null else "MCC $mcc, MNC $mnc"

        rows += row("registered", R.string.cell_cell_registered, "CellInfo.isRegistered()") { info.isRegistered }
        rows += row("connection", R.string.cell_cell_connection, "CellInfo.getCellConnectionStatus()") {
            cellApi(28) { info.cellConnectionStatus.let { "${cellConnectionStatusName(it)} ($it)" } }
        }
        rows += row("age", R.string.cell_cell_age, "CellInfo.getTimestampMillis()") {
            cellApi(30) { FieldValue.Ok(info.timestampMillis.toString(), "ms since boot") }
        }
        val ident: CellIdentity? = when {
            info is CellInfoLte -> info.cellIdentity
            info is CellInfoGsm -> info.cellIdentity
            info is CellInfoWcdma -> info.cellIdentity
            info is CellInfoCdma -> info.cellIdentity
            Build.VERSION.SDK_INT >= 29 && info is CellInfoNr -> info.cellIdentity
            Build.VERSION.SDK_INT >= 29 && info is CellInfoTdscdma -> info.cellIdentity
            else -> null
        }
        rows += row("operator_long", R.string.cell_cell_op_long, "CellIdentity.getOperatorAlphaLong()") { cellApi(28) { ident?.operatorAlphaLong } }
        rows += row("operator_short", R.string.cell_cell_op_short, "CellIdentity.getOperatorAlphaShort()") { cellApi(28) { ident?.operatorAlphaShort } }
        when {
            info is CellInfoLte -> {
                val id: CellIdentityLte = info.cellIdentity
                rows += row("plmn", R.string.cell_cell_plmn, "CellIdentityLte.getMccString()") { cellApi(28) { plmn(id.mccString, id.mncString) } }
                rows += row("ci", R.string.cell_cell_ci, "CellIdentityLte.getCi()") { num(id.ci) }
                rows += row("pci", R.string.cell_cell_pci, "CellIdentityLte.getPci()") { num(id.pci) }
                rows += row("tac", R.string.cell_cell_tac, "CellIdentityLte.getTac()") { num(id.tac) }
                rows += row("earfcn", R.string.cell_cell_earfcn, "CellIdentityLte.getEarfcn()") { cellApi(24) { num(id.earfcn, "EARFCN") } }
                rows += row("bandwidth", R.string.cell_cell_bandwidth, "CellIdentityLte.getBandwidth()") { cellApi(28) { num(id.bandwidth, "kHz") } }
                rows += row("bands", R.string.cell_cell_bands, "CellIdentityLte.getBands()") { cellApi(30) { cellBandsText(id.bands) } }
                val sig: CellSignalStrengthLte = info.cellSignalStrength
                rows += row("rsrp", R.string.cell_cell_rsrp, "CellSignalStrengthLte.getRsrp()") { cellApi(26) { num(sig.rsrp, "dBm") } }
                rows += row("rsrq", R.string.cell_cell_rsrq, "CellSignalStrengthLte.getRsrq()") { cellApi(26) { num(sig.rsrq, "dB") } }
                rows += row("rssnr", R.string.cell_cell_sinr, "CellSignalStrengthLte.getRssnr()") { cellApi(26) { num(sig.rssnr, "dB") } }
                rows += row("cqi", R.string.cell_cell_cqi, "CellSignalStrengthLte.getCqi()") { cellApi(26) { num(sig.cqi) } }
                rows += row("timing_advance", R.string.cell_cell_ta, "CellSignalStrengthLte.getTimingAdvance()") { num(sig.timingAdvance) }
            }
            Build.VERSION.SDK_INT >= 29 && info is CellInfoNr -> {
                val id = info.cellIdentity as CellIdentityNr
                rows += row("plmn", R.string.cell_cell_plmn, "CellIdentityNr.getMccString()") { plmn(id.mccString, id.mncString) }
                rows += row("nci", R.string.cell_cell_nci, "CellIdentityNr.getNci()") { cellNum(id.nci)?.let { FieldValue.Ok(it) } ?: FieldValue.Unavailable(s(R.string.cell_unset)) }
                rows += row("pci", R.string.cell_cell_pci, "CellIdentityNr.getPci()") { num(id.pci) }
                rows += row("tac", R.string.cell_cell_tac, "CellIdentityNr.getTac()") { num(id.tac) }
                rows += row("nrarfcn", R.string.cell_cell_nrarfcn, "CellIdentityNr.getNrarfcn()") { num(id.nrarfcn, "NR-ARFCN") }
                rows += row("bands", R.string.cell_cell_bands, "CellIdentityNr.getBands()") { cellApi(30) { cellBandsText(id.bands) } }
                val sig = info.cellSignalStrength as CellSignalStrengthNr
                rows += row("ss_rsrp", R.string.cell_cell_rsrp, "CellSignalStrengthNr.getSsRsrp()") { num(sig.ssRsrp, "dBm") }
                rows += row("ss_rsrq", R.string.cell_cell_rsrq, "CellSignalStrengthNr.getSsRsrq()") { num(sig.ssRsrq, "dB") }
                rows += row("ss_sinr", R.string.cell_cell_sinr, "CellSignalStrengthNr.getSsSinr()") { num(sig.ssSinr, "dB") }
            }
            info is CellInfoGsm -> {
                val id: CellIdentityGsm = info.cellIdentity
                rows += row("plmn", R.string.cell_cell_plmn, "CellIdentityGsm.getMccString()") { cellApi(28) { plmn(id.mccString, id.mncString) } }
                rows += row("lac", R.string.cell_cell_lac, "CellIdentityGsm.getLac()") { num(id.lac) }
                rows += row("cid", R.string.cell_cell_cid, "CellIdentityGsm.getCid()") { num(id.cid) }
                rows += row("arfcn", R.string.cell_cell_arfcn, "CellIdentityGsm.getArfcn()") { cellApi(24) { num(id.arfcn, "ARFCN") } }
                rows += row("bsic", R.string.cell_cell_bsic, "CellIdentityGsm.getBsic()") { cellApi(24) { num(id.bsic) } }
                val sig: CellSignalStrengthGsm = info.cellSignalStrength
                rows += row("ta", R.string.cell_cell_ta, "CellSignalStrengthGsm.getTimingAdvance()") { cellApi(26) { num(sig.timingAdvance) } }
            }
            info is CellInfoWcdma -> {
                val id: CellIdentityWcdma = info.cellIdentity
                rows += row("plmn", R.string.cell_cell_plmn, "CellIdentityWcdma.getMccString()") { cellApi(28) { plmn(id.mccString, id.mncString) } }
                rows += row("lac", R.string.cell_cell_lac, "CellIdentityWcdma.getLac()") { num(id.lac) }
                rows += row("cid", R.string.cell_cell_cid, "CellIdentityWcdma.getCid()") { num(id.cid) }
                rows += row("psc", R.string.cell_cell_psc, "CellIdentityWcdma.getPsc()") { num(id.psc) }
                rows += row("uarfcn", R.string.cell_cell_uarfcn, "CellIdentityWcdma.getUarfcn()") { cellApi(24) { num(id.uarfcn, "UARFCN") } }
                val sig: CellSignalStrengthWcdma = info.cellSignalStrength
                rows += row("ecno", R.string.cell_cell_ecno, "CellSignalStrengthWcdma.getEcNo()") { cellApi(30) { num(sig.ecNo, "dB") } }
            }
            Build.VERSION.SDK_INT >= 29 && info is CellInfoTdscdma -> {
                val id: CellIdentityTdscdma = info.cellIdentity
                rows += row("plmn", R.string.cell_cell_plmn, "CellIdentityTdscdma.getMccString()") { plmn(id.mccString, id.mncString) }
                rows += row("lac", R.string.cell_cell_lac, "CellIdentityTdscdma.getLac()") { num(id.lac) }
                rows += row("cid", R.string.cell_cell_cid, "CellIdentityTdscdma.getCid()") { num(id.cid) }
                rows += row("cpid", R.string.cell_cell_cpid, "CellIdentityTdscdma.getCpid()") { num(id.cpid) }
                rows += row("uarfcn", R.string.cell_cell_uarfcn, "CellIdentityTdscdma.getUarfcn()") { num(id.uarfcn, "UARFCN") }
            }
            info is CellInfoCdma -> {
                val id: CellIdentityCdma = info.cellIdentity
                rows += row("sid", R.string.cell_cell_sid, "CellIdentityCdma.getSystemId()") { num(id.systemId) }
                rows += row("nid", R.string.cell_cell_nid, "CellIdentityCdma.getNetworkId()") { num(id.networkId) }
                rows += row("bsid", R.string.cell_cell_bsid, "CellIdentityCdma.getBasestationId()") { num(id.basestationId) }
                // The CDMA base station position, in quarter-seconds of arc. This one is a coordinate, not just an identifier.
                rows += row("latitude", R.string.cell_cell_lat, "CellIdentityCdma.getLatitude()") { num(id.latitude, "1/4 arc-second") }
                rows += row("longitude", R.string.cell_cell_lon, "CellIdentityCdma.getLongitude()") { num(id.longitude, "1/4 arc-second") }
            }
        }
        // The generic signal values every technology has.
        // CellInfo.getCellSignalStrength() is API 30, so each technology's own getter is used.
        val sigAny: CellSignalStrength? = when {
            info is CellInfoLte -> info.cellSignalStrength
            info is CellInfoGsm -> info.cellSignalStrength
            info is CellInfoWcdma -> info.cellSignalStrength
            info is CellInfoCdma -> info.cellSignalStrength
            Build.VERSION.SDK_INT >= 29 && info is CellInfoNr -> info.cellSignalStrength
            Build.VERSION.SDK_INT >= 29 && info is CellInfoTdscdma -> info.cellSignalStrength
            else -> null
        }
        rows += row("dbm", R.string.cell_signal_dbm, "CellSignalStrength.getDbm()") { sigAny?.let { num(it.dbm, "dBm") } }
        rows += row("asu", R.string.cell_signal_asu, "CellSignalStrength.getAsuLevel()") { sigAny?.let { num(it.asuLevel, "ASU") } }
        rows += row("level", R.string.cell_signal_level, "CellSignalStrength.getLevel()") { sigAny?.let { cellLevelText(it.level) } }
    }
    if (cells.size > MAX_CELLS) {
        rows += field("cell.cells.more", s(R.string.cell_cells_more), source, access = cellAccessFine, sensitive = true) { context.resources.getQuantityString(R.plurals.cell_cells_more_text, cells.size - MAX_CELLS, cells.size - MAX_CELLS) }
    }
    rows += explain
    return rows
}
