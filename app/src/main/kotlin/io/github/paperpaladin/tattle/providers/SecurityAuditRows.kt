// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.security.FileIntegrityManager
import android.security.NetworkSecurityPolicy
import android.view.autofill.AutofillManager
import android.view.contentcapture.ContentCaptureManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Audit rows 35, 45, 46 and 47 (docs/audit-status.md). One line adds this to userSecurityFields(), at the end:
//     ... + securityGroup(context, "a11y.setting") { a11ySettingFields(context) } + securityGroup(context, "audit") { securityAuditRows(context) }
//
// PackageManager.isSafeMode() (API 3) and isDeviceUpgrading() (API 29), AutofillManager (API 26),
// ContentCaptureManager (API 29), FileIntegrityManager (API 30) and NetworkSecurityPolicy (API 23, with
// newer methods in 36 and 37) have no @RequiresPermission in annotations.zip. The screenshot and screen
// recording callbacks are not attemptable here: Activity.registerScreenCaptureCallback and
// WindowManager.addScreenRecordingCallback need a window, and a provider has none.

private const val PROBE_HOST = "example.com"

internal fun securityAuditRows(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val user = Stability.USER_CHANGEABLE
    val pm = context.packageManager
    return listOf(
        field("user.state.safe_mode", s(R.string.audit_safe_mode), "PackageManager.isSafeMode()", stability = Stability.PER_BOOT) { pm.isSafeMode },
        field("user.state.device_upgrading", s(R.string.audit_upgrading), "PackageManager.isDeviceUpgrading(), API 29", stability = Stability.PER_BOOT, minSdk = 29) {
            pm.isDeviceUpgrading
        },
        field("credential.autofill.supported", s(R.string.audit_autofill_supported), "AutofillManager.isAutofillSupported(), API 26", stability = Stability.PERMANENT_HARDWARE, minSdk = 26) {
            (context.getSystemService(AutofillManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).isAutofillSupported
        },
        field("credential.autofill.enabled", s(R.string.audit_autofill_enabled), "AutofillManager.isEnabled(), API 26", stability = user, sensitive = true, minSdk = 26) {
            (context.getSystemService(AutofillManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).isEnabled
        },
        field("credential.autofill.service_enabled", s(R.string.audit_autofill_service), "AutofillManager.hasEnabledAutofillServices(), API 26", stability = user, sensitive = true, minSdk = 26) {
            (context.getSystemService(AutofillManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).hasEnabledAutofillServices()
        },
        field("credential.content_capture.enabled", s(R.string.audit_content_capture), "ContentCaptureManager.isContentCaptureEnabled(), API 29", stability = user, minSdk = 29) {
            context.getSystemService(ContentCaptureManager::class.java)?.isContentCaptureEnabled
                ?: FieldValue.Unavailable(s(R.string.audit_content_capture_none))
        },
        field("credential.integrity.apk_verity", s(R.string.audit_apk_verity), "FileIntegrityManager.isApkVeritySupported(), API 30", stability = Stability.PERMANENT_HARDWARE, minSdk = 30) {
            (context.getSystemService(FileIntegrityManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.audit_no_service))).isApkVeritySupported
        },
        field("credential.network_policy.cleartext", s(R.string.audit_cleartext), "NetworkSecurityPolicy.isCleartextTrafficPermitted()") {
            NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted
        },
        field(
            "credential.network_policy.ct_required", s(R.string.audit_ct_required),
            "NetworkSecurityPolicy.isCertificateTransparencyVerificationRequired(\"$PROBE_HOST\"), API 36", minSdk = 36,
        ) { NetworkSecurityPolicy.getInstance().isCertificateTransparencyVerificationRequired(PROBE_HOST) },
        field(
            "credential.network_policy.domain_encryption", s(R.string.audit_domain_encryption),
            "NetworkSecurityPolicy.getDomainEncryptionMode(\"$PROBE_HOST\"), API 37.0", minSdk = 37,
        ) { NetworkSecurityPolicy.getInstance().getDomainEncryptionMode(PROBE_HOST) },
        field(
            "credential.screenshot_detection", s(R.string.audit_screenshot_detection),
            "Activity.registerScreenCaptureCallback(Executor, ScreenCaptureCallback), API 34, needs DETECT_SCREEN_CAPTURE (normal)",
            access = Access.NormalPermission("android.permission.DETECT_SCREEN_CAPTURE"), minSdk = 34,
        ) { FieldValue.Unavailable(s(R.string.audit_capture_reason)) },
        field(
            "credential.screen_recording_detection", s(R.string.audit_recording_detection),
            "WindowManager.addScreenRecordingCallback(Executor, Consumer), API 35, needs DETECT_SCREEN_RECORDING (normal)",
            access = Access.NormalPermission("android.permission.DETECT_SCREEN_RECORDING"), minSdk = 35,
        ) { FieldValue.Unavailable(s(R.string.audit_capture_reason)) },
    )
}
