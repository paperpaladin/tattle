// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import android.content.Context

/** Which elevated route the user chose. OFF is the default and runs nothing. */
enum class ElevatedMode { OFF, SHIZUKU, ROOT }

/**
 * The user's choice, kept in private preferences. This is the only gate: runElevated reads it on every call,
 * so nothing elevated runs while the mode is OFF.
 */
object ElevatedSettings {
    private const val FILE = "elevated"
    private const val KEY = "mode"

    fun mode(context: Context): ElevatedMode = try {
        ElevatedMode.valueOf(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: "OFF")
    } catch (e: Exception) {
        ElevatedMode.OFF // an unreadable or unknown value must never switch elevated access on
    }

    fun setMode(context: Context, mode: ElevatedMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
        // Leaving Shizuku closes its service connection, so nothing stays bound while the mode is not Shizuku.
        if (mode != ElevatedMode.SHIZUKU) releaseShizukuService()
    }
}
