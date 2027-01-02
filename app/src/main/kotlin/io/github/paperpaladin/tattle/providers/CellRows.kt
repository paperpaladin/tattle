// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import android.telephony.TelephonyManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.FieldValue

// Shared helpers for the cellular tab: the permission names, the access tiers and the permission check.

internal const val CELL_BASIC_PHONE_STATE = "android.permission.READ_BASIC_PHONE_STATE"
internal const val CELL_PHONE_STATE = Manifest.permission.READ_PHONE_STATE
internal const val CELL_FINE_LOCATION = Manifest.permission.ACCESS_FINE_LOCATION
internal const val CELL_PHONE_NUMBERS = Manifest.permission.READ_PHONE_NUMBERS
internal const val CELL_NETWORK_STATE = "android.permission.ACCESS_NETWORK_STATE"

/** READ_BASIC_PHONE_STATE is a normal permission from API 33. Before that, the same reads need the runtime READ_PHONE_STATE. */
internal val cellAccessBasic: Access =
    if (Build.VERSION.SDK_INT >= 33) Access.NormalPermission(CELL_BASIC_PHONE_STATE) else Access.RuntimePermission(CELL_PHONE_STATE)
internal val cellAccessNetworkState = Access.NormalPermission(CELL_NETWORK_STATE)
internal val cellAccessPhone = Access.RuntimePermission(CELL_PHONE_STATE)
internal val cellAccessFine = Access.RuntimePermission(CELL_FINE_LOCATION)
internal val cellAccessNumbers = Access.RuntimePermission(CELL_PHONE_NUMBERS)

/** Privileged permissions (READ_PRIVILEGED_PHONE_STATE, READ_PRECISE_PHONE_STATE) cannot be granted to an ordinary app. */
internal val cellAccessPrivileged = Access.Shizuku

internal fun cellGranted(context: Context, permission: String): Boolean =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/** The read, or NeedsPermission when the runtime permission has not been granted. */
internal inline fun cellGated(context: Context, permission: String, read: () -> Any?): Any? =
    if (cellGranted(context, permission)) read() else FieldValue.NeedsPermission(permission)

/** The first missing permission of the list, or the read when all are granted. */
internal inline fun cellGatedAll(context: Context, permissions: List<String>, read: () -> Any?): Any? {
    val missing = permissions.firstOrNull { !cellGranted(context, it) }
    return if (missing == null) read() else FieldValue.NeedsPermission(missing)
}

/** The TelephonyManager, or an exception whose text says there is none. A device with no telephony may still have one. */
internal fun cellTm(context: Context): TelephonyManager =
    context.getSystemService(TelephonyManager::class.java) ?: error(context.getString(R.string.cell_no_manager))

/** A number with a unit, or null (shown as unavailable) when the modem gave Integer.MAX_VALUE. */
internal fun cellValue(text: String?, unit: String? = null): Any? = text?.let { FieldValue.Ok(it, unit) }

/**
 * The number of SIM slots to probe one by one, at least 1 and at most 4. phoneCount (API 23) covers dual-SIM
 * phones before Android 11, and the larger of the two covers a dual-SIM phone set to use one SIM at a time.
 */
@Suppress("DEPRECATION")
internal fun cellSlotCount(tm: TelephonyManager): Int =
    maxOf(tm.phoneCount, if (android.os.Build.VERSION.SDK_INT >= 30) tm.supportedModemCount else 1).coerceIn(1, 4)

/** A read that only runs at minSdk or later; earlier it is Unsupported. For rows built in a loop with one shared id. */
@ChecksSdkIntAtLeast(parameter = 0, lambda = 1)
internal inline fun cellApi(minSdk: Int, read: () -> Any?): Any? =
    if (Build.VERSION.SDK_INT >= minSdk) read() else FieldValue.Unsupported(minSdk)
