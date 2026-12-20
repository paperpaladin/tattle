// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import android.telephony.SignalStrength
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

/**
 * TelephonyManager.getSignalStrength() (API 28) needs no permission. From API 29 it lists one
 * CellSignalStrength per radio technology the modem reports. The dBm of an LTE entry is the RSRP, and of an NR
 * entry the SS-RSRP. A modem that has reported nothing yet gives null, shown as unavailable. The signal of the
 * serving cell shows roughly how far the phone is from its tower, so it is not marked sensitive but the
 * explanation says what it can be used for.
 */
internal fun cellSignalFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val source = "TelephonyManager.getSignalStrength()"
    val rows = mutableListOf<Field>()
    rows += field("cell.signal.level", s(R.string.cell_signal_level), source, minSdk = 28) {
        cellTm(context).signalStrength?.level?.let { cellLevelText(it) }
    }
    rows += field("cell.signal.timestamp", s(R.string.cell_signal_time), "SignalStrength.getTimestampMillis()", minSdk = 30) {
        cellTm(context).signalStrength?.timestampMillis?.let { FieldValue.Ok(it.toString(), "ms since boot") }
    }
    // One block per radio technology in the signal strength. API 29 and later only.
    val strength: SignalStrength? = try {
        if (Build.VERSION.SDK_INT >= 28) cellTm(context).signalStrength else null
    } catch (t: Throwable) {
        return rows + field("cell.signal.rat_count", s(R.string.cell_signal_rats), source, minSdk = 28) { throw t }
    }
    val list = if (Build.VERSION.SDK_INT >= 29) strength?.cellSignalStrengths.orEmpty() else emptyList()
    rows += field("cell.signal.rat_count", s(R.string.cell_signal_rats), "SignalStrength.getCellSignalStrengths()", minSdk = 29) {
        if (strength == null) FieldValue.Unavailable(s(R.string.cell_signal_none)) else list.size
    }
    list.forEachIndexed { i, c ->
        val rat = cellRatName(c.javaClass.simpleName)
        val id = "cell.signal.$i.${rat.lowercase().replace("-", "")}"
        fun label(what: Int) = s(R.string.cell_row, s(what), "$i, $rat")
        rows += field("$id.dbm", label(R.string.cell_signal_dbm), "CellSignalStrength.getDbm()") {
            cellNum(c.dbm)?.let { FieldValue.Ok(it, "dBm") } ?: FieldValue.Unavailable(s(R.string.cell_unset))
        }
        rows += field("$id.asu", label(R.string.cell_signal_asu), "CellSignalStrength.getAsuLevel()") {
            cellNum(c.asuLevel)?.let { FieldValue.Ok(it, "ASU") } ?: FieldValue.Unavailable(s(R.string.cell_unset))
        }
        rows += field("$id.level", label(R.string.cell_signal_level), "CellSignalStrength.getLevel()") { cellLevelText(c.level) }
    }
    rows += field("cell.explanation.signal", s(R.string.cell_explain_signal_label), source) { s(R.string.explain_cell_signal) }
    return rows
}
