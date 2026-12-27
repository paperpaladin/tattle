// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.telephony.PhoneStateListener
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import android.telephony.ims.ImsManager
import android.telephony.ims.ImsStateCallback
import android.telephony.satellite.SatelliteManager
import android.telephony.satellite.SatelliteStateChangeListener
import androidx.annotation.RequiresApi
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** How long the section waits for the first callbacks. Every registration is made first, so the wait happens once. */
private const val WINDOW_MS = 300L

internal val cellDirectExecutor = Executor { it.run() }

/** What one brief round of callback registrations returned, by key. A key holds a value, an exception, or nothing (timed out). */
internal class CellLive {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private val values = LinkedHashMap<String, Any>()
    private val errors = LinkedHashMap<String, Throwable>()
    private var expected = 0
    var waitedMs = 0L
        private set

    fun expect(vararg keys: String) = lock.withLock { expected += keys.size }

    fun put(key: String, value: Any) = lock.withLock {
        if (key !in values) values[key] = value
        changed.signalAll()
    }

    fun fail(key: String, t: Throwable) = lock.withLock {
        errors[key] = t
        changed.signalAll()
    }

    fun failAll(t: Throwable, vararg keys: String) = keys.forEach { fail(it, t) }

    /** The value, or the exception the registration threw, or null when nothing arrived in time. */
    fun get(key: String): Any? = lock.withLock {
        errors[key]?.let { throw it }
        values[key]
    }

    fun await() {
        val start = System.nanoTime()
        lock.withLock {
            var left = TimeUnit.MILLISECONDS.toNanos(WINDOW_MS)
            while (values.size + errors.size < expected && left > 0) left = changed.awaitNanos(left)
        }
        waitedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)
    }
}

/**
 * Registers every callback that delivers a current value on registration and has no getter, waits once for up to
 * 300 ms, then unregisters each in a finally block. Read only: nothing here changes a setting or places a call.
 * - No-permission listeners (display info, data connection state, data activity, user mobile data state): the
 *   reference states no permission for them. TelephonyCallback from API 31, PhoneStateListener on API 30. Below 30
 *   the display info does not exist and these rows are Unsupported.
 * - READ_PHONE_STATE listeners (API 31): active data subscription, call state, message waiting, call forwarding.
 *   Registered only when the permission is granted, because a missing permission throws for the whole callback.
 * - Attempts that are expected to be refused: the carrier restriction status (READ_BASIC_PHONE_STATE and the
 *   carrier's allowlist), the satellite state listener (API 36) and the IMS state callbacks (READ_PRECISE_PHONE_STATE
 *   or privileged).
 */
internal fun cellLiveRead(context: Context): CellLive {
    val live = CellLive()
    val keysPlain = arrayOf("display", "data_connection", "data_activity", "user_mobile_data")
    val keysPhone = arrayOf("active_data_sub", "call_state", "message_waiting", "call_forwarding")
    val tm = try {
        cellTm(context)
    } catch (t: Throwable) {
        live.expect(*keysPlain)
        live.failAll(t, *keysPlain)
        return live
    }
    val cleanups = CopyOnWriteArrayList<() -> Unit>()
    var thread: HandlerThread? = null
    try {
        if (Build.VERSION.SDK_INT >= 31) {
            live.expect(*keysPlain)
            try {
                val cb = cellPlainCallback(live)
                tm.registerTelephonyCallback(cellDirectExecutor, cb)
                cleanups += { tm.unregisterTelephonyCallback(cb) }
            } catch (t: Throwable) {
                live.failAll(t, *keysPlain)
            }
            if (cellGranted(context, CELL_PHONE_STATE)) {
                live.expect(*keysPhone)
                try {
                    val cb = cellPhoneCallback(live)
                    tm.registerTelephonyCallback(cellDirectExecutor, cb)
                    cleanups += { tm.unregisterTelephonyCallback(cb) }
                } catch (t: Throwable) {
                    live.failAll(t, *keysPhone)
                }
            }
        } else if (Build.VERSION.SDK_INT == 30) {
            live.expect(*keysPlain)
            thread = HandlerThread("tattle-cell").also { it.start() }
            val handler = Handler(thread.looper)
            // Registered and removed on the same thread, in that order: the removal is queued behind the
            // registration. Kept in the shared list, a registration that ran after the list was read was never removed.
            var listener: PhoneStateListener? = null
            handler.post {
                try {
                    listener = cellLegacyListener(live).also { tm.listen(it, LEGACY_EVENTS) }
                } catch (t: Throwable) {
                    live.failAll(t, *keysPlain)
                }
            }
            cleanups += { handler.post { listener?.let { runCatching { tm.listen(it, PhoneStateListener.LISTEN_NONE) } } } }
        }
        if (Build.VERSION.SDK_INT >= 34) cellProbeCarrierRestriction(live, tm)
        if (Build.VERSION.SDK_INT >= 36) cellProbeSatellite(context, live, cleanups)
        if (Build.VERSION.SDK_INT >= 33) cellProbeIms(context, live, cleanups)
        live.await()
    } finally {
        // Runs before quitSafely, so a removal posted to the handler thread still runs: quitSafely finishes what is queued.
        cleanups.forEach { runCatching { it() } }
        thread?.quitSafely()
    }
    return live
}

