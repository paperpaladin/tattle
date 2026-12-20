// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothLeAudio
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.ranging.RangingCapabilities
import android.ranging.RangingManager
import android.se.omapi.SEService
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * The one shared wait for every callback in the radio tab. All of them are registered together, the provider waits
 * once for at most this long, and each is then unregistered or closed in a finally block. The section therefore
 * costs about this much time in total, not this much per callback.
 */
internal const val RADIO_WINDOW_MS = 400L

/** The satellite state of the first GnssStatus callback that arrived. Nothing here is a position. */
internal class GnssSnapshot(
    val total: Int,
    val usedInFix: Int,
    /** Constellation type to (satellites seen, satellites used in the fix). */
    val perConstellation: Map<Int, Pair<Int, Int>>,
    val cn0DbHz: List<Float>,
    val carrierFrequenciesHz: List<Float>,
)

/** What the callbacks reported, or why one was not started. A null result with a null skip reason means nothing arrived in time. */
internal class RadioLive {
    @Volatile var gnss: GnssSnapshot? = null
    @Volatile var gnssSkip: String? = null
    @Volatile var gnssError: Throwable? = null

    @Volatile var a2dpCodecs: Result<String>? = null
    @Volatile var a2dpSkip: String? = null

    @Volatile var leAudioConnected: Result<Int>? = null
    @Volatile var leAudioSkip: String? = null

    /** One text per OMAPI reader. */
    @Volatile var omapiReaders: Result<List<String>>? = null
    @Volatile var omapiSkip: String? = null

    /** A RangingCapabilities, held as Any because the class does not exist before Android 16. */
    @Volatile var ranging: Any? = null
    @Volatile var rangingSkip: String? = null
    @Volatile var rangingError: Throwable? = null
}

internal fun radioGranted(context: Context, permission: String): Boolean =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/**
 * Registers the GNSS status callback, the A2DP and LE Audio profile proxies, the OMAPI service and the ranging
 * capabilities callback together, waits once, then unregisters everything. No permission is requested here: a
 * callback is only started when its permission is already granted. Nothing starts a scan, a fix request or a
 * transmission. Every start sits in its own try block, so one failure leaves the others running.
 */
internal fun radioCollectLive(context: Context): RadioLive {
    val live = RadioLive()
    val thread = HandlerThread("tattle-radio-callbacks").apply { start() }
    val handler = Handler(thread.looper)
    val latch = CountDownLatch(5)
    val finishers = mutableListOf<() -> Unit>()
    try {
        radioStartGnss(context, handler, live, latch)?.let(finishers::add)
        radioStartProfiles(context, live, latch)
        radioStartOmapi(context, handler, live, latch)?.let(finishers::add)
        radioStartRanging(context, handler, live, latch)?.let(finishers::add)
        latch.await(RADIO_WINDOW_MS, TimeUnit.MILLISECONDS)
    } finally {
        // Reads that need the service still connected run before it is shut down, in the order started.
        finishers.forEach { runCatching(it) }
        thread.quitSafely()
    }
    return live
}

@Suppress("DEPRECATION")
private fun radioStartGnss(context: Context, handler: Handler, live: RadioLive, latch: CountDownLatch): (() -> Unit)? {
    val lm = context.getSystemService(LocationManager::class.java)
    when {
        lm == null -> live.gnssSkip = "no location service"
        !radioGranted(context, Manifest.permission.ACCESS_FINE_LOCATION) -> live.gnssSkip = Manifest.permission.ACCESS_FINE_LOCATION
    }
    if (live.gnssSkip != null || lm == null) {
        latch.countDown()
        return null
    }
    val callback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            val first = live.gnss == null
            live.gnss = radioSnapshot(status)
            if (first) latch.countDown()
        }
    }
    return try {
        // The Handler overload exists from API 24, so it works at minSdk 26. The Executor overload is API 30.
        if (lm.registerGnssStatusCallback(callback, handler)) {
            val finish: () -> Unit = { lm.unregisterGnssStatusCallback(callback) }
            finish
        } else {
            live.gnssError = IllegalStateException("registerGnssStatusCallback() returned false")
            latch.countDown()
            null
        }
    } catch (t: Throwable) {
        live.gnssError = t
        latch.countDown()
        null
    }
}

private fun radioSnapshot(status: GnssStatus): GnssSnapshot {
    val seen = mutableMapOf<Int, Int>()
    val used = mutableMapOf<Int, Int>()
    val cn0 = mutableListOf<Float>()
    val freqs = mutableListOf<Float>()
    var usedTotal = 0
    for (i in 0 until status.satelliteCount) {
        val c = status.getConstellationType(i)
        seen[c] = (seen[c] ?: 0) + 1
        if (status.usedInFix(i)) {
            used[c] = (used[c] ?: 0) + 1
            usedTotal++
        }
        if (status.getCn0DbHz(i) > 0f) cn0 += status.getCn0DbHz(i)
        if (status.hasCarrierFrequencyHz(i)) freqs += status.getCarrierFrequencyHz(i)
    }
    return GnssSnapshot(status.satelliteCount, usedTotal, seen.mapValues { (c, n) -> n to (used[c] ?: 0) }, cn0, freqs)
}

