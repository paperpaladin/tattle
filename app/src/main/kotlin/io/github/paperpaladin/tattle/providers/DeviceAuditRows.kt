// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.ext.SdkExtensions
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

// Audit rows 8 and 10 (docs/audit-status.md). Build.SDK_INT_FULL, the major and minor versions and the
// STRONGBOX fields are already in DeviceProvider. These two are not.
//
// SdkExtensions.getAllExtensionVersions() (API 31) and getExtensionVersion(int) (API 30) have no
// @RequiresPermission in annotations.zip. Build.getBackportedFixStatus(long) is API 36.1 and needs a
// known issue identifier, which this app does not have.

internal fun deviceAuditRows(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        field("build.sdk_extensions", s(R.string.audit_sdk_extensions), "SdkExtensions.getAllExtensionVersions()", minSdk = 31) {
            auditExtensionList(SdkExtensions.getAllExtensionVersions())
        },
        field(
            "build.sdk_extension.ad_services", s(R.string.audit_sdk_ext_ad_services),
            "SdkExtensions.getExtensionVersion(SdkExtensions.AD_SERVICES)", minSdk = 34,
        ) { SdkExtensions.getExtensionVersion(SdkExtensions.AD_SERVICES) },
        field("build.backported_fix_status", s(R.string.audit_backported), "Build.getBackportedFixStatus(long), API 36.1", minSdk = 36) {
            FieldValue.Unavailable(s(R.string.audit_backported_reason))
        },
    )
}
