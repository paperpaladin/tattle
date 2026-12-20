// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import javax.security.auth.x500.X500Principal

// Hardware key attestation. No permission is needed at any targetSdk: any app can generate a
// key in AndroidKeyStore with an attestation challenge (API 24) and read what the secure
// hardware says about the device.

private const val ALIAS = "tattle_attestation_probe"

// SHA-256 of the SubjectPublicKeyInfo of each root certificate in
// https://android.googleapis.com/attestation/root, downloaded and hashed on 2026-12-19.
// The Android documentation says to compare the root public key, not the certificate,
// because the same key has been issued in several certificates.
// The ML-DSA root only signs chains for post-quantum keys, which this app does not generate.
private val GOOGLE_ROOT_KEYS = mapOf(
    "feb2ea7551ee316ed4bb443c8293b884dbfdea40b603ee3e4f4a897e4580fbae" to R.string.id_att_root_google_rsa,
    "3ee44512a1af2beb39c889490c60ea3f82e43f5d5a5532f5ab9419f676cd07ec" to R.string.id_att_root_google_ecdsa,
    "448683040b314116a2de8d318812da1d14ee2102a661859d8a8750ab1e4234c1" to R.string.id_att_root_google_mldsa,
)

private class Attestation(val chain: List<X509Certificate>, val description: KeyDescription, val keyInfo: KeyInfo) {
    val root get() = chain.last()
}

/** Generates a throwaway EC key with an attestation challenge, reads its chain and deletes the key. */
private fun attest(): Attestation {
    val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    try {
        val challenge = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        generator.initialize(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setAttestationChallenge(challenge)
                .build(),
        )
        val privateKey = generator.generateKeyPair().private
        val chain = keyStore.getCertificateChain(ALIAS)?.map { it as X509Certificate }
            ?: throw IllegalStateException("KeyStore.getCertificateChain() returned null")
        // getExtensionValue() returns the extension wrapped in a DER OCTET STRING.
        val wrapped = chain.first().getExtensionValue(KEY_DESCRIPTION_OID)
            ?: throw IllegalStateException("The leaf certificate has no extension $KEY_DESCRIPTION_OID")
        val keyInfo = KeyFactory.getInstance(privateKey.algorithm, "AndroidKeyStore").getKeySpec(privateKey, KeyInfo::class.java)
        return Attestation(chain, parseKeyDescription(parseDer(wrapped).content), keyInfo)
    } finally {
        runCatching { keyStore.deleteEntry(ALIAS) }
    }
}

private fun keyInfoLevelName(level: Int): String = when (level) {
    KeyProperties.SECURITY_LEVEL_UNKNOWN -> "SECURITY_LEVEL_UNKNOWN"
    KeyProperties.SECURITY_LEVEL_UNKNOWN_SECURE -> "SECURITY_LEVEL_UNKNOWN_SECURE"
    KeyProperties.SECURITY_LEVEL_SOFTWARE -> "SECURITY_LEVEL_SOFTWARE"
    KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "SECURITY_LEVEL_TRUSTED_ENVIRONMENT"
    KeyProperties.SECURITY_LEVEL_STRONGBOX -> "SECURITY_LEVEL_STRONGBOX"
    else -> "unknown"
} + " ($level)"

