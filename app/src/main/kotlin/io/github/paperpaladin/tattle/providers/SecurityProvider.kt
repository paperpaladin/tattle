// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue

/**
 * Users, security and accessibility (inventory tab 14): user profiles and restrictions, device policy, the lock
 * screen and biometrics, credential services, and accessibility preferences. Everything is a read of state. Nothing
 * shows a biometric prompt, creates a key or credential, or changes a setting or a policy, and no read waits on a
 * callback, so the section finishes in a few milliseconds.
 *
 * Rows that other providers already own are not repeated, and each group file says which: the user creation time is
 * id.other.user_creation_time; the screen lock, the three single-class biometric results, the legacy fingerprint
 * manager and the storage encryption status are fp.security.*; accessibility enabled and the service lists are
 * fp.accessibility.*; colour inversion, bold text, the animation scales and haptic feedback are fp.settings.*;
 * StrongBox and attestation are in the identifiers tab; low-RAM state is the memory tab's.
 *
 * Where the documentation and the specification disagree, the documentation is followed, and the group file says so.
 * The entry point is not called securityFields, as the specification asks, because FingerprintPersonal.kt already has a
 * private function of that name in this package and the two cannot coexist; it is registered as ::userSecurityFields.
 * The ids in this section start with user., policy., keyguard., biometric., credential. and a11y.
 */
fun userSecurityFields(context: Context): List<Field> =
    securityGroup(context, "user.profiles") { userProfileFields(context) } +
        securityGroup(context, "user.state") { userStateFields(context) } +
        securityGroup(context, "user.restrictions") { userRestrictionFields(context) } +
        securityGroup(context, "policy.admin") { policyAdminFields(context) } +
        securityGroup(context, "keyguard") { keyguardFields(context) } +
        securityGroup(context, "biometric") { biometricFields(context) } +
        securityGroup(context, "credential") { credentialFields(context) } +
        securityGroup(context, "a11y.manager") { a11yManagerFields(context) } +
        securityGroup(context, "a11y.captions") { a11yCaptionFields(context) } +
        securityGroup(context, "a11y.setting") { a11ySettingFields(context) } + securityGroup(context, "audit") { securityAuditRows(context) }

/** A group that throws while its rows are built becomes one Blocked row instead of losing the whole section. */
private fun securityGroup(context: Context, id: String, build: () -> List<Field>): List<Field> = try {
    build()
} catch (t: Throwable) {
    listOf(Field("$id.group", context.getString(R.string.security_group_failed, id), FieldValue.Blocked(t.toString()), "security group $id"))
}
