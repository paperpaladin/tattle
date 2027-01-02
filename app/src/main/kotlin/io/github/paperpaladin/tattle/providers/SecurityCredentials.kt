// SPDX-License-Identifier: GPL-3.0-or-later
// DEPRECATION: KeyChain.isBoundKeyAlgorithm() is deprecated since API 23 and is attempted on purpose.
@file:Suppress("DEPRECATION")

package io.github.paperpaladin.tattle.providers

import android.companion.virtual.VirtualDeviceManager
import android.content.Context
import android.credentials.CredentialManager
import android.os.Build
import android.os.SecurityStateManager
import android.provider.Settings
import android.security.ConfirmationPrompt
import android.security.KeyChain
import android.security.advancedprotection.AdvancedProtectionManager
import android.security.identity.IdentityCredentialStore
import android.service.persistentdata.PersistentDataBlockManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * Credential and protection services. Every read is a query: no credential is created, no request is made to the
 * Credential Manager, no key is generated and no confirmation prompt is shown. Keystore rows (StrongBox, attestation)
 * live in the identifiers tab and are not repeated.
 *
 * Documentation against the specification and the audit:
 * - PersistentDataBlockManager is public from API 35, but getSystemService(Class) returns null when the device keeps
 *   no persistent data block for apps; the row shows that. The two FRP settings are hidden keys: on Android 13 and
 *   later a target above the key's limit gets the SecurityException "Settings key: ... is only readable to apps with
 *   targetSdkVersion lower than or equal to ...", on Android 12 and earlier the value came back.
 * - AdvancedProtectionManager.isAdvancedProtectionEnabled() (API 36) needs QUERY_ADVANCED_PROTECTION_MODE, a normal
 *   permission the manifest does not declare yet, so it shows the SecurityException until the line is added.
 * - VirtualDeviceManager.getVirtualDevices() (34) has no permission annotation; getPersistentDeviceId() is API 35.
 * - SecurityStateManager.getGlobalSecurityState() (35) has none either. The bundle keys are shown as the device gives them.
 * - CredentialManager.isEnabledCredentialProviderService(ComponentName) is not called: it answers for one named
 *   provider, and naming one would only test this app's own component.
 * - IdentityCredentialStore: getInstance() returns null without the hardware. The two feature flags are API 31
 *   (android.hardware.identity_credential and its direct access variant); the store classes are API 30.
 * targetSdk: none of these reads changes with the target except the hidden settings. Android release: see each source.
 */
internal fun credentialFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val pm = context.packageManager
    val u = Stability.USER_CHANGEABLE
    val hw = Stability.PERMANENT_HARDWARE
    val rows = mutableListOf<Field>()
    rows += field("credential.confirmation.supported", s(R.string.credential_confirmation), "ConfirmationPrompt.isSupported(Context), API 28", stability = hw, minSdk = 28) {
        ConfirmationPrompt.isSupported(context)
    }
    rows += field("credential.identity.store", s(R.string.credential_identity_store), "IdentityCredentialStore.getInstance(Context), API 30", stability = hw, minSdk = 30) {
        IdentityCredentialStore.getInstance(context) != null
    }
    rows += field("credential.identity.direct_access_store", s(R.string.credential_identity_direct), "IdentityCredentialStore.getDirectAccessInstance(Context), API 30", stability = hw, minSdk = 30) {
        IdentityCredentialStore.getDirectAccessInstance(context) != null
    }
    rows += field("credential.identity.doc_types", s(R.string.credential_identity_doc_types), "IdentityCredentialStore.getSupportedDocTypes(), API 30", stability = hw, minSdk = 30) {
        (IdentityCredentialStore.getInstance(context)?.supportedDocTypes ?: return@field FieldValue.Unavailable(s(R.string.credential_no_store))).toList()
    }
    rows += field("credential.identity.feature", s(R.string.credential_identity_feature), "PackageManager.hasSystemFeature(\"android.hardware.identity_credential\")", stability = hw) {
        pm.hasSystemFeature("android.hardware.identity_credential")
    }
    rows += field("credential.identity.feature_direct_access", s(R.string.credential_identity_feature_direct), "PackageManager.hasSystemFeature(\"android.hardware.identity_credential_direct_access\")", stability = hw) {
        pm.hasSystemFeature("android.hardware.identity_credential_direct_access")
    }
    rows += field("credential.manager.feature", s(R.string.credential_manager_feature), "PackageManager.hasSystemFeature(FEATURE_CREDENTIALS), API 34", stability = hw) {
        pm.hasSystemFeature("android.software.credentials")
    }
    rows += field("credential.manager.available", s(R.string.credential_manager_available), "Context.getSystemService(CredentialManager), API 34", minSdk = 34) {
        context.getSystemService(CredentialManager::class.java) != null
    }
    rows += keyChainFields(context)
    rows += field(
        "credential.advanced_protection.enabled", s(R.string.credential_adv_protection), "AdvancedProtectionManager.isAdvancedProtectionEnabled(), API 36",
        Access.NormalPermission("android.permission.QUERY_ADVANCED_PROTECTION_MODE"), u, sensitive = true, minSdk = 36,
    ) { context.getSystemService(AdvancedProtectionManager::class.java).isAdvancedProtectionEnabled }
    rows += field(
        "credential.frp.active", s(R.string.credential_frp), "PersistentDataBlockManager.isFactoryResetProtectionActive(), API 35",
        stability = u, sensitive = true, minSdk = 35,
    ) {
        (context.getSystemService(PersistentDataBlockManager::class.java) ?: return@field FieldValue.Unavailable(s(R.string.credential_no_service)))
            .isFactoryResetProtectionActive
    }
    rows += field(
        "credential.frp.setting_secure", s(R.string.credential_frp_secure), "Settings.Secure.getString(\"secure_frp_mode\"), hidden key, API 30",
        stability = u, sensitive = true,
    ) { Settings.Secure.getString(context.contentResolver, "secure_frp_mode") ?: FieldValue.Unavailable(s(R.string.security_not_set)) }
    rows += field(
        "credential.frp.setting_global", s(R.string.credential_frp_global), "Settings.Global.getString(\"secure_frp_mode\"), hidden key, API 34",
        stability = u, sensitive = true,
    ) { Settings.Global.getString(context.contentResolver, "secure_frp_mode") ?: FieldValue.Unavailable(s(R.string.security_not_set)) }
    rows += virtualDeviceFields(context)
    rows += securityStateFields(context)
    return rows
}