internal fun attestationFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    // One key for all rows. If generation fails, every row shows the same exception.
    val result = runCatching { attest() }
    val absent = FieldValue.Unavailable(s(R.string.id_att_absent))

    fun row(name: String, label: Int, source: String, read: (Attestation) -> Any?) =
        field("id.attestation.$name", s(label), source) { read(result.getOrThrow()) }

    // A value from the hardware-enforced list when it is there, otherwise from the software-enforced one.
    fun <T> enforced(name: String, label: Int, tag: String, pick: (AuthorizationList) -> T?, text: (T) -> String) =
        row(name, label, "KeyDescription.$tag") { a ->
            val d = a.description
            pick(d.hardwareEnforced)?.let { "${text(it)} (hardwareEnforced)" }
                ?: pick(d.softwareEnforced)?.let { "${text(it)} (softwareEnforced)" }
                ?: absent
        }

    return listOf(
        row("version", R.string.id_att_version, "KeyDescription.attestationVersion") {
            "${it.description.attestationVersion} (${attestationVersionName(it.description.attestationVersion)})"
        },
        row("security_level", R.string.id_att_security_level, "KeyDescription.attestationSecurityLevel") {
            securityLevelName(it.description.attestationSecurityLevel)
        },
        row("keymint_version", R.string.id_att_keymint_version, "KeyDescription.keyMintVersion") {
            "${it.description.keyMintVersion} (${keyMintVersionName(it.description.keyMintVersion)})"
        },
        row("keymint_security_level", R.string.id_att_keymint_security_level, "KeyDescription.keyMintSecurityLevel") {
            securityLevelName(it.description.keyMintSecurityLevel)
        },
        enforced("os_version", R.string.id_att_os_version, "osVersion [705]", { it.osVersion }) { "${osVersionText(it)}, raw $it" },
        enforced("os_patch_level", R.string.id_att_os_patch, "osPatchLevel [706]", { it.osPatchLevel }, ::patchLevelText),
        enforced("vendor_patch_level", R.string.id_att_vendor_patch, "vendorPatchLevel [718]", { it.vendorPatchLevel }, ::patchLevelText),
        enforced("boot_patch_level", R.string.id_att_boot_patch, "bootPatchLevel [719]", { it.bootPatchLevel }, ::patchLevelText),
        enforced("verified_boot_state", R.string.id_att_boot_state, "rootOfTrust [704] verifiedBootState", { it.rootOfTrust }) {
            verifiedBootStateName(it.verifiedBootState)
        },
        enforced("device_locked", R.string.id_att_device_locked, "rootOfTrust [704] deviceLocked", { it.rootOfTrust }) {
            it.deviceLocked.toString()
        },
        enforced("verified_boot_key", R.string.id_att_boot_key, "rootOfTrust [704] verifiedBootKey", { it.rootOfTrust }) {
            it.verifiedBootKey.ifEmpty { s(R.string.id_att_empty) }
        },
        enforced("verified_boot_hash", R.string.id_att_boot_hash, "rootOfTrust [704] verifiedBootHash", { it.rootOfTrust?.verifiedBootHash }) { it },
        enforced("application_id", R.string.id_att_application_id, "attestationApplicationId [709]", { it.applicationId }) { id ->
            id.packages.joinToString(", ") { "${it.name} ${it.version}" } + "; " + id.signatureDigests.joinToString(", ")
        },
        row("chain_length", R.string.id_att_chain_length, "KeyStore.getCertificateChain()") { it.chain.size },
        row("root_subject", R.string.id_att_root_subject, "X509Certificate.getSubjectX500Principal()") {
            // Hardware roots are named by serial number alone, which getName() would print as a bare OID.
            it.root.subjectX500Principal.getName(X500Principal.RFC2253, mapOf("2.5.4.5" to "serialNumber"))
        },
        row("root_sha256", R.string.id_att_root_sha256, "SHA-256 of X509Certificate.getEncoded()") { sha256Hex(it.root.encoded) },
        row("root_key_sha256", R.string.id_att_root_key_sha256, "SHA-256 of X509Certificate.getPublicKey().getEncoded()") {
            sha256Hex(it.root.publicKey.encoded)
        },
        row("root_match", R.string.id_att_root_match, "android.googleapis.com/attestation/root, as of 2026-12-19") {
            s(GOOGLE_ROOT_KEYS[sha256Hex(it.root.publicKey.encoded)] ?: R.string.id_att_root_unverified)
        },
        // The provisioning information extension marks a chain issued by Remote Key Provisioning.
        row("rkp", R.string.id_att_rkp, "X509Certificate.getExtensionValue(\"$PROVISIONING_INFO_OID\")") { a ->
            a.chain.any { it.getExtensionValue(PROVISIONING_INFO_OID) != null }
        },
        field(
            "id.attestation.keyinfo_security_level", s(R.string.id_att_keyinfo_level), "KeyInfo.getSecurityLevel()", minSdk = 31,
        ) { keyInfoLevelName(result.getOrThrow().keyInfo.securityLevel) },
        // The constant PackageManager.FEATURE_DEVICE_ID_ATTESTATION only became public in API 37.
        // The feature string itself is older, so it is passed as a literal.
        field(
            "id.attestation.feature_device_id", s(R.string.id_att_feature_device_id),
            "PackageManager.hasSystemFeature(\"android.software.device_id_attestation\")",
        ) { context.packageManager.hasSystemFeature("android.software.device_id_attestation") },
        field(
            "id.attestation.strongbox", s(R.string.id_att_strongbox),
            "PackageManager.hasSystemFeature(FEATURE_STRONGBOX_KEYSTORE)", minSdk = 28,
        ) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE) },
    ) + attestationDevicePropertyRows(context)
}

