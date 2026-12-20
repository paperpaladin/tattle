// SPDX-License-Identifier: GPL-3.0-or-later
// DEPRECATION: BiometricManager.canAuthenticate() without an argument is deprecated since API 30 and is attempted on purpose.
// InlinedApi: USE_BIOMETRIC is a plain string and is only checked on the releases that know it.
@file:Suppress("DEPRECATION", "InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.os.Build
import android.os.SystemClock
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * The lock screen and biometrics. Nothing here shows a prompt, enrols anything or asks for a credential.
 *
 * Already `fp.security.*` (FingerprintPersonal.kt), so not repeated: isDeviceSecure() and isKeyguardSecure()
 * (fp.security.device_secure), canAuthenticate for BIOMETRIC_STRONG, BIOMETRIC_WEAK and DEVICE_CREDENTIAL
 * (fp.security.biometric.strong, .weak, .credential), the legacy FingerprintManager (fp.security.fingerprint) and the
 * storage encryption status. This file adds the combinations, the legacy no-argument form, the strings, the last
 * authentication time, the feature flags and the lock state.
 *
 * The per-user overloads of KeyguardManager do not exist in the public API (annotations.zip and the android.jar of
 * platform 37.2 list isDeviceLocked(), isDeviceSecure(), isKeyguardLocked(), isKeyguardSecure() only), so there is
 * nothing to attempt for other users. There is no public query for lockdown mode, so that row says so, and the hidden
 * setting behind the power-menu lockdown button is attempted.
 *
 * BiometricManager.canAuthenticate(), getStrings() and getLastAuthenticationTime() each need USE_BIOMETRIC, a normal
 * permission that the manifest declares (docs/android-docs-audit.md row 34 and correction 9). The no-argument
 * canAuthenticate() is API 29 and deprecated in 30. getLastAuthenticationTime() accepts only BIOMETRIC_STRONG and
 * DEVICE_CREDENTIAL and throws IllegalArgumentException for anything else, so the BIOMETRIC_WEAK row is expected to
 * show that exception (the documentation says so; the specification asks for every class). Its value is in the
 * SystemClock.elapsedRealtime() base, and it can return a time when the device is locked or the method has since been
 * removed. targetSdk: none of these changes with the target. Android release: getStrings 31, last authentication 35,
 * IDENTITY_CHECK 36, getBiometricSensorStrengths 37 (it also needs a wallet or device-policy role).
 */
internal fun keyguardFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val km = context.getSystemService(KeyguardManager::class.java)
    val u = Stability.USER_CHANGEABLE
    return listOf(
        field("keyguard.locked", s(R.string.keyguard_locked), "KeyguardManager.isKeyguardLocked()", stability = u, sensitive = true) { km.isKeyguardLocked },
        field("keyguard.device_locked", s(R.string.keyguard_device_locked), "KeyguardManager.isDeviceLocked()", stability = u, sensitive = true) { km.isDeviceLocked },
        field("keyguard.lockdown.public_api", s(R.string.keyguard_lockdown), "no public API for lockdown mode") {
            FieldValue.Unavailable(s(R.string.keyguard_lockdown_reason))
        },
        field(
            "keyguard.lockdown.power_menu_setting", s(R.string.keyguard_lockdown_setting), "Settings.Secure.getString(\"lockdown_in_power_menu\"), hidden key, refused for targetSdk 31+ on Android 13 and later",
            stability = u, sensitive = true,
        ) {
            android.provider.Settings.Secure.getString(context.contentResolver, "lockdown_in_power_menu") ?: FieldValue.Unavailable(s(R.string.security_not_set))
        },
    )
}

private class BiometricClass(val key: String, val label: Int, val name: String, val flags: Int)

private val BIOMETRIC_CLASSES = listOf(
    BiometricClass("strong", R.string.biometric_class_strong, "BIOMETRIC_STRONG", Authenticators.BIOMETRIC_STRONG),
    BiometricClass("weak", R.string.biometric_class_weak, "BIOMETRIC_WEAK", Authenticators.BIOMETRIC_WEAK),
    BiometricClass("credential", R.string.biometric_class_credential, "DEVICE_CREDENTIAL", Authenticators.DEVICE_CREDENTIAL),
    BiometricClass(
        "strong_or_credential", R.string.biometric_class_strong_credential, "BIOMETRIC_STRONG | DEVICE_CREDENTIAL",
        Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL,
    ),
    BiometricClass(
        "weak_or_credential", R.string.biometric_class_weak_credential, "BIOMETRIC_WEAK | DEVICE_CREDENTIAL",
        Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL,
    ),
)

