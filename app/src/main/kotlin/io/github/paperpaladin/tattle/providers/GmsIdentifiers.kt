// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

// Google-tied identifiers, read without any Google library. On a device without Google
// Play services every row here is "not present".
//
// Needed in the manifest, which this file does not edit:
// - Package visibility for com.google.android.gms and com.google.android.gsf when targeting
//   30 or later: QUERY_ALL_PACKAGES, or <queries> entries for the two packages. Without it
//   Play services looks absent.
// - com.google.android.gms.permission.AD_ID (normal) when targeting 33 or later. Without it
//   the advertising ID comes back as all zeros.
// - com.google.android.providers.gsf.permission.READ_GSERVICES (normal) for the GSF ID.

private const val GMS = "com.google.android.gms"
const val AD_ID_PERMISSION = "com.google.android.gms.permission.AD_ID"
const val READ_GSERVICES_PERMISSION = "com.google.android.providers.gsf.permission.READ_GSERVICES"

// The service action, the interface name and the two transaction codes are not documented
// by Google. They are the ones the Play services client library uses, as seen in open
// source reimplementations. A Play services update could change them.
private const val AD_ID_ACTION = "com.google.android.gms.ads.identifier.service.START"
private const val AD_ID_INTERFACE = "com.google.android.gms.ads.identifier.internal.IAdvertisingIdService"
private const val TRANSACTION_GET_ID = 1
private const val TRANSACTION_IS_LIMIT_AD_TRACKING = 2

private class AdInfo(val id: String?, val limitAdTracking: Boolean)

private fun transact(binder: IBinder, code: Int, write: (Parcel) -> Unit = {}, read: (Parcel) -> Any?): Any? {
    val data = Parcel.obtain()
    val reply = Parcel.obtain()
    try {
        data.writeInterfaceToken(AD_ID_INTERFACE)
        write(data)
        binder.transact(code, data, reply, 0)
        reply.readException()
        return read(reply)
    } finally {
        data.recycle()
        reply.recycle()
    }
}

/** Binds to the Play services identifier service. Returns null when there is no such service. */
private fun bindAndReadAdInfo(context: Context): AdInfo? {
    val binders = LinkedBlockingQueue<IBinder>(1)
    val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            binders.offer(service)
        }

        override fun onServiceDisconnected(name: ComponentName) = Unit
    }
    val intent = Intent(AD_ID_ACTION).setPackage(GMS)
    val bound = if (Build.VERSION.SDK_INT >= 29) {
        // The callback runs on a binder thread, so waiting below is safe on any thread.
        context.bindService(intent, Context.BIND_AUTO_CREATE, Executor { it.run() }, connection)
    } else {
        context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }
    try {
        if (!bound) return null
        val binder = binders.poll(3, TimeUnit.SECONDS) ?: throw TimeoutException("$AD_ID_ACTION did not connect within 3 s")
        val id = transact(binder, TRANSACTION_GET_ID) { it.readString() } as String?
        // The argument is the client library's "paramBoolean", sent as true.
        val limit = transact(binder, TRANSACTION_IS_LIMIT_AD_TRACKING, { it.writeInt(1) }) { it.readInt() != 0 } as Boolean
        return AdInfo(id, limit)
    } finally {
        // The documentation says to unbind even when bindService() returned false.
        runCatching { context.unbindService(connection) }
    }
}

/**
 * Reads the advertising ID and the limit-ad-tracking flag. Never waits longer than five
 * seconds: the bind and both Binder calls run on a worker thread, because a Binder call
 * into a hung process has no timeout of its own.
 */
private fun readAdInfo(context: Context): AdInfo? {
    // Before API 29 the connection callback arrives on the main thread, which must be free to receive it.
    check(Build.VERSION.SDK_INT >= 29 || Looper.myLooper() != Looper.getMainLooper()) {
        "Before API 29 this read cannot run on the main thread"
    }
    val worker = Executors.newSingleThreadExecutor { Thread(it, "tattle-ad-id").apply { isDaemon = true } }
    try {
        return worker.submit(Callable { bindAndReadAdInfo(context) }).get(5, TimeUnit.SECONDS)
    } catch (e: ExecutionException) {
        throw e.cause ?: e // show the real exception text, not the wrapper
    } finally {
        worker.shutdownNow()
    }
}

internal fun gmsFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val notPresent = FieldValue.Unavailable(s(R.string.id_not_present))
    val adInfo = runCatching { readAdInfo(context) }
    return listOf(
        field("id.gms.play_services_version", s(R.string.id_gms_version), "PackageManager.getPackageInfo(\"$GMS\")") {
            try {
                val info = context.packageManager.getPackageInfo(GMS, 0)
                val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
                "${info.versionName} ($code)"
            } catch (_: PackageManager.NameNotFoundException) {
                notPresent
            }
        },
        // The user can reset or delete the advertising ID in Settings.
        field(
            "id.gms.advertising_id", s(R.string.id_gms_advertising_id), "Binder: $AD_ID_INTERFACE.getId()",
            access = Access.NormalPermission(AD_ID_PERMISSION), stability = Stability.USER_CHANGEABLE, sensitive = true,
        ) { adInfo.getOrThrow()?.let { it.id ?: FieldValue.Unavailable("null") } ?: notPresent },
        field(
            "id.gms.limit_ad_tracking", s(R.string.id_gms_limit_ad_tracking), "Binder: $AD_ID_INTERFACE.isLimitAdTrackingEnabled()",
            stability = Stability.USER_CHANGEABLE,
        ) { adInfo.getOrThrow()?.limitAdTracking ?: notPresent },
        // An attempt. The provider and its permission are not documented by Google.
        field(
            "id.gms.gsf_id", s(R.string.id_gms_gsf_id), "ContentResolver.query(content://com.google.android.gsf.gservices, \"android_id\")",
            access = Access.NormalPermission(READ_GSERVICES_PERMISSION), stability = Stability.UNTIL_FACTORY_RESET, sensitive = true,
        ) {
            val cursor = context.contentResolver.query(
                Uri.parse("content://com.google.android.gsf.gservices"), null, null, arrayOf("android_id"), null,
            ) ?: return@field FieldValue.Unavailable(s(R.string.id_gsf_no_provider))
            cursor.use {
                if (!it.moveToFirst() || it.columnCount < 2) return@use FieldValue.Unavailable(s(R.string.id_gsf_no_row))
                // The provider returns the ID as a decimal number. It is usually written in hex.
                val raw = it.getString(1) ?: return@use FieldValue.Unavailable(s(R.string.id_gsf_no_row))
                raw.toLongOrNull()?.let { n -> "${java.lang.Long.toHexString(n)} (decimal $raw)" } ?: raw
            }
        },
    )
}
