// SPDX-License-Identifier: GPL-3.0-or-later
// DEPRECATION: the subtype locale, USE_FINGERPRINT and TTS_DEFAULT_SYNTH are deprecated and still what fingerprinting code reads.
// InlinedApi: USE_BIOMETRIC is a plain string and is only checked on the releases that know it.
@file:Suppress("DEPRECATION", "InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.WallpaperManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.fonts.SystemFonts
import android.hardware.biometrics.BiometricManager
import android.media.RingtoneManager
import android.os.Build
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.net.NetworkInterface

// What the user has chosen, installed or set up. These values differ from person to person
// on the same model, which is why fingerprinting code collects them. All are tagged sensitive.

internal fun personalFields(context: Context): List<Field> =
    ringtoneFields(context) + appFields(context) + imeFields(context) + fontFields(context) +
        accessibilityFields(context) + wallpaperFields(context) + ttsFields(context) + accountFields(context) +
        telephonyFields(context) + addressFields(context) + securityFields(context)

private fun ringtoneFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val kinds = listOf(
        Triple("ringtone", RingtoneManager.TYPE_RINGTONE, R.string.fp_ringtone_ringtone),
        Triple("notification", RingtoneManager.TYPE_NOTIFICATION, R.string.fp_ringtone_notification),
        Triple("alarm", RingtoneManager.TYPE_ALARM, R.string.fp_ringtone_alarm),
    )
    val defaults = kinds.flatMap { (key, type, label) ->
        val uri = runCatching { RingtoneManager.getActualDefaultRingtoneUri(context, type) }
        val name = key.uppercase()
        listOf(
            // The URI of a sound the user picked carries its title and media ID.
            field(
                "fp.ringtone.default.$key.uri", context.getString(R.string.fp_ringtone_uri, s(label)),
                "RingtoneManager.getActualDefaultRingtoneUri(TYPE_$name)", stability = Stability.USER_CHANGEABLE, sensitive = true,
            ) { uri.getOrThrow() ?: FieldValue.Unavailable(s(R.string.fp_not_set)) },
            field(
                "fp.ringtone.default.$key.title", context.getString(R.string.fp_ringtone_title, s(label)),
                "RingtoneManager.getRingtone(uri).getTitle()", stability = Stability.USER_CHANGEABLE, sensitive = true,
            ) {
                val sound = uri.getOrThrow() ?: return@field FieldValue.Unavailable(s(R.string.fp_not_set))
                withTimeout { RingtoneManager.getRingtone(context, sound)?.getTitle(context) }
            },
        )
    }
    // The reference notes that the list differs depending on READ_EXTERNAL_STORAGE. Without it
    // the built-in sounds are listed, which vary by maker and OS build.
    val list = listRows(context, 
        "fp.ringtone.list", s(R.string.fp_ringtone_list), "RingtoneManager.setType(TYPE_ALL), getCursor()",
        sensitive = true,
    ) {
        withTimeout {
            val cursor = RingtoneManager(context).apply { setType(RingtoneManager.TYPE_ALL) }.cursor
            // The manager is not kept, so its cursor is closed here.
            cursor.use {
                generateSequence { if (it.moveToNext()) it else null }.map { row ->
                    row.getString(RingtoneManager.TITLE_COLUMN_INDEX).orEmpty() to
                        "${row.getString(RingtoneManager.URI_COLUMN_INDEX)}/${row.getLong(RingtoneManager.ID_COLUMN_INDEX)}"
                }.toList()
            }
        }
    }
    return defaults + list
}

/**
 * System and user apps as two hashed sets. The identifiers tab has the hash of all packages
 * together (id.other.installed_packages) and the apps tab will list each one. Without
 * QUERY_ALL_PACKAGES an app targeting API 30 or later gets a filtered list.
 */
