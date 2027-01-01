// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.content.pm.PackageManager
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.nfc.NfcAdapter
import android.nfc.Tag
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.core.content.ContextCompat
import io.github.paperpaladin.tattle.R
import kotlinx.coroutines.delay

/** How long a result stays on screen before an automatic pass closes the test. */
internal const val SHOW_RESULT_MS = 2000L

/**
 * Registers [onEvent] for [action] while the caller is in the composition. [onEvent] gets the intent and
 * whether it is the sticky broadcast delivered at registration, which describes the state before the test began.
 */
@Composable
internal fun BroadcastWatch(action: String, exported: Boolean = false, extraActions: List<String> = emptyList(), onEvent: (Intent, Boolean) -> Unit) {
    val context = LocalContext.current
    val latest by androidx.compose.runtime.rememberUpdatedState(onEvent)
    DisposableEffect(action) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) = latest(intent, isInitialStickyBroadcast)
        }
        val filter = IntentFilter(action).apply { extraActions.forEach(::addAction) }
        runCatching {
            ContextCompat.registerReceiver(
                context, receiver, filter,
                if (exported) ContextCompat.RECEIVER_EXPORTED else ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
}

/** Plug and unplug a headset. Passes by itself at the first plug or unplug event after the test opens. */
@Composable
internal fun HeadphoneJackTest(finish: Finish) {
    var plugged by remember { mutableStateOf<Boolean?>(null) }
    var name by remember { mutableStateOf("") }
    var microphone by remember { mutableStateOf(false) }
    var events by remember { mutableIntStateOf(0) }
    val resources = LocalResources.current
    BroadcastWatch(Intent.ACTION_HEADSET_PLUG) { intent, initial ->
        plugged = intent.getIntExtra("state", 0) == 1
        name = intent.getStringExtra("name").orEmpty()
        microphone = intent.getIntExtra("microphone", 0) == 1
        if (!initial) events++
    }
    LaunchedEffect(events) {
        if (events == 0) return@LaunchedEffect
        delay(SHOW_RESULT_MS)
        finish(TestResult.PASS, resources.getString(if (plugged == true) R.string.hwtest_headphone_note_plugged else R.string.hwtest_headphone_note_unplugged))
    }
    TestFrame(stringResource(R.string.hwtest_headphone_help), finish, passEnabled = false) {
        Text(
            stringResource(
                when (plugged) {
                    true -> R.string.hwtest_headphone_plugged
                    false -> R.string.hwtest_headphone_unplugged
                    null -> R.string.hwtest_headphone_unknown
                },
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        if (plugged == true) Text(stringResource(R.string.hwtest_headphone_detail, name.ifEmpty { "-" }, stringResource(if (microphone) R.string.hwtest_yes else R.string.hwtest_no)))
        Text(stringResource(R.string.hwtest_headphone_events, events))
    }
}

/** Attach a USB device through an OTG adapter. Passes by itself at the first attach event. */
@Composable
internal fun UsbOtgTest(finish: Finish) {
    val context = LocalContext.current
    // Without USB host support nothing plugged in is ever reported, so the test could only fail.
    val usb = remember { context.getSystemService(UsbManager::class.java)?.takeIf { context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST) } }
    var devices by remember { mutableStateOf(emptyList<String>()) }
    var attached by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val resources = LocalResources.current
    fun refresh() {
        try {
            devices = usb?.deviceList?.values.orEmpty().map { String.format(java.util.Locale.ROOT, "%04x:%04x, class %d", it.vendorId, it.productId, it.deviceClass) }
            error = null
        } catch (t: Throwable) {
            error = t.toString()
        }
    }
    LaunchedEffect(Unit) { refresh() }
    BroadcastWatch(UsbManager.ACTION_USB_DEVICE_ATTACHED, extraActions = listOf(UsbManager.ACTION_USB_DEVICE_DETACHED)) { intent, _ ->
        if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) attached++
        refresh()
    }
    LaunchedEffect(attached) {
        if (attached == 0) return@LaunchedEffect
        delay(SHOW_RESULT_MS)
        finish(TestResult.PASS, resources.getString(R.string.hwtest_usb_note))
    }
    if (usb == null) {
        UnavailableFrame(stringResource(R.string.hwtest_usb_none), finish)
        return
    }
    TestFrame(stringResource(R.string.hwtest_usb_help), finish, passEnabled = false) {
        Text(stringResource(R.string.hwtest_usb_count, devices.size), style = MaterialTheme.typography.titleMedium)
        devices.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Text(stringResource(R.string.hwtest_usb_events, attached))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

private const val NFC_TECH_FLAGS = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V

/**
 * Reader mode on the activity while the test is open: the common technologies are polled and the first tag read
 * is described by its technology list and the length of its id. The id itself is never shown or kept.
 */
@Composable
internal fun NfcTagTest(finish: Finish) {
    WithActivity(finish) { NfcBody(it, finish) }
}

@Composable
private fun NfcBody(activity: Activity, finish: Finish) {
    val adapter = remember { runCatching { NfcAdapter.getDefaultAdapter(activity) }.getOrNull() }
    if (adapter == null) {
        UnavailableFrame(stringResource(R.string.hwtest_nfc_none), finish)
        return
    }
    if (!adapter.isEnabled) {
        UnavailableFrame(stringResource(R.string.hwtest_nfc_off), finish)
        return
    }
    var technologies by remember { mutableStateOf<List<String>?>(null) }
    var idLength by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val resources = LocalResources.current
    DisposableEffect(adapter) {
        try {
            adapter.enableReaderMode(
                activity,
                { tag: Tag ->
                    // Runs on a binder thread. State writes are safe from any thread.
                    technologies = tag.techList.map { it.substringAfterLast('.') }
                    idLength = tag.id.size
                },
                NFC_TECH_FLAGS,
                null,
            )
        } catch (t: Throwable) {
            error = t.toString()
        }
        onDispose { runCatching { adapter.disableReaderMode(activity) } }
    }
    LaunchedEffect(technologies) {
        val t = technologies ?: return@LaunchedEffect
        delay(SHOW_RESULT_MS)
        finish(TestResult.PASS, resources.getQuantityString(R.plurals.hwtest_nfc_note, idLength, t.joinToString(", "), idLength))
    }
    TestFrame(stringResource(R.string.hwtest_nfc_help), finish, passEnabled = false) {
        val t = technologies
        if (t == null) {
            Text(stringResource(R.string.hwtest_nfc_waiting), style = MaterialTheme.typography.titleMedium)
        } else {
            Text(stringResource(R.string.hwtest_nfc_read), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.hwtest_nfc_techs, t.joinToString(", ")))
            Text(pluralStringResource(R.plurals.hwtest_nfc_id_length, idLength, idLength))
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
