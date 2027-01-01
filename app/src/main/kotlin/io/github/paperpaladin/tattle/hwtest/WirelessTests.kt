// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.hardware.ConsumerIrManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.paperpaladin.tattle.R
import kotlinx.coroutines.delay

private const val SCAN_SECONDS = 10

private fun Intent.foundDevice(): BluetoothDevice? =
    if (Build.VERSION.SDK_INT >= 33) {
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
    }

/** Whether the system location switch is off. Before Android 9 there is no public way to ask, so null. */
private fun locationSwitchedOff(context: Context): Boolean? =
    if (Build.VERSION.SDK_INT < 28) null
    else runCatching { context.getSystemService(LocationManager::class.java)?.isLocationEnabled?.not() }.getOrNull()

/** A ten-second Bluetooth discovery. Only the number of distinct devices is kept; no name or address is shown or reported. */
@Composable
internal fun BluetoothScanTest(finish: Finish) {
    // Android 12 and later: BLUETOOTH_SCAN. Before that, discovery results are gated by location.
    val permission = if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_SCAN else Manifest.permission.ACCESS_FINE_LOCATION
    WithPermission(permission, finish) { BluetoothBody(finish) }
}

@Composable
private fun BluetoothBody(finish: Finish) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val adapter: BluetoothAdapter? = remember { runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter }.getOrNull() }
    if (adapter == null) {
        UnavailableFrame(stringResource(R.string.hwtest_bt_none), finish)
        return
    }
    if (!adapter.isEnabled) {
        UnavailableFrame(stringResource(R.string.hwtest_bt_off), finish)
        return
    }
    // Addresses are kept only to tell devices apart, in memory, and are never displayed.
    var seen by remember { mutableStateOf(emptySet<String>()) }
    // Before Android 12, discovery reports nothing while the location switch is off.
    val locationOff = remember { Build.VERSION.SDK_INT < 31 && locationSwitchedOff(context) == true }
    var remaining by remember { mutableIntStateOf(SCAN_SECONDS) }
    var done by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // The Bluetooth process sends ACTION_FOUND from its own uid, so a not-exported receiver would miss it.
    BroadcastWatch(BluetoothDevice.ACTION_FOUND, exported = true, extraActions = listOf(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)) { intent, _ ->
        if (intent.action == BluetoothAdapter.ACTION_DISCOVERY_FINISHED) done = true
        else intent.foundDevice()?.address?.let { seen = seen + it }
    }
    DisposableEffect(adapter) {
        try {
            if (!adapter.startDiscovery()) error = resources.getString(R.string.hwtest_bt_refused)
        } catch (t: Throwable) {
            error = if (Build.VERSION.SDK_INT < 31 && t is SecurityException) resources.getString(R.string.hwtest_bt_admin) else t.toString()
        }
        onDispose { runCatching { adapter.cancelDiscovery() } }
    }
    LaunchedEffect(Unit) {
        while (remaining > 0 && !done) {
            delay(1000)
            remaining--
        }
        runCatching { adapter.cancelDiscovery() }
        done = true
    }
    LaunchedEffect(done) {
        if (done && seen.isNotEmpty()) {
            delay(SHOW_RESULT_MS)
            finish(TestResult.PASS, resources.getQuantityString(R.plurals.hwtest_bt_note, seen.size, seen.size))
        }
    }
    TestFrame(
        stringResource(R.string.hwtest_bt_help, SCAN_SECONDS),
        finish,
        note = { resources.getQuantityString(R.plurals.hwtest_bt_note, seen.size, seen.size) },
        passEnabled = done,
    ) {
        Text(
            if (done) pluralStringResource(R.plurals.hwtest_bt_done, seen.size, seen.size) else pluralStringResource(R.plurals.hwtest_bt_scanning, seen.size, seen.size, remaining),
            style = MaterialTheme.typography.titleMedium,
        )
        if (locationOff) Text(stringResource(R.string.hwtest_bt_location_off))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

/** The count of Wi-Fi networks from getScanResults, after one startScan attempt. Names are never shown or reported. */
@Composable
internal fun WifiScanTest(finish: Finish) {
    WithPermission(Manifest.permission.ACCESS_FINE_LOCATION, finish) { WifiBody(finish) }
}

@Composable
private fun WifiBody(finish: Finish) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val wifi = remember { runCatching { context.applicationContext.getSystemService(WifiManager::class.java) }.getOrNull() }
    if (wifi == null) {
        UnavailableFrame(stringResource(R.string.hwtest_wifi_none), finish)
        return
    }
    if (!wifi.isWifiEnabled) {
        UnavailableFrame(stringResource(R.string.hwtest_wifi_off), finish)
        return
    }
    var count by remember { mutableIntStateOf(-1) }
    // Scan results are withheld from apps while the location switch is off, so the count stays at zero.
    val locationOff = remember { locationSwitchedOff(context) == true }
    var broadcasts by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun read() {
        try {
            count = wifi.scanResults.size
        } catch (t: Throwable) {
            error = t.toString()
        }
    }
    BroadcastWatch(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) { _, _ ->
        broadcasts++
        read()
    }
    LaunchedEffect(Unit) {
        read()
        // startScan is deprecated and throttled to a few calls in two minutes for apps in the foreground, so one attempt is made.
        attempt = try {
            @Suppress("DEPRECATION")
            if (wifi.startScan()) resources.getString(R.string.hwtest_wifi_started) else resources.getString(R.string.hwtest_wifi_throttled)
        } catch (t: SecurityException) {
            resources.getString(R.string.hwtest_wifi_no_change_state)
        } catch (t: Throwable) {
            t.toString()
        }
    }
    LaunchedEffect(broadcasts) {
        if (broadcasts > 0 && count > 0) {
            delay(SHOW_RESULT_MS)
            finish(TestResult.PASS, resources.getQuantityString(R.plurals.hwtest_wifi_note, count, count))
        }
    }
    TestFrame(
        stringResource(R.string.hwtest_wifi_help),
        finish,
        note = { if (count >= 0) resources.getQuantityString(R.plurals.hwtest_wifi_note, count, count) else null },
    ) {
        Text(if (count < 0) stringResource(R.string.hwtest_sensor_waiting) else stringResource(R.string.hwtest_wifi_count, count), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.hwtest_wifi_broadcasts, broadcasts))
        attempt?.let { Text(stringResource(R.string.hwtest_wifi_attempt, it)) }
        if (locationOff) Text(stringResource(R.string.hwtest_wifi_location_off))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

/** One 100 ms burst on the first carrier frequency the emitter lists. Pass is the user's: watch it through another phone's camera. */
@Composable
internal fun IrEmitTest(finish: Finish) {
    val context = LocalContext.current
    val ir = remember { runCatching { context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager }.getOrNull() }
    val frequency = remember { runCatching { ir?.takeIf { it.hasIrEmitter() }?.carrierFrequencies?.firstOrNull()?.minFrequency }.getOrNull() }
    if (ir == null || frequency == null) {
        UnavailableFrame(stringResource(R.string.hwtest_ir_none), finish)
        return
    }
    val resources = LocalResources.current
    var sent by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    TestFrame(
        stringResource(R.string.hwtest_ir_help),
        finish,
        note = { resources.getString(R.string.hwtest_ir_note, frequency) },
    ) {
        Text(stringResource(R.string.hwtest_ir_frequency, frequency), style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = {
            error = try {
                // 200 alternating 560 microsecond marks and spaces: about 110 ms.
                ir.transmit(frequency, IntArray(200) { 560 })
                sent++
                null
            } catch (t: Throwable) {
                t.toString()
            }
        }) { Text(stringResource(R.string.hwtest_ir_send)) }
        if (sent > 0) Text(stringResource(R.string.hwtest_ir_sent, sent))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