@SuppressLint("QueryPermissionsNeeded")
private fun appFields(context: Context): List<Field> {
    val apps = runCatching { context.packageManager.getInstalledApplications(0) }
    val system = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
    val access = Access.NormalPermission(Manifest.permission.QUERY_ALL_PACKAGES)
    val source = "PackageManager.getInstalledApplications(0), ApplicationInfo.flags & FLAG_SYSTEM"
    return listOf(
        // Preinstalled apps differ by maker, carrier and region, and change with OS updates.
        field("fp.apps.system", context.getString(R.string.fp_apps_system), source, access, sensitive = true) {
            FingerprintHash.listSummary(context, apps.getOrThrow().filter { it.flags and system != 0 }.map { it.packageName })
        },
        field("fp.apps.user", context.getString(R.string.fp_apps_user), source, access, Stability.USER_CHANGEABLE, sensitive = true) {
            FingerprintHash.listSummary(context, apps.getOrThrow().filter { it.flags and system == 0 }.map { it.packageName })
        },
    )
}

private fun subtypeLocales(imm: InputMethodManager, ime: InputMethodInfo): List<String> =
    imm.getEnabledInputMethodSubtypeList(ime, true).map { st -> st.languageTag.ifEmpty { st.locale }.ifEmpty { "any" } + " " + st.mode }

/**
 * Keyboards. The subtypes of the enabled keyboards are the languages the user types in.
 * The lists follow package visibility, so an app without QUERY_ALL_PACKAGES may see fewer.
 */
private fun imeFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val imm = context.getSystemService(InputMethodManager::class.java)
    val enabled = runCatching { imm.enabledInputMethodList }
    return listOf(
        field(
            "fp.ime.default", s(R.string.fp_ime_default), "Settings.Secure.DEFAULT_INPUT_METHOD",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) },
        field(
            "fp.ime.enabled", s(R.string.fp_ime_enabled), "InputMethodManager.getEnabledInputMethodList()",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { FingerprintHash.listSummary(context, enabled.getOrThrow().map { it.id }) },
        field(
            "fp.ime.subtype_locales", s(R.string.fp_ime_subtype_locales),
            "InputMethodManager.getEnabledInputMethodSubtypeList(): getLanguageTag(), getMode()",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { enabled.getOrThrow().flatMap { subtypeLocales(imm, it) }.distinct().sorted() },
    ) + listRows(context, 
        "fp.ime.installed", s(R.string.fp_ime_installed), "InputMethodManager.getInputMethodList()",
        Stability.USER_CHANGEABLE, sensitive = true,
    ) {
        val on = enabled.getOrThrow().mapTo(HashSet()) { it.id }
        imm.inputMethodList.map { ime ->
            ime.id to if (ime.id in on) "enabled: ${subtypeLocales(imm, ime).joinToString(", ")}" else "installed, not enabled"
        }
    }
}

// Below API 29 there is no font API. The directory listing of /system/fonts in the system tab
// (file.system.fonts) is what fingerprinting code falls back to.
private fun fontFields(context: Context): List<Field> = listRows(context, 
    "fp.fonts", context.getString(R.string.fp_fonts),
    "SystemFonts.getAvailableFonts(): getFile(), getStyle(), getLocaleList()", minSdk = 29,
) {
    SystemFonts.getAvailableFonts().groupBy { it.file?.name ?: "no file" }.map { (file, fonts) ->
        val styles = fonts.map { "${it.style.weight}${if (it.style.slant == 0) "" else " italic"}" }.distinct().sorted()
        val locales = fonts.map { it.localeList.toLanguageTags() }.filter { it.isNotEmpty() }.distinct().sorted()
        file to "weights ${styles.joinToString("/")}" + if (locales.isEmpty()) "" else ", locales ${locales.joinToString("/")}"
    }
}