// PhoneStateListener flags on API 30: data connection (64), data activity (128), user mobile data (0x80000), display info (0x100000).
private const val LEGACY_EVENTS = 64 or 128 or 0x00080000 or 0x00100000

@RequiresApi(31)
private fun cellPlainCallback(live: CellLive) = object : TelephonyCallback(),
    TelephonyCallback.DisplayInfoListener,
    TelephonyCallback.DataConnectionStateListener,
    TelephonyCallback.DataActivityListener,
    TelephonyCallback.UserMobileDataStateListener {
    override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) = live.put("display", telephonyDisplayInfo)
    override fun onDataConnectionStateChanged(state: Int, networkType: Int) = live.put("data_connection", state to networkType)
    override fun onDataActivity(direction: Int) = live.put("data_activity", direction)
    override fun onUserMobileDataStateChanged(enabled: Boolean) = live.put("user_mobile_data", enabled)
}

@RequiresApi(31)
private fun cellPhoneCallback(live: CellLive) = object : TelephonyCallback(),
    TelephonyCallback.ActiveDataSubscriptionIdListener,
    TelephonyCallback.CallStateListener,
    TelephonyCallback.MessageWaitingIndicatorListener,
    TelephonyCallback.CallForwardingIndicatorListener {
    override fun onActiveDataSubscriptionIdChanged(subId: Int) = live.put("active_data_sub", subId)
    override fun onCallStateChanged(state: Int) = live.put("call_state", state)
    override fun onMessageWaitingIndicatorChanged(mwi: Boolean) = live.put("message_waiting", mwi)
    override fun onCallForwardingIndicatorChanged(cfi: Boolean) = live.put("call_forwarding", cfi)
}

@Suppress("DEPRECATION")
@RequiresApi(30)
private fun cellLegacyListener(live: CellLive) = object : PhoneStateListener() {
    override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) = live.put("display", telephonyDisplayInfo)
    override fun onDataConnectionStateChanged(state: Int, networkType: Int) = live.put("data_connection", state to networkType)
    override fun onDataActivity(direction: Int) = live.put("data_activity", direction)
    override fun onUserMobileDataStateChanged(enabled: Boolean) = live.put("user_mobile_data", enabled)
}

@RequiresApi(34)
private fun cellProbeCarrierRestriction(live: CellLive, tm: TelephonyManager) {
    live.expect("carrier_restriction")
    try {
        tm.getCarrierRestrictionStatus(cellDirectExecutor) { status -> live.put("carrier_restriction", status) }
    } catch (t: Throwable) {
        live.fail("carrier_restriction", t)
    }
}

@RequiresApi(36)
private fun cellProbeSatellite(context: Context, live: CellLive, cleanups: MutableList<() -> Unit>) {
    live.expect("satellite")
    try {
        val sat = context.getSystemService(SatelliteManager::class.java) ?: error("the system returned no SatelliteManager")
        val listener = SatelliteStateChangeListener { enabled -> live.put("satellite", enabled) }
        sat.registerStateChangeListener(cellDirectExecutor, listener)
        cleanups += { sat.unregisterStateChangeListener(listener) }
    } catch (t: Throwable) {
        live.fail("satellite", t)
    }
}

@RequiresApi(33)
private fun cellProbeIms(context: Context, live: CellLive, cleanups: MutableList<() -> Unit>) {
    live.expect("ims_mmtel", "ims_rcs", "ims_rcs_registration")
    val subId = SubscriptionManager.getDefaultSubscriptionId()
    val ims = context.getSystemService(ImsManager::class.java)
    fun callback(key: String) = object : ImsStateCallback() {
        override fun onAvailable() = live.put(key, "available")
        override fun onUnavailable(reason: Int) = live.put(key, "unavailable: ${cellImsReasonName(reason)}")
        override fun onError() = live.put(key, "error")
    }
    try {
        val mmtel = (ims ?: error("the system returned no ImsManager")).getImsMmTelManager(subId)
        val cb = callback("ims_mmtel")
        mmtel.registerImsStateCallback(cellDirectExecutor, cb)
        cleanups += { mmtel.unregisterImsStateCallback(cb) }
    } catch (t: Throwable) {
        live.fail("ims_mmtel", t)
    }
    try {
        val rcs = (ims ?: error("the system returned no ImsManager")).getImsRcsManager(subId)
        val cb = callback("ims_rcs")
        rcs.registerImsStateCallback(cellDirectExecutor, cb)
        cleanups += { rcs.unregisterImsStateCallback(cb) }
    } catch (t: Throwable) {
        live.fail("ims_rcs", t)
    }
    try {
        val rcs = (ims ?: error("the system returned no ImsManager")).getImsRcsManager(subId)
        rcs.getRegistrationState(cellDirectExecutor) { state -> live.put("ims_rcs_registration", cellImsRegistrationName(state)) }
    } catch (t: Throwable) {
        live.fail("ims_rcs_registration", t)
    }
}
