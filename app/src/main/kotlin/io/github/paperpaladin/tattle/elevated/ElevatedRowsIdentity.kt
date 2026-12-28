// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

/**
 * Hardware and SIM identifiers, each through its own route and labelled with it: the iphonesubinfo transaction
 * (the code depends on the Android release, see PhoneSubInfo.kt), then the routes that need no code. Every row
 * is sensitive. A release whose code is not in the table gets a row saying so.
 */
internal fun identityRows(run: ElevatedRun): List<Field> {
    val context = run.context
    val sdk = Build.VERSION.SDK_INT

    fun viaServiceCall(id: String, label: String, kind: String, slot: Int, stability: Stability): Field {
        val command = phoneCallCommand(sdk, kind, slot)
        return run.row(id, label, command ?: "service call iphonesubinfo", stability, sensitive = true) {
            if (command == null) {
                FieldValue.Unavailable(context.getString(R.string.elevated_id_code_unknown, Build.VERSION.RELEASE, sdk))
            } else {
                val value = decodeServiceCallString(run.text(command)) ?: return@row FieldValue.Unavailable(context.getString(R.string.elevated_id_null))
                // The value itself is not shown when it fails the check: it may be another identifier.
                if (phoneIdentifierLooksRight(kind, value)) value else FieldValue.Unavailable(context.getString(R.string.elevated_id_wrong_shape))
            }
        }
    }

    fun viaCommand(id: String, label: String, command: String, stability: Stability): Field =
        run.row(id, label, command, stability, sensitive = true) {
            run.text(command).trim().ifEmpty { FieldValue.Unavailable("empty") }
        }

    return listOf(
        viaServiceCall("elevated.id.imei.0", context.getString(R.string.elevated_id_imei, 0), "imei", 0, Stability.PERMANENT_HARDWARE),
        viaServiceCall("elevated.id.imei.1", context.getString(R.string.elevated_id_imei, 1), "imei", 1, Stability.PERMANENT_HARDWARE),
        viaServiceCall("elevated.id.imsi", context.getString(R.string.elevated_id_imsi), "imsi", 0, Stability.USER_CHANGEABLE),
        viaServiceCall("elevated.id.iccid", context.getString(R.string.elevated_id_iccid), "iccid", 0, Stability.USER_CHANGEABLE),
        viaServiceCall("elevated.id.number", context.getString(R.string.elevated_id_number), "number", 0, Stability.USER_CHANGEABLE),
        run.row("elevated.id.dumpsys_iphonesubinfo", context.getString(R.string.elevated_id_dumpsys), "dumpsys iphonesubinfo", Stability.USER_CHANGEABLE, sensitive = true) {
            // Whether this service prints anything on a given release is not documented, so the first lines are shown as they are.
            firstLines(run.text("dumpsys iphonesubinfo"), 5).first.ifEmpty { FieldValue.Unavailable("the service printed nothing") }
        },
        viaCommand("elevated.id.serial", context.getString(R.string.elevated_id_serial, "ro.serialno"), "getprop ro.serialno", Stability.PERMANENT_HARDWARE),
        viaCommand("elevated.id.serial_boot", context.getString(R.string.elevated_id_serial, "ro.boot.serialno"), "getprop ro.boot.serialno", Stability.PERMANENT_HARDWARE),
        viaCommand("elevated.id.android_id", context.getString(R.string.elevated_id_android_id), "settings get secure android_id", Stability.UNTIL_FACTORY_RESET),
    )
}
