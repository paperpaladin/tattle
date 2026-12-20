// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.accounts.AccountManager
import android.app.WallpaperManager
import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Accounts. Already covered by the fingerprint tab and not repeated: AccountManager.getAccounts()
// (fp.accounts.visible) and the authenticator types (fp.accounts.authenticator_types). Since API 26
// getAccounts() and getAccountsByType() return only the accounts whose authenticator shares this app's
// signing key, or that the authenticator or the user has made visible to it. For an ordinary app that
// is none, whatever the person has signed in to; GET_ACCOUNTS no longer changes that for targetSdk 26+.
// That depends on the Android version (26) and on the app's targetSdk, which only matters for old values.
private val ACCOUNT_TYPES = listOf("com.google", "com.android.exchange", "com.osp.app.signin", "com.xiaomi")

fun settingsAccountFields(context: Context): List<Field> {
    val manager = AccountManager.get(context)
    return ACCOUNT_TYPES.map { type ->
        field(
            "account.type.${type.replace('.', '_')}", context.getString(R.string.settings_account_type, type),
            "AccountManager.getAccountsByType(\"$type\")", stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) {
            val found = manager.getAccountsByType(type)
            if (found.isEmpty()) FieldValue.Unavailable(context.getString(R.string.settings_account_none)) else found.joinToString(", ") { it.name }
        }
    }
}

// Wallpaper beyond fp.wallpaper.* (colours, change counter per kind, live wallpaper component and the
// dynamic palette are there). The ids start with "settings." because the allowed prefixes of this section
// have no wallpaper one. getDesiredMinimumWidth/Height are the size the system would like a wallpaper
// image to be, not the screen size. isWallpaperSupported is API 23, isSetWallpaperAllowed API 24.
// Getting the image itself needs MANAGE_EXTERNAL_STORAGE or a privileged permission, so it is not tried.
fun settingsWallpaperFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val manager = WallpaperManager.getInstance(context)
    return listOf(
        field("settings.wallpaper.supported", s(R.string.settings_wallpaper_supported), "WallpaperManager.isWallpaperSupported()") { manager.isWallpaperSupported },
        field("settings.wallpaper.set_allowed", s(R.string.settings_wallpaper_allowed), "WallpaperManager.isSetWallpaperAllowed()", stability = Stability.USER_CHANGEABLE) {
            manager.isSetWallpaperAllowed
        },
        field("settings.wallpaper.min_width", s(R.string.settings_wallpaper_width), "WallpaperManager.getDesiredMinimumWidth()") {
            FieldValue.Ok(manager.desiredMinimumWidth.toString(), "px")
        },
        field("settings.wallpaper.min_height", s(R.string.settings_wallpaper_height), "WallpaperManager.getDesiredMinimumHeight()") {
            FieldValue.Ok(manager.desiredMinimumHeight.toString(), "px")
        },
    )
}
