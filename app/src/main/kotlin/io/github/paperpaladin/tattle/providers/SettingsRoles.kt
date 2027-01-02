// SPDX-License-Identifier: GPL-3.0-or-later
// DEPRECATION: the integer flag overload of resolveActivity is used because the typed flags exist only from 33.
@file:Suppress("DEPRECATION")

package io.github.paperpaladin.tattle.providers

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.provider.Telephony
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.telecom.TelecomManager
import android.view.autofill.AutofillManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import android.content.pm.PackageManager

// Roles and default apps. RoleManager.isRoleAvailable() and isRoleHeld() (API 29) answer for this app
// only: which app holds a role is a system API (getRoleHolders is @SystemApi), so the default apps are
// found the way any app does it, by asking what a standard intent resolves to. QUERY_ALL_PACKAGES is
// declared, so the answer is not hidden by package visibility. Nothing here depends on targetSdk.
//
// The roles are every ROLE_* constant in android-37.2 api-versions.xml (thirteen). The spec named
// "wallet" and "notes" and those exist (35 and 34); three more were added in the 37.2 minor release.
// Whether the spell checker and autofill settings keys are readable is unverified: they are hidden keys
// (selected_spell_checker) or a key that may be public (autofill_service); the result or refusal is shown.

fun settingsRoleFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val pm = context.packageManager
    val rows = mutableListOf<Field>()

    for (role in SETTINGS_ROLES) {
        rows += field(
            "role.${role.constant.removePrefix("ROLE_").lowercase()}", context.getString(R.string.settings_role, role.constant, role.sinceText),
            "RoleManager.isRoleAvailable(${role.constant}), RoleManager.isRoleHeld(${role.constant})",
            stability = Stability.USER_CHANGEABLE, minSdk = 29,
        ) {
            val roles = context.getSystemService(RoleManager::class.java)
            if (!roles.isRoleAvailable(role.value)) s(R.string.settings_role_unavailable)
            else context.getString(R.string.settings_role_available, roles.isRoleHeld(role.value).toString())
        }
    }

    rows += field(
        "role.default.sms", s(R.string.settings_default_sms), "Telephony.Sms.getDefaultSmsPackage(Context)",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { Telephony.Sms.getDefaultSmsPackage(context) ?: FieldValue.Unavailable(s(R.string.settings_default_none)) }
    rows += field(
        "role.default.dialer", s(R.string.settings_default_dialer), "TelecomManager.getDefaultDialerPackage()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { context.getSystemService(TelecomManager::class.java).defaultDialerPackage ?: FieldValue.Unavailable(s(R.string.settings_default_none)) }
    rows += field(
        "role.default.system_dialer", s(R.string.settings_system_dialer), "TelecomManager.getSystemDialerPackage()",
        stability = Stability.PER_BOOT, minSdk = 29,
    ) { context.getSystemService(TelecomManager::class.java).systemDialerPackage ?: FieldValue.Unavailable(s(R.string.settings_default_none)) }

    // A web link, the home screen and the assist action. "android" as the package means the system
    // resolver would ask the user, so no default is set.
    val browse = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE)
    rows += resolvedRow(context, "role.default.browser", R.string.settings_default_browser, "PackageManager.resolveActivity(ACTION_VIEW https://, MATCH_DEFAULT_ONLY)", browse)
    rows += resolvedRow(
        context, "role.default.launcher", R.string.settings_default_launcher, "PackageManager.resolveActivity(ACTION_MAIN, CATEGORY_HOME, MATCH_DEFAULT_ONLY)",
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
    )
    rows += resolvedRow(
        context, "role.default.assistant", R.string.settings_default_assistant, "PackageManager.resolveActivity(ACTION_ASSIST, MATCH_DEFAULT_ONLY)",
        Intent(Intent.ACTION_ASSIST),
    )

    rows += field(
        "role.default.spell_checker", s(R.string.settings_default_spell), "Settings.Secure.getString(\"selected_spell_checker\"), hidden key, an attempt",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { Settings.Secure.getString(context.contentResolver, "selected_spell_checker") ?: FieldValue.Unavailable(s(R.string.settings_null_value)) }
    rows += field(
        "role.default.autofill_setting", s(R.string.settings_default_autofill), "Settings.Secure.getString(\"autofill_service\"), key may be hidden, an attempt",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { Settings.Secure.getString(context.contentResolver, "autofill_service") ?: FieldValue.Unavailable(s(R.string.settings_null_value)) }
    // The public route: AutofillManager answers for the current user and needs no permission.
    rows += field(
        "role.default.autofill_service", s(R.string.settings_autofill_service), "AutofillManager.getAutofillServiceComponentName()",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 28,
    ) {
        context.getSystemService(AutofillManager::class.java).autofillServiceComponentName?.flattenToShortString()
            ?: FieldValue.Unavailable(s(R.string.settings_default_none))
    }

    rows += field(
        "role.speech.available", s(R.string.settings_speech_available), "SpeechRecognizer.isRecognitionAvailable(Context)",
        stability = Stability.USER_CHANGEABLE,
    ) { SpeechRecognizer.isRecognitionAvailable(context) }
    rows += field(
        "role.speech.on_device", s(R.string.settings_speech_on_device), "SpeechRecognizer.isOnDeviceRecognitionAvailable(Context)",
        stability = Stability.USER_CHANGEABLE, minSdk = 31,
    ) { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }
    rows += listRows(context, 
        "role.speech.services", s(R.string.settings_speech_services), "PackageManager.queryIntentServices(RecognitionService.SERVICE_INTERFACE)",
        stability = Stability.USER_CHANGEABLE,
    ) {
        pm.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0).map {
            "${it.serviceInfo.packageName}/${it.serviceInfo.name}" to it.loadLabel(pm).toString()
        }
    }
    return rows
}

private fun resolvedRow(context: Context, id: String, label: Int, source: String, intent: Intent): Field = field(
    id, context.getString(label), source, stability = Stability.USER_CHANGEABLE, sensitive = true,
) {
    val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        ?: return@field FieldValue.Unavailable(context.getString(R.string.settings_default_none))
    if (info.packageName == "android") context.getString(R.string.settings_default_chooser) else info.packageName
}