private const val PROPS_ALIAS = "tattle_attestation_props_probe"

// AuthorizationList tags that setDevicePropertiesAttestationIncluded(true) (API 31) puts in the certificate.
private val deviceProperties = listOf(
    Triple("brand", 710, R.string.audit_att_device_brand),
    Triple("device", 711, R.string.audit_att_device_device),
    Triple("product", 712, R.string.audit_att_device_product),
    Triple("manufacturer", 716, R.string.audit_att_device_manufacturer),
    Triple("model", 717, R.string.audit_att_device_model),
)

/**
 * The attested device properties. A second key is made for them, so a phone that refuses the request
 * only loses these rows and not the ones above. The tags are read from the raw extension, since the
 * parser above keeps only the values this app showed first.
 */
@RequiresApi(31)
private fun attestDeviceProperties(): Map<Int, String> {
    val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    try {
        val challenge = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        generator.initialize(
            KeyGenParameterSpec.Builder(PROPS_ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setAttestationChallenge(challenge)
                .setDevicePropertiesAttestationIncluded(true)
                .build(),
        )
        generator.generateKeyPair()
        val leaf = keyStore.getCertificateChain(PROPS_ALIAS)?.first() as? X509Certificate
            ?: throw IllegalStateException("KeyStore.getCertificateChain() returned null")
        val wrapped = leaf.getExtensionValue(KEY_DESCRIPTION_OID)
            ?: throw IllegalStateException("The leaf certificate has no extension $KEY_DESCRIPTION_OID")
        val fields = parseDer(parseDer(wrapped).content).children
        val lists = listOf(fields[7], fields[6]) // hardware-enforced first, then software-enforced
        return deviceProperties.mapNotNull { (_, tag, _) ->
            lists.firstNotNullOfOrNull { it.tagged(tag)?.explicit()?.content }?.let { tag to String(it, Charsets.UTF_8) }
        }.toMap()
    } finally {
        runCatching { keyStore.deleteEntry(PROPS_ALIAS) }
    }
}

private fun attestationDevicePropertyRows(context: Context): List<Field> {
    val result = if (Build.VERSION.SDK_INT >= 31) runCatching { attestDeviceProperties() } else null
    return deviceProperties.map { (name, tag, label) ->
        field(
            "id.attestation.device_$name", context.getString(label),
            "KeyGenParameterSpec.Builder.setDevicePropertiesAttestationIncluded(true), AuthorizationList tag $tag",
            stability = Stability.PERMANENT_HARDWARE, minSdk = 31,
        ) { result!!.getOrThrow()[tag] ?: FieldValue.Unavailable(context.getString(R.string.audit_att_device_absent)) }
    }
}