private fun keyChainFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    fun algorithm(id: String, label: Int, algorithm: String, source: String, read: (String) -> Boolean) =
        field(id, s(label), source, stability = Stability.PERMANENT_HARDWARE) { read(algorithm) }
    return listOf(
        algorithm("credential.keychain.rsa_supported", R.string.credential_keychain_rsa, "RSA", "KeyChain.isKeyAlgorithmSupported(\"RSA\")") { KeyChain.isKeyAlgorithmSupported(it) },
        algorithm("credential.keychain.ec_supported", R.string.credential_keychain_ec, "EC", "KeyChain.isKeyAlgorithmSupported(\"EC\")") { KeyChain.isKeyAlgorithmSupported(it) },
        algorithm("credential.keychain.rsa_bound", R.string.credential_keychain_rsa_bound, "RSA", "KeyChain.isBoundKeyAlgorithm(\"RSA\"), deprecated in API 23") { KeyChain.isBoundKeyAlgorithm(it) },
        algorithm("credential.keychain.ec_bound", R.string.credential_keychain_ec_bound, "EC", "KeyChain.isBoundKeyAlgorithm(\"EC\"), deprecated in API 23") { KeyChain.isBoundKeyAlgorithm(it) },
    )
}

/** Apps being streamed to another device (API 34), one summary and one row per virtual device. */
private fun virtualDeviceFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    return listRows(context, 
        "credential.virtual_devices", s(R.string.credential_virtual_devices), "VirtualDeviceManager.getVirtualDevices(), API 34",
        Stability.USER_CHANGEABLE, sensitive = true, minSdk = 34,
    ) {
        val manager = context.getSystemService(VirtualDeviceManager::class.java) ?: throw IllegalStateException(s(R.string.credential_no_service))
        manager.virtualDevices.map { d ->
            // The persistent id, display name and display ids were added to VirtualDevice in API 35.
            val more = if (Build.VERSION.SDK_INT >= 35) ", display name ${d.displayName}, persistent id ${d.persistentDeviceId}, displays ${d.displayIds.toList()}" else ""
            "device ${d.deviceId}" to "name ${d.name}$more"
        }
    }
}

/** The security state bundle (API 35): patch levels and kernel version as the platform reports them. */
private fun securityStateFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    return listRows(context, 
        "policy.security_state", s(R.string.policy_security_state), "SecurityStateManager.getGlobalSecurityState(), API 35",
        Stability.USER_CHANGEABLE, minSdk = 35,
    ) {
        val bundle = context.getSystemService(SecurityStateManager::class.java).globalSecurityState
        bundle.keySet().map { it to bundle.getString(it).toString() }
    }
}
