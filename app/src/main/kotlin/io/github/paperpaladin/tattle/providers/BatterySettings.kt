// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.providers.BatteryLogic.SignChoice
import io.github.paperpaladin.tattle.providers.BatteryLogic.UnitChoice

/**
 * The user's correction for the battery current. Phones disagree on its unit and its sign, and the
 * app's guess can be wrong, so both can be set by hand. Stored in the app's own preferences.
 */
internal object BatterySettings {
    private const val PREFS = "tattle_battery"
    private const val UNIT = "current_unit"
    private const val SIGN = "current_sign"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun unit(context: Context): UnitChoice =
        UnitChoice.entries.firstOrNull { it.name == prefs(context).getString(UNIT, null) } ?: UnitChoice.AUTO

    fun sign(context: Context): SignChoice =
        SignChoice.entries.firstOrNull { it.name == prefs(context).getString(SIGN, null) } ?: SignChoice.AUTO

    fun set(context: Context, unit: UnitChoice, sign: SignChoice) {
        prefs(context).edit().putString(UNIT, unit.name).putString(SIGN, sign.name).apply()
    }

    /** Raw reading to milliamperes, positive while charging, with the stored choices applied. */
    fun milliamps(context: Context, raw: Int, status: Int): Double =
        BatteryLogic.milliamps(raw, status, unit(context), sign(context))
}