internal fun biometricFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    // Looked up only where the class exists; every row that uses it is gated at API 29 or later by minSdk.
    val bm = if (Build.VERSION.SDK_INT >= 29) context.getSystemService(BiometricManager::class.java) else null
    val perm = Access.NormalPermission(Manifest.permission.USE_BIOMETRIC)
    val u = Stability.USER_CHANGEABLE
    val rows = mutableListOf<Field>()
    rows += field("biometric.explanation.strings", s(R.string.biometric_explain_label), "BiometricManager.getStrings(int)") { s(R.string.explain_biometric_strings) }
    // Hardware that exists whatever the user has set up.
    rows += field("biometric.feature.fingerprint", s(R.string.biometric_feature_fingerprint), "PackageManager.hasSystemFeature(FEATURE_FINGERPRINT)", stability = Stability.PERMANENT_HARDWARE) {
        context.packageManager.hasSystemFeature("android.hardware.fingerprint")
    }
    rows += field("biometric.feature.face", s(R.string.biometric_feature_face), "PackageManager.hasSystemFeature(FEATURE_FACE), API 29", stability = Stability.PERMANENT_HARDWARE) {
        context.packageManager.hasSystemFeature("android.hardware.biometrics.face")
    }
    rows += field("biometric.feature.iris", s(R.string.biometric_feature_iris), "PackageManager.hasSystemFeature(FEATURE_IRIS), API 29", stability = Stability.PERMANENT_HARDWARE) {
        context.packageManager.hasSystemFeature("android.hardware.biometrics.iris")
    }
    rows += field("biometric.can_authenticate.legacy", s(R.string.biometric_legacy), "BiometricManager.canAuthenticate(), API 29, deprecated in 30", perm, u, sensitive = true, minSdk = 29) {
        securityBiometricResultName(bm!!.canAuthenticate())
    }
    // Strong, weak and credential alone are fp.security.biometric.*; these are the combinations an app asks for.
    for (c in BIOMETRIC_CLASSES.drop(3)) {
        rows += field(
            "biometric.can_authenticate.${c.key}", s(R.string.biometric_can_authenticate, s(c.label)),
            "BiometricManager.canAuthenticate(${c.name}), API 30", perm, u, sensitive = true, minSdk = 30,
        ) { securityBiometricResultName(bm!!.canAuthenticate(c.flags)) }
    }
    rows += field(
        "biometric.can_authenticate.identity_check", s(R.string.biometric_identity_check), "BiometricManager.canAuthenticate(IDENTITY_CHECK), API 36",
        perm, u, sensitive = true, minSdk = 36,
    ) { securityBiometricResultName(bm!!.canAuthenticate(Authenticators.IDENTITY_CHECK)) }
    rows += field(
        "biometric.sensor_strengths", s(R.string.biometric_sensor_strengths), "BiometricManager.getBiometricSensorStrengths(), API 37, needs a wallet or device-policy role",
        Access.NormalPermission("android.permission.ACCESS_BIOMETRIC_SENSOR_STRENGTHS"), u, sensitive = true, minSdk = 37,
    ) { bm!!.biometricSensorStrengths.entries.joinToString(", ") { "modality ${it.key}: ${it.value}" } }
    // The strings: the wording differs by what is set up, so it hints at fingerprint, face or both.
    for (c in BIOMETRIC_CLASSES) {
        val strings = if (Build.VERSION.SDK_INT >= 31) runCatching { bm!!.getStrings(c.flags) } else Result.failure(UnsupportedOperationException())
        val source = "BiometricManager.getStrings(${c.name}), API 31"
        fun text(read: (BiometricManager.Strings) -> CharSequence?) = strings.getOrThrow().let(read)?.toString() ?: FieldValue.Unavailable("null")
        rows += field("biometric.strings.${c.key}.button_label", s(R.string.biometric_string_button, s(c.label)), "$source, getButtonLabel()", perm, u, sensitive = true, minSdk = 31) { text { it.buttonLabel } }
        rows += field("biometric.strings.${c.key}.prompt_message", s(R.string.biometric_string_prompt, s(c.label)), "$source, getPromptMessage()", perm, u, sensitive = true, minSdk = 31) { text { it.promptMessage } }
        rows += field("biometric.strings.${c.key}.setting_name", s(R.string.biometric_string_setting, s(c.label)), "$source, getSettingName()", perm, u, sensitive = true, minSdk = 31) { text { it.settingName } }
    }
    rows += field("biometric.explanation.last_auth", s(R.string.biometric_explain_label), "BiometricManager.getLastAuthenticationTime(int)") { s(R.string.explain_biometric_last_auth) }
    val lastAuth = BIOMETRIC_CLASSES.take(4)
    for (c in lastAuth) {
        rows += field(
            "biometric.last_auth.${c.key}", s(R.string.biometric_last_auth, s(c.label)),
            "BiometricManager.getLastAuthenticationTime(${c.name}), API 35, elapsedRealtime base", perm, u, sensitive = true, minSdk = 35,
        ) { securityLastAuthText(bm!!.getLastAuthenticationTime(c.flags), SystemClock.elapsedRealtime()) }
    }
    return rows
}
