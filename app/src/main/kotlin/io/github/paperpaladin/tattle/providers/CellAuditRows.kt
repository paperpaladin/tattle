// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.telephony.SmsManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Audit row 18 (docs/audit-status.md): the two READ_PHONE_STATE reads the cellular tab did not have.
// annotations.zip: both need READ_PHONE_STATE (getSmsCapacityOnIcc also accepts READ_PRIVILEGED_PHONE_STATE).

internal fun cellAuditRows(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        field(
            "cell.phone_state.multisim_reboot", s(R.string.audit_cell_multisim_reboot),
            "TelephonyManager.doesSwitchMultiSimConfigTriggerReboot(), API 29",
            access = cellAccessPhone, stability = Stability.PERMANENT_HARDWARE, minSdk = 29,
        ) { cellGated(context, CELL_PHONE_STATE) { cellTm(context).doesSwitchMultiSimConfigTriggerReboot() } },
        field(
            "cell.phone_state.sms_capacity", s(R.string.audit_cell_sms_capacity), "SmsManager.getSmsCapacityOnIcc(), API 31",
            access = cellAccessPhone, stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 31,
        ) {
            cellGated(context, CELL_PHONE_STATE) {
                val free = context.getSystemService(SmsManager::class.java).smsCapacityOnIcc
                if (free < 0) FieldValue.Unavailable(s(R.string.audit_cell_sms_unknown)) else free.toString()
            }
        },
    )
}
