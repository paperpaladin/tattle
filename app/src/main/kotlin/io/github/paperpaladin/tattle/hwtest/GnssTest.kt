// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.Manifest
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.paperpaladin.tattle.R
import kotlinx.coroutines.delay

/** What the first fix looked like. Deliberately holds no latitude, longitude or altitude. */
private class FixFacts(val seconds: Long, val accuracyMetres: Float?, val ageMs: Long)

/** Time from starting GPS updates to the first fix. Passes by itself at the first fix, showing it for a moment first. */
@Composable
internal fun GnssTest(finish: Finish) {
    WithPermission(Manifest.permission.ACCESS_FINE_LOCATION, finish) { GnssBody(finish) }
}

@Composable
private fun GnssBody(finish: Finish) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val manager = context.getSystemService(LocationManager::class.java)
    val hasGps = runCatching { manager?.allProviders?.contains(LocationManager.GPS_PROVIDER) == true }.getOrDefault(false)
    val enabled = Build.VERSION.SDK_INT < 28 || manager?.isLocationEnabled == true
    if (manager == null || !hasGps) {
        UnavailableFrame(stringResource(R.string.hwtest_gnss_no_gps), finish)
        return
    }
    if (!enabled) {
        UnavailableFrame(stringResource(R.string.hwtest_gnss_location_off), finish)
        return
    }
    val started = remember { SystemClock.elapsedRealtime() }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var inView by remember { mutableIntStateOf(-1) }
    var used by remember { mutableIntStateOf(0) }
    var fix by remember { mutableStateOf<FixFacts?>(null) }
    // Speed over ground from the latest fix, in metres a second; null until a fix carries one.
    var speed by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                // Only the speed figure is kept from each fix, not the position.
                speed = if (location.hasSpeed()) location.speed else null
                if (fix == null) {
                    // Only the numbers are kept. The Location object goes out of scope with this call.
                    fix = FixFacts(
                        (SystemClock.elapsedRealtime() - started) / 1000,
                        if (location.hasAccuracy()) location.accuracy else null,
                        (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000,
                    )
                }
            }

            // Android before 11 calls these, and has no default for them.
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) = Unit

            @Deprecated("Never called on Android 12 and later")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        }
        val status = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                inView = status.satelliteCount
                used = (0 until status.satelliteCount).count { status.usedInFix(it) }
            }
        }
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener, Looper.getMainLooper())
            if (Build.VERSION.SDK_INT >= 30) {
                manager.registerGnssStatusCallback(context.mainExecutor, status)
            } else {
                @Suppress("DEPRECATION")
                manager.registerGnssStatusCallback(status, Handler(Looper.getMainLooper()))
            }
        } catch (t: Throwable) {
            error = t.toString()
        }
        onDispose {
            runCatching { manager.removeUpdates(listener) }
            runCatching { manager.unregisterGnssStatusCallback(status) }
        }
    }
    LaunchedEffect(fix == null) {
        while (fix == null) {
            elapsedMs = SystemClock.elapsedRealtime() - started
            delay(250)
        }
    }
    LaunchedEffect(fix) {
        val f = fix ?: return@LaunchedEffect
        delay(2500)
        finish(TestResult.PASS, resources.getString(R.string.hwtest_gnss_note, f.seconds))
    }
    TestFrame(
        stringResource(R.string.hwtest_gnss_help),
        finish,
        note = { fix?.let { resources.getString(R.string.hwtest_gnss_note, it.seconds) } },
        passEnabled = false,
    ) {
        val f = fix
        if (f == null) {
            Text(stringResource(R.string.hwtest_gnss_waiting, elapsedMs / 1000), style = MaterialTheme.typography.titleMedium)
        } else {
            Text(stringResource(R.string.hwtest_gnss_fixed, f.seconds), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.hwtest_gnss_fix_facts, f.accuracyMetres?.let { oneDp(it.toDouble()) } ?: stringResource(R.string.hwtest_gnss_unknown), f.ageMs))
            Text(
                speed?.let { stringResource(R.string.hwtest_gnss_speed, oneDp(it * 3.6), oneDp(it.toDouble())) } ?: stringResource(R.string.hwtest_gnss_no_speed),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Text(
            if (inView < 0) stringResource(R.string.hwtest_gnss_no_status) else stringResource(R.string.hwtest_gnss_sats, inView, used),
            style = MaterialTheme.typography.bodyMedium,
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