/**
 * The A2DP proxy (supported codec list) and the LE Audio proxy (connected device count). A profile proxy connects
 * on the main thread, so the work is done in its callback and the proxy is closed there, even if the callback comes
 * after the window has ended. The latch is counted down once for each of the two.
 */
private fun radioStartProfiles(context: Context, live: RadioLive, latch: CountDownLatch) {
    val adapter = try {
        context.getSystemService(BluetoothManager::class.java)?.adapter
    } catch (t: Throwable) {
        null
    }
    val skip = when {
        adapter == null -> "no Bluetooth adapter"
        !btConnectGranted(context) -> btConnectName()
        !adapter.isEnabled -> "Bluetooth is off"
        else -> null
    }
    if (skip != null || adapter == null) {
        live.a2dpSkip = skip
        live.leAudioSkip = skip
        latch.countDown()
        latch.countDown()
        return
    }
    if (Build.VERSION.SDK_INT < 35) {
        live.a2dpSkip = "BluetoothA2dp.getSupportedCodecTypes() is API 35"
        latch.countDown()
    } else {
        radioProxy(context, adapter, BluetoothProfile.A2DP, latch) { proxy ->
            live.a2dpCodecs = runCatching { (proxy as BluetoothA2dp).supportedCodecTypes.joinToString(", ") { it.codecName } }
        } ?: run {
            live.a2dpCodecs = Result.failure(IllegalStateException("getProfileProxy() returned false"))
            latch.countDown()
        }
    }
    if (Build.VERSION.SDK_INT < 33) {
        live.leAudioSkip = "LE Audio is API 33"
        latch.countDown()
    } else {
        radioProxy(context, adapter, BluetoothProfile.LE_AUDIO, latch) { proxy ->
            live.leAudioConnected = runCatching { (proxy as BluetoothLeAudio).connectedDevices.size }
        } ?: run {
            live.leAudioConnected = Result.failure(IllegalStateException("getProfileProxy() returned false"))
            latch.countDown()
        }
    }
}

/** Asks for a profile proxy, runs [use] when it connects, closes it, counts the latch down. Null when the request was refused. */
private fun radioProxy(
    context: Context,
    adapter: BluetoothAdapter,
    profile: Int,
    latch: CountDownLatch,
    use: (BluetoothProfile) -> Unit,
): Unit? {
    val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
            try {
                use(proxy)
            } finally {
                runCatching { adapter.closeProfileProxy(p, proxy) }
                latch.countDown()
            }
        }

        override fun onServiceDisconnected(p: Int) {}
    }
    return try {
        if (adapter.getProfileProxy(context, listener, profile)) Unit else null
    } catch (t: Throwable) {
        null
    }
}

/**
 * The OMAPI service (API 28) binds asynchronously. It is only started when a secure element feature is declared,
 * the callback runs on the private thread, and the readers are read and the service shut down after the wait.
 */
private fun radioStartOmapi(context: Context, handler: Handler, live: RadioLive, latch: CountDownLatch): (() -> Unit)? {
    if (Build.VERSION.SDK_INT < 28) {
        live.omapiSkip = "OMAPI is API 28"
        latch.countDown()
        return null
    }
    val hasFeature = listOf("ese", "sd", "uicc").any { context.packageManager.hasSystemFeature("android.hardware.se.omapi.$it") }
    if (!hasFeature) {
        live.omapiSkip = "no android.hardware.se.omapi.* feature declared"
        latch.countDown()
        return null
    }
    return try {
        val service = SEService(context, Executor { handler.post(it) }, SEService.OnConnectedListener { latch.countDown() })
        // Not connected yet means the wait ran out. The service is still shut down.
        val finish: () -> Unit = {
            try {
                live.omapiReaders = if (service.isConnected) {
                    runCatching { service.readers.map { "${it.name}, secure element present: ${it.isSecureElementPresent}" } }
                } else {
                    Result.failure(IllegalStateException("the OMAPI service did not connect within $RADIO_WINDOW_MS ms"))
                }
            } finally {
                runCatching { service.shutdown() }
            }
        }
        finish
    } catch (t: Throwable) {
        live.omapiReaders = Result.failure(t)
        latch.countDown()
        null
    }
}

/** The ranging capabilities callback (API 36). The class is only touched on Android 16 and later. */
private fun radioStartRanging(context: Context, handler: Handler, live: RadioLive, latch: CountDownLatch): (() -> Unit)? {
    if (Build.VERSION.SDK_INT < 36) {
        live.rangingSkip = "android.ranging is API 36"
        latch.countDown()
        return null
    }
    return try {
        val manager = context.getSystemService(RangingManager::class.java)
        if (manager == null) {
            live.rangingSkip = "no ranging service"
            latch.countDown()
            return null
        }
        val callback = RangingManager.RangingCapabilitiesCallback { caps: RangingCapabilities ->
            if (live.ranging == null) latch.countDown()
            live.ranging = caps
        }
        manager.registerCapabilitiesCallback(Executor { handler.post(it) }, callback)
        val finish: () -> Unit = { manager.unregisterCapabilitiesCallback(callback) }
        finish
    } catch (t: Throwable) {
        live.rangingError = t
        latch.countDown()
        null
    }
}
