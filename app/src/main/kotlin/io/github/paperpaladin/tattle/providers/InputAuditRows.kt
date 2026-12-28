// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import androidx.annotation.ChecksSdkIntAtLeast
import android.hardware.hid.HidManager
import android.hardware.serial.SerialManager
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

// Audit row 52 (docs/audit-status.md). One line adds this to inputTabFields():
//     ... + inputTabGroup(context, "audit") { inputAuditRows(context) }
//
// HidManager (API 37.1) and SerialManager (API 37.0) enumerate attached peripherals. In the framework
// manifest ACCESS_HID is internal|appop, so an ordinary app is expected to be refused. getPorts() has no
// annotation in annotations.zip, so its permission is not known and the attempt decides. Both calls only list.

// The HID classes are API 37.1. SDK_INT alone does not tell 37.0 from 37.1, so the full version is checked.
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES_FULL.CINNAMON_BUN_1)
private fun auditAtLeast371(): Boolean = Build.VERSION.SDK_INT >= 37 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.CINNAMON_BUN_1

internal fun inputAuditRows(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        field("input.hid.can_enumerate", s(R.string.audit_hid_can), "HidManager.canEnumerateDevices(), API 37.1", minSdk = 37) {
            if (!auditAtLeast371()) return@field FieldValue.Unavailable(s(R.string.audit_needs_371))
            (context.getSystemService(HidManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).canEnumerateDevices()
        },
        field(
            "input.hid.devices", s(R.string.audit_hid_devices), "HidManager.getDevices(), API 37.1, needs ACCESS_HID",
            access = Access.Shizuku, sensitive = true, minSdk = 37,
        ) {
            if (!auditAtLeast371()) return@field FieldValue.Unavailable(s(R.string.audit_needs_371))
            val manager = context.getSystemService(HidManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))
            manager.devices.map { d -> try { "${d.name} ${d.vendorId}:${d.productId}" } finally { d.close() } }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
        },
        field("input.serial.ports", s(R.string.audit_serial_ports), "SerialManager.getPorts(), API 37.0", sensitive = true, minSdk = 37) {
            val manager = context.getSystemService(SerialManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))
            manager.ports.map { "${it.name} ${it.vendorId}:${it.productId}" }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
        },
    )
}