// These can reveal a disability. The reference states no permission for any of them.
private fun accessibilityFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val manager = context.getSystemService(AccessibilityManager::class.java)
    return listOf(
        field(
            "fp.accessibility.enabled", s(R.string.fp_accessibility_enabled),
            "AccessibilityManager.isEnabled(), isTouchExplorationEnabled()", stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { "enabled ${manager.isEnabled}, touch exploration ${manager.isTouchExplorationEnabled}" },
        field(
            "fp.accessibility.installed_services", s(R.string.fp_accessibility_installed),
            "AccessibilityManager.getInstalledAccessibilityServiceList()", stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { FingerprintHash.listSummary(context, manager.installedAccessibilityServiceList.map { it.id }) },
    ) + listRows(context, 
        "fp.accessibility.enabled_services", s(R.string.fp_accessibility_services),
        "AccessibilityManager.getEnabledAccessibilityServiceList(FEEDBACK_ALL_MASK)", Stability.USER_CHANGEABLE, sensitive = true,
    ) {
        manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).map {
            it.id to "feedback ${AccessibilityServiceInfo.feedbackTypeToString(it.feedbackType)}"
        }
    }
}

private fun hex(colour: Int): String = "#%08x".format(colour)

/**
 * The wallpaper image itself needs a permission. Its dominant colours, its change counter
 * and the Material You palette derived from it do not, according to the reference.
 */
private fun wallpaperFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val manager = WallpaperManager.getInstance(context)
    val kinds = listOf(
        Triple("system", WallpaperManager.FLAG_SYSTEM, R.string.fp_wallpaper_home),
        Triple("lock", WallpaperManager.FLAG_LOCK, R.string.fp_wallpaper_lock),
    )
    return kinds.flatMap { (key, flag, label) ->
        val name = "FLAG_${key.uppercase()}"
        listOf(
            // The reference warns that this call goes through IPC and can take a while.
            field(
                "fp.wallpaper.colours.$key", context.getString(R.string.fp_wallpaper_colours, s(label)),
                "WallpaperManager.getWallpaperColors($name)", stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 27,
            ) {
                val colours = withTimeout { manager.getWallpaperColors(flag) } ?: return@field FieldValue.Unavailable(s(R.string.fp_wallpaper_none))
                listOfNotNull(colours.primaryColor, colours.secondaryColor, colours.tertiaryColor).joinToString(", ") { hex(it.toArgb()) }
            },
            // A counter that goes up each time a wallpaper is set. A negative value means none is set for this kind.
            field(
                "fp.wallpaper.id.$key", context.getString(R.string.fp_wallpaper_id, s(label)),
                "WallpaperManager.getWallpaperId($name)", stability = Stability.USER_CHANGEABLE, sensitive = true,
            ) { manager.getWallpaperId(flag) },
        )
    } + listOf(
        // Null for a static image. On Android 14 and later the live wallpaper's package must be visible to the caller.
        field(
            "fp.wallpaper.live", s(R.string.fp_wallpaper_live), "WallpaperManager.getWallpaperInfo()",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { manager.wallpaperInfo?.component?.flattenToShortString() ?: FieldValue.Unavailable(s(R.string.fp_wallpaper_static)) },
        field(
            "fp.wallpaper.dynamic_colours", s(R.string.fp_wallpaper_dynamic),
            "Context.getColor(android.R.color.system_accent1_500, system_accent2_500, system_accent3_500, system_neutral1_500)",
            stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 31,
        ) {
            listOf(
                android.R.color.system_accent1_500, android.R.color.system_accent2_500,
                android.R.color.system_accent3_500, android.R.color.system_neutral1_500,
            ).joinToString(", ") { hex(context.getColor(it)) }
        },
    )
}

