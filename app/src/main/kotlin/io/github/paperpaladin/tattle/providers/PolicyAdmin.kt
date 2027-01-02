// SPDX-License-Identifier: GPL-3.0-or-later
// DEPRECATION: DevicePolicyManager.getAutoTimeRequired() is deprecated and is attempted on purpose.
@file:Suppress("DEPRECATION")

package io.github.paperpaladin.tattle.providers

import android.app.admin.DevicePolicyManager
import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * Device policy: who manages this phone, as far as an ordinary app can tell. This app is not an administrator, so
 * the reads that need an admin component or a management permission are attempted and their refusal is shown.
 *
 * Not read, with the reason shown in the app:
 * - DevicePolicyManager.getDeviceOwner() and getProfileOwner() are hidden. Reaching them by reflection would use a
 *   restricted API and could be blocked or logged by the platform, so they are not called.
 * - isDeviceManaged() is a system API.
 * - Storage encryption status is already fp.security.encryption_status (FingerprintPersonal.kt).
 * - DeviceLockManager (API 34) needs MANAGE_DEVICE_LOCK_STATE, which an app cannot hold; only the feature flag is read.
 * - isManagedProfile(ComponentName) needs an admin component this app does not have.
 *
 * Documentation against the specification: isDeviceFinanced() and isStatusBarDisabled() are public from API 34 (the
 * specification says 35 and 36); isDeviceIdAttestationSupported() is API 28 (specification: 30); the
 * isRunning checks are in UserState.kt. getPasswordComplexity() accepts REQUEST_PASSWORD_COMPLEXITY (normal) and the
 * manifest does not declare it yet, so on a device it shows the SecurityException an app without it gets.
 * isActivePasswordSufficient() is annotated MANAGE_DEVICE_POLICY_LOCK_CREDENTIALS (conditional) and for a non-admin
 * caller is documented to throw on recent releases. getNearbyAppStreamingPolicy() needs READ_NEARBY_STREAMING_POLICY
 * (normal permission, documented from API 33, present in api-versions.xml from 31).
 *
 * targetSdk: none of these reads changes with the target. Android release: see each source string.
 */
