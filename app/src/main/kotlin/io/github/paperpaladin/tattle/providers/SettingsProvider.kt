// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.field

/**
 * Settings, locale and time. Reads only: nothing is written, no default is changed and the clipboard
 * content is never read. Each group is built inside its own guard, so a group that fails while its rows
 * are being built shows one Blocked row and the other groups still appear.
 *
 * The spec names this entry point settingsFields(Context). That name is already taken in this package by
 * the internal function in FingerprintSettings.kt, which the fingerprint tab uses, and two functions with
 * the same signature cannot share a package. This one is settingsTabFields until that one is renamed.
 *
 * Left to the fingerprint tab, which already has them as fp.* rows: fonts (fp.fonts, one row per file),
 * the TTS engines and default (fp.tts.*), the authenticator types and getAccounts() (fp.accounts.*),
 * ringtone URIs and titles (fp.ringtone.*), the default input method and keyboards (fp.ime.*), the
 * accessibility services (fp.accessibility.*), wallpaper colours, ids and the live wallpaper (fp.wallpaper.*),
 * the zone, auto time and 12/24-hour choice (fp.time.*, fp.settings.*), and about 50 Settings keys.
 *
 * API levels and permissions were checked against api-versions.xml in android-37.2 and the SDK jar in
 * December 2026. Differences from the inventory are noted next to each group.
 */
fun settingsTabFields(context: Context): List<Field> {
    val translation = if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { startTranslationRead(context) }.getOrNull() else null
    return guarded("settings.tables") { settingsTableFields(context) } +
        guarded("locale") { settingsLocaleFields(context) } +
        guarded("time") { settingsTimeFields(context) } +
        guarded("notify") { settingsNotifyFields(context) } +
        guarded("role") { settingsRoleFields(context) } +
        guarded("clipboard") { settingsClipboardFields(context) } +
        guarded("account") { settingsAccountFields(context) } +
        guarded("settings.wallpaper") { settingsWallpaperFields(context) } + guarded("audit") { settingsAuditRows(context, translation) }
}

private fun guarded(id: String, build: () -> List<Field>): List<Field> =
    try {
        build()
    } catch (t: Throwable) {
        listOf(field("$id.group_failed", id, "settingsTabFields") { throw t })
    }