// The engines are found by their service intent, which needs package visibility. Nothing is
// bound and no engine is started.
@SuppressLint("QueryPermissionsNeeded")
private fun ttsFields(context: Context): List<Field> = listRows(context, 
    "fp.tts.engines", context.getString(R.string.fp_tts_engines),
    "PackageManager.queryIntentServices(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)",
    Stability.USER_CHANGEABLE, sensitive = true, Access.NormalPermission(Manifest.permission.QUERY_ALL_PACKAGES),
) {
    context.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0).map {
        it.serviceInfo.packageName to it.serviceInfo.name
    }
} + field(
    "fp.tts.default", context.getString(R.string.fp_tts_default), "Settings.Secure.TTS_DEFAULT_SYNTH",
    stability = Stability.USER_CHANGEABLE, sensitive = true,
) {
    Settings.Secure.getString(context.contentResolver, Settings.Secure.TTS_DEFAULT_SYNTH)
        ?: FieldValue.Unavailable(context.getString(R.string.fp_not_set))
}

// Since API 26 getAccounts() only returns accounts whose authenticator shares this app's
// signature, or that the user has made visible. The reference says the authenticator types
// need no permission and, for targetSdk 34 or later, follow package visibility. They show
// which account-providing apps are installed.
private fun accountFields(context: Context): List<Field> {
    val manager = AccountManager.get(context)
    return listRows(context, 
        "fp.accounts.authenticator_types", context.getString(R.string.fp_accounts_types), "AccountManager.getAuthenticatorTypes()",
        Stability.USER_CHANGEABLE, sensitive = true,
    ) { manager.authenticatorTypes.map { it.type to it.packageName } } + field(
        "fp.accounts.visible", context.getString(R.string.fp_accounts_visible), "AccountManager.getAccounts()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { manager.accounts.let { all -> "${all.size} visible to this app" + all.joinToString("") { ", ${it.type}" } } }
}

// The reference lists no permission for these getters, only telephony features. A device
// without the feature may throw, which the row shows. The SIM operator stays the same while
// roaming, so it tells the home country and carrier.
private fun telephonyFields(context: Context): List<Field> {
    val telephony = context.getSystemService(TelephonyManager::class.java)
    fun row(key: String, label: Int, getter: String, read: () -> Any?) = field(
        "fp.telephony.$key", context.getString(label), "TelephonyManager.$getter()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { read() ?: FieldValue.Unavailable(context.getString(R.string.fp_not_reported)) }
    return listOf(
        row("sim_operator", R.string.fp_tel_sim_operator, "getSimOperator") { telephony.simOperator?.ifEmpty { null } },
        row("sim_operator_name", R.string.fp_tel_sim_operator_name, "getSimOperatorName") { telephony.simOperatorName?.ifEmpty { null } },
        row("sim_country", R.string.fp_tel_sim_country, "getSimCountryIso") { telephony.simCountryIso?.ifEmpty { null } },
        row("network_operator", R.string.fp_tel_network_operator, "getNetworkOperator") { telephony.networkOperator?.ifEmpty { null } },
        row("network_operator_name", R.string.fp_tel_network_operator_name, "getNetworkOperatorName") {
            telephony.networkOperatorName?.ifEmpty { null }
        },
        row("network_country", R.string.fp_tel_network_country, "getNetworkCountryIso") { telephony.networkCountryIso?.ifEmpty { null } },
        row("phone_type", R.string.fp_tel_phone_type, "getPhoneType") { telephony.phoneType },
        row("sim_state", R.string.fp_tel_sim_state, "getSimState") { telephony.simState },
        row("carrier_id", R.string.fp_tel_carrier_id, "getSimCarrierId, getSimCarrierIdName") {
            if (Build.VERSION.SDK_INT >= 28) "${telephony.simCarrierId} ${telephony.simCarrierIdName ?: ""}".trim() else FieldValue.Unsupported(28)
        },
    )
}

// Local addresses. The identifiers tab shows the hardware address of each interface
// (id.mac.network_interfaces). An interface named tun or ppp usually means a VPN is up.
private fun addressFields(context: Context): List<Field> = listOf(
    field(
        "fp.net.addresses", context.getString(R.string.fp_net_addresses), "NetworkInterface.getNetworkInterfaces(), getInetAddresses()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) {
        // Null on every emulator from API 26 to 36: without INTERNET the platform cannot list interfaces.
        NetworkInterface.getNetworkInterfaces()?.toList()?.filter { it.isUp }?.map { nic ->
            "${nic.name}=${nic.inetAddresses.toList().joinToString(" ") { it.hostAddress.orEmpty() }}"
        }?.sorted() ?: FieldValue.Unavailable(context.getString(R.string.no_interfaces_without_internet))
    },
)

private fun encryptionName(status: Int): String = when (status) {
    DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED -> "unsupported"
    DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE -> "inactive"
    DevicePolicyManager.ENCRYPTION_STATUS_ACTIVATING -> "activating"
    DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE -> "active"
    DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY -> "active, default key"
    DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER -> "active, per user"
    else -> "unknown"
} + " ($status)"

private fun biometricName(result: Int): String = when (result) {
    BiometricManager.BIOMETRIC_SUCCESS -> "enrolled and usable"
    BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "none enrolled"
    BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "no hardware"
    BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "hardware unavailable"
    BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> "security update required"
    else -> "other"
} + " ($result)"

/** Screen lock and biometric enrolment. The answers are yes or no. No biometric data is readable. */
private fun securityFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val keyguard = context.getSystemService(KeyguardManager::class.java)
    val biometric = Access.NormalPermission(Manifest.permission.USE_BIOMETRIC)
    fun strength(key: String, label: Int, name: String, authenticators: Int) = field(
        "fp.security.biometric.$key", s(label), "BiometricManager.canAuthenticate($name)", biometric,
        Stability.USER_CHANGEABLE, sensitive = true, minSdk = 30,
    ) { biometricName(context.getSystemService(BiometricManager::class.java).canAuthenticate(authenticators)) }
    return listOf(
        field(
            "fp.security.device_secure", s(R.string.fp_security_device_secure), "KeyguardManager.isDeviceSecure(), isKeyguardSecure()",
            stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { "PIN, pattern or password set: ${keyguard.isDeviceSecure}; keyguard secure, which also counts a locked SIM: ${keyguard.isKeyguardSecure}" },
        // FingerprintManager was deprecated in API 28 and is gone from the API 37 SDK, so it is
        // reached by reflection. Older fingerprinting libraries call it through the support
        // library. USE_FINGERPRINT is a normal permission, deprecated in API 28 for USE_BIOMETRIC.
        field(
            "fp.security.fingerprint", s(R.string.fp_security_fingerprint),
            "Context.getSystemService(\"fingerprint\"): FingerprintManager.isHardwareDetected(), hasEnrolledFingerprints(), by reflection",
            Access.NormalPermission(Manifest.permission.USE_FINGERPRINT), Stability.USER_CHANGEABLE, sensitive = true,
        ) {
            val manager = context.getSystemService("fingerprint") ?: return@field "no fingerprint service"
            fun ask(method: String) = manager.javaClass.getMethod(method).invoke(manager) as Boolean
            when {
                !ask("isHardwareDetected") -> "no fingerprint sensor"
                ask("hasEnrolledFingerprints") -> "sensor present, fingerprints enrolled"
                else -> "sensor present, none enrolled"
            }
        },
        strength("strong", R.string.fp_security_biometric_strong, "BIOMETRIC_STRONG", BiometricManager.Authenticators.BIOMETRIC_STRONG),
        strength("weak", R.string.fp_security_biometric_weak, "BIOMETRIC_WEAK", BiometricManager.Authenticators.BIOMETRIC_WEAK),
        strength("credential", R.string.fp_security_credential, "DEVICE_CREDENTIAL", BiometricManager.Authenticators.DEVICE_CREDENTIAL),
        // Written for device admin apps, but the reference states no permission and fingerprinting code calls it.
        field("fp.security.encryption_status", s(R.string.fp_security_encryption), "DevicePolicyManager.getStorageEncryptionStatus()") {
            encryptionName(context.getSystemService(DevicePolicyManager::class.java).storageEncryptionStatus)
        },
    )
}
