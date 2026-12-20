// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.net.ConnectivityManager
import android.system.OsConstants
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.field
import java.net.InetSocketAddress

// Audit row 61 (docs/audit-status.md). One line adds this to networkFields():
//     ... + wifiFields(context) + networkAuditRows(context)
//
// ConnectivityManager.getConnectionOwnerUid (API 29) names the app that owns a TCP or UDP connection. The
// reference says it works only for a VPN app, and the platform raises SecurityException for any other
// caller. It is asked about a loopback pair that does not exist, so no real connection is looked up, and the
// refusal is the row.

internal fun networkAuditRows(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        field(
            "net.connection_owner_uid", s(R.string.audit_connection_owner),
            "ConnectivityManager.getConnectionOwnerUid(IPPROTO_TCP, 127.0.0.1:1, 127.0.0.1:2), API 29",
            access = Access.Shizuku, minSdk = 29,
        ) {
            val uid = context.getSystemService(ConnectivityManager::class.java)
                .getConnectionOwnerUid(OsConstants.IPPROTO_TCP, InetSocketAddress("127.0.0.1", 1), InetSocketAddress("127.0.0.1", 2))
            if (uid == -1) s(R.string.audit_connection_owner_invalid) else uid
        },
    )
}
