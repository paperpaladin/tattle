// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.drm.DrmManagerClient
import android.media.MediaCas
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Audit row 54 (docs/audit-status.md). One line adds this to codecFields(): append + codecAuditRows(context)
// to the list the function returns.
//
// MediaCas.enumeratePlugins() (API 26) lists the conditional access plugins of the device, and
// DrmManagerClient (API 11, deprecated in 30) lists the legacy DRM engines. Neither has a
// @RequiresPermission in annotations.zip. Both are vendor specific, so they add to the fingerprint beside
// MediaDrm.

internal fun codecAuditRows(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        field("codec.cas.plugins", s(R.string.audit_cas_plugins), "MediaCas.enumeratePlugins(), API 26", stability = Stability.PERMANENT_HARDWARE, minSdk = 26) {
            MediaCas.enumeratePlugins().map { "${it.name} (system id ${it.systemId})" }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
        },
        field("codec.drm_client.engines", s(R.string.audit_drm_engines), "DrmManagerClient.getAvailableDrmEngines(), deprecated in API 30", stability = Stability.PERMANENT_HARDWARE) {
            @Suppress("DEPRECATION")
            DrmManagerClient(context).use { it.availableDrmEngines.toList() }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
        },
        field("codec.drm_client.support_info", s(R.string.audit_drm_support), "DrmManagerClient.getAvailableDrmSupportInfo(), API 30", stability = Stability.PERMANENT_HARDWARE, minSdk = 30) {
            @Suppress("DEPRECATION")
            DrmManagerClient(context).use { client -> client.availableDrmSupportInfo.map { it.description } }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
        },
    )
}