internal fun policyAdminFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val dpm = context.getSystemService(DevicePolicyManager::class.java)
    val pkg = context.packageName
    val u = Stability.USER_CHANGEABLE
    val complexity = Access.NormalPermission("android.permission.REQUEST_PASSWORD_COMPLEXITY")
    val nearby = Access.NormalPermission("android.permission.READ_NEARBY_STREAMING_POLICY")
    val rows = mutableListOf<Field>()
    rows += field("policy.explanation.admin", s(R.string.policy_explain_label), "DevicePolicyManager") { s(R.string.explain_policy_admin) }
    rows += listRows(context, 
        "policy.admins.active", s(R.string.policy_admins_active), "DevicePolicyManager.getActiveAdmins()", u, sensitive = true,
    ) { dpm.activeAdmins.orEmpty().map { it.flattenToShortString() to "active admin" } }
    rows += field("policy.owner.device_owner_app", s(R.string.policy_device_owner_app), "DevicePolicyManager.isDeviceOwnerApp(packageName)", stability = u, sensitive = true) {
        dpm.isDeviceOwnerApp(pkg)
    }
    rows += field("policy.owner.profile_owner_app", s(R.string.policy_profile_owner_app), "DevicePolicyManager.isProfileOwnerApp(packageName)", stability = u, sensitive = true) {
        dpm.isProfileOwnerApp(pkg)
    }
    rows += field("policy.owner.device_owner", s(R.string.policy_device_owner), "DevicePolicyManager.getDeviceOwner(), hidden", sensitive = true) {
        FieldValue.Unavailable(s(R.string.policy_hidden_reason))
    }
    rows += field("policy.owner.is_device_managed", s(R.string.policy_is_managed), "DevicePolicyManager.isDeviceManaged(), system API", sensitive = true) {
        FieldValue.Unavailable(s(R.string.policy_system_reason))
    }
    rows += field(
        "policy.owner.org_owned_managed_profile", s(R.string.policy_org_owned), "DevicePolicyManager.isOrganizationOwnedDeviceWithManagedProfile(), API 30",
        stability = u, sensitive = true, minSdk = 30,
    ) { dpm.isOrganizationOwnedDeviceWithManagedProfile }
    rows += field(
        "policy.owner.management_role_holder", s(R.string.policy_role_holder), "DevicePolicyManager.getDevicePolicyManagementRoleHolderPackage(), API 33",
        stability = u, sensitive = true, minSdk = 33,
    ) { dpm.devicePolicyManagementRoleHolderPackage ?: FieldValue.Unavailable(s(R.string.policy_none)) }
    rows += field(
        "policy.password.complexity", s(R.string.policy_complexity), "DevicePolicyManager.getPasswordComplexity(), API 29",
        complexity, u, sensitive = true, minSdk = 29,
    ) { policyPasswordComplexityName(dpm.passwordComplexity) }
    rows += field(
        "policy.password.sufficient", s(R.string.policy_sufficient), "DevicePolicyManager.isActivePasswordSufficient()",
        securityPrivileged, u, sensitive = true,
    ) { dpm.isActivePasswordSufficient }
    rows += field(
        "policy.password.sufficient_for_device", s(R.string.policy_sufficient_device), "DevicePolicyManager.isActivePasswordSufficientForDeviceRequirement(), API 31",
        stability = u, sensitive = true, minSdk = 31,
    ) { dpm.isActivePasswordSufficientForDeviceRequirement }
    rows += field(
        "policy.usb.data_signaling_enabled", s(R.string.policy_usb_enabled), "DevicePolicyManager.isUsbDataSignalingEnabled(), API 31",
        stability = u, sensitive = true, minSdk = 31,
    ) { dpm.isUsbDataSignalingEnabled }
    rows += field(
        "policy.usb.can_be_disabled", s(R.string.policy_usb_can_disable), "DevicePolicyManager.canUsbDataSignalingBeDisabled(), API 31",
        minSdk = 31,
    ) { dpm.canUsbDataSignalingBeDisabled() }
    rows += field(
        "policy.device.financed", s(R.string.policy_financed), "DevicePolicyManager.isDeviceFinanced(), API 34 (the specification says 35 and 36)",
        stability = u, sensitive = true, minSdk = 34,
    ) { dpm.isDeviceFinanced }
    rows += field(
        "policy.device.id_attestation_supported", s(R.string.policy_id_attestation), "DevicePolicyManager.isDeviceIdAttestationSupported(), API 28 (the specification says 30)",
        minSdk = 28,
    ) { dpm.isDeviceIdAttestationSupported }
    rows += field(
        "policy.device.unique_attestation_supported", s(R.string.policy_unique_attestation), "DevicePolicyManager.isUniqueDeviceAttestationSupported(), API 30",
        minSdk = 30,
    ) { dpm.isUniqueDeviceAttestationSupported }
    rows += field(
        "policy.wifi.min_security_level", s(R.string.policy_wifi_min), "DevicePolicyManager.getMinimumRequiredWifiSecurityLevel(), API 33",
        stability = u, sensitive = true, minSdk = 33,
    ) { policyWifiSecurityName(dpm.minimumRequiredWifiSecurityLevel) }
    rows += field(
        "policy.wifi.ssid_policy", s(R.string.policy_wifi_ssid), "DevicePolicyManager.getWifiSsidPolicy(), API 33",
        securityPrivileged, u, sensitive = true, minSdk = 33,
    ) { dpm.wifiSsidPolicy?.toString() ?: FieldValue.Unavailable(s(R.string.policy_none)) }
    rows += field("policy.time.auto_required", s(R.string.policy_auto_time), "DevicePolicyManager.getAutoTimeRequired(), deprecated", stability = u) {
        dpm.autoTimeRequired
    }
    rows += field("policy.time.max_to_lock", s(R.string.policy_max_lock), "DevicePolicyManager.getMaximumTimeToLock(null)", stability = u, sensitive = true) {
        // null asks for the strictest value over every active admin; 0 means no admin set one.
        FieldValue.Ok(dpm.getMaximumTimeToLock(null).toString(), "ms")
    }
    rows += field("policy.camera.disabled", s(R.string.policy_camera_disabled), "DevicePolicyManager.getCameraDisabled(null)", stability = u, sensitive = true) {
        dpm.getCameraDisabled(null)
    }
    rows += field("policy.screen_capture.disabled", s(R.string.policy_capture_disabled), "DevicePolicyManager.getScreenCaptureDisabled(null)", stability = u, sensitive = true) {
        dpm.getScreenCaptureDisabled(null)
    }
    rows += field(
        "policy.common_criteria.enabled", s(R.string.policy_common_criteria), "DevicePolicyManager.isCommonCriteriaModeEnabled(null), API 30",
        stability = u, sensitive = true, minSdk = 30,
    ) { dpm.isCommonCriteriaModeEnabled(null) }
    rows += field(
        "policy.mte.enforced", s(R.string.policy_mte), "DevicePolicyManager.isMtePolicyEnforced(), API 35",
        stability = u, sensitive = true, minSdk = 35,
    ) { DevicePolicyManager.isMtePolicyEnforced() }
    rows += field("policy.keyguard.disabled_features", s(R.string.policy_keyguard_features), "DevicePolicyManager.getKeyguardDisabledFeatures(null)", stability = u, sensitive = true) {
        dpm.getKeyguardDisabledFeatures(null)
    }
    rows += field("policy.lock_task.permitted", s(R.string.policy_lock_task_permitted), "DevicePolicyManager.isLockTaskPermitted(packageName)", stability = u) {
        dpm.isLockTaskPermitted(pkg)
    }
    rows += field(
        "policy.safe_operation.driving", s(R.string.policy_safe_driving), "DevicePolicyManager.isSafeOperation(OPERATION_SAFETY_REASON_DRIVING_DISTRACTION), API 31",
        minSdk = 31,
    ) { dpm.isSafeOperation(DevicePolicyManager.OPERATION_SAFETY_REASON_DRIVING_DISTRACTION) }
    rows += field(
        "policy.status_bar.disabled", s(R.string.policy_status_bar), "DevicePolicyManager.isStatusBarDisabled(), API 34 (the specification says 36)",
        stability = u, minSdk = 34,
    ) { dpm.isStatusBarDisabled }
    rows += field(
        "policy.nearby.app_streaming", s(R.string.policy_nearby_apps), "DevicePolicyManager.getNearbyAppStreamingPolicy()",
        nearby, u, sensitive = true, minSdk = 31,
    ) { dpm.nearbyAppStreamingPolicy }
    rows += field(
        "policy.nearby.notification_streaming", s(R.string.policy_nearby_notifications), "DevicePolicyManager.getNearbyNotificationStreamingPolicy()",
        nearby, u, sensitive = true, minSdk = 31,
    ) { dpm.nearbyNotificationStreamingPolicy }
    rows += field(
        "policy.resources.available", s(R.string.policy_resources), "DevicePolicyManager.getResources(), API 33",
        minSdk = 33,
    ) { dpm.resources != null }
    rows += field(
        "policy.device_lock.feature", s(R.string.policy_device_lock), "PackageManager.hasSystemFeature(FEATURE_DEVICE_LOCK), API 34; DeviceLockManager needs MANAGE_DEVICE_LOCK_STATE",
        stability = Stability.PERMANENT_HARDWARE,
    ) { context.packageManager.hasSystemFeature("android.software.device_lock") }
    return rows
}
