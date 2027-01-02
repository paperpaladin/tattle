// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.paperpaladin.tattle.R

private val resultsSaver = listSaver<Map<TestId, TestResult>, String>(
    save = { m -> m.map { "${it.key.name}=${it.value.name}" } },
    restore = { l -> l.associate { TestId.valueOf(it.substringBefore('=')) to TestResult.valueOf(it.substringAfter('=')) } },
)

private val notesSaver = listSaver<Map<TestId, String>, String>(
    save = { m -> m.map { "${it.key.name}=${it.value}" } },
    restore = { l -> l.associate { TestId.valueOf(it.substringBefore('=')) to it.substringAfter('=') } },
)

/**
 * The hardware tests: a list with each result, "Run all in order", a Run button per test, and a plain-text
 * report to copy or share. A test replaces the list while it runs. Results are kept in memory for the
 * session only. Nothing is written to disk.
 */
@Composable
fun HardwareTestsScreen() {
    val context = LocalContext.current
    var results by rememberSaveable(stateSaver = resultsSaver) { mutableStateOf(emptyMap<TestId, TestResult>()) }
    var notes by rememberSaveable(stateSaver = notesSaver) { mutableStateOf(emptyMap<TestId, String>()) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var runAll by rememberSaveable { mutableStateOf(false) }
    val running = open?.let { TestId.valueOf(it) }

    BackHandler(enabled = running != null) {
        open = null
        runAll = false
    }

    // A test holds a camera, the microphone, the torch, a sensor or a scan. Going to the background ends it, which
    // releases them all (each test lets go when it leaves the screen), instead of leaving one running unseen.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                open = null
                runAll = false
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    if (running != null) {
        key(running) {
            RunTest(running) { result, note ->
                if (result != TestResult.NOT_RUN) {
                    results = results + (running to result)
                    notes = if (note.isNullOrBlank()) notes - running else notes + (running to note)
                }
                val next = if (runAll && result != TestResult.NOT_RUN) TestId.entries.getOrNull(running.ordinal + 1) else null
                open = next?.name
                if (next == null) runAll = false
            }
        }
        return
    }

    val labels = reportLabels(context)
    val report = hardwareTestReport(results, notes, labels)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        item {
            Text(stringResource(R.string.hwtest_intro), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    runAll = true
                    open = TestId.entries.first().name
                }) { Text(stringResource(R.string.hwtest_run_all)) }
                TextButton(onClick = {
                    results = emptyMap()
                    notes = emptyMap()
                }) { Text(stringResource(R.string.hwtest_clear)) }
            }
            HorizontalDivider()
        }
        items(TestId.entries.toList(), key = { it.name }) { id ->
            val result = results[id] ?: TestResult.NOT_RUN
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(labels.testName(id), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        listOfNotNull(labels.resultName(result), notes[id]).joinToString(", "),
                        style = MaterialTheme.typography.labelMedium,
                        color = when (result) {
                            TestResult.PASS -> MaterialTheme.colorScheme.primary
                            TestResult.FAIL -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                val runName = stringResource(R.string.hwtest_run_named, labels.testName(id))
                TextButton(onClick = { open = id.name }, modifier = Modifier.semantics { contentDescription = runName }) { Text(stringResource(R.string.hwtest_run)) }
            }
        }
        item {
            HorizontalDivider(Modifier.padding(top = 8.dp))
            Text(stringResource(R.string.hwtest_report_heading), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp).semantics { heading() })
            Text(report, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(vertical = 8.dp))
            Row {
                TextButton(onClick = { copyReport(context, report) }) { Text(stringResource(R.string.copy)) }
                TextButton(onClick = { shareReport(context, report) }) { Text(stringResource(R.string.share)) }
            }
        }
    }
}

private fun reportLabels(context: Context) = ReportLabels(
    title = context.getString(R.string.hwtest_report_title),
    counts = { p, f, s, n -> context.getString(R.string.hwtest_report_counts, p, f, s, n) },
    testName = { context.getString(testNameRes(it)) },
    resultName = {
        context.getString(
            when (it) {
                TestResult.NOT_RUN -> R.string.hwtest_result_not_run
                TestResult.PASS -> R.string.hwtest_result_pass
                TestResult.FAIL -> R.string.hwtest_result_fail
                TestResult.SKIP -> R.string.hwtest_result_skip
            },
        )
    },
    line = { name, result, note ->
        if (note == null) context.getString(R.string.hwtest_report_line, name, result) else context.getString(R.string.hwtest_report_line_note, name, result, note)
    },
)

private fun testNameRes(id: TestId): Int = when (id) {
    TestId.DISPLAY_COLOURS -> R.string.hwtest_name_display_colours
    TestId.DISPLAY_GRADIENTS -> R.string.hwtest_name_display_gradients
    TestId.DISPLAY_DEAD_PIXELS -> R.string.hwtest_name_display_dead_pixels
    TestId.DISPLAY_BURN_IN -> R.string.hwtest_name_display_burn_in
    TestId.TOUCH_MULTI -> R.string.hwtest_name_touch_multi
    TestId.TOUCH_GRID -> R.string.hwtest_name_touch_grid
    TestId.TOUCH_EDGES -> R.string.hwtest_name_touch_edges
    TestId.BUTTONS -> R.string.hwtest_name_buttons
    TestId.AUDIO_SPEAKERS -> R.string.hwtest_name_audio_speakers
    TestId.AUDIO_EARPIECE -> R.string.hwtest_name_audio_earpiece
    TestId.AUDIO_MICROPHONES -> R.string.hwtest_name_audio_microphones
    TestId.VIBRATION -> R.string.hwtest_name_vibration
    TestId.TORCH -> R.string.hwtest_name_torch
    TestId.CAMERAS -> R.string.hwtest_name_cameras
    TestId.SENSOR_PROXIMITY -> R.string.hwtest_name_sensor_proximity
    TestId.SENSOR_LIGHT -> R.string.hwtest_name_sensor_light
    TestId.SENSOR_COMPASS -> R.string.hwtest_name_sensor_compass
    TestId.SENSOR_ACCELEROMETER -> R.string.hwtest_name_sensor_accelerometer
    TestId.SENSOR_GYROSCOPE -> R.string.hwtest_name_sensor_gyroscope
    TestId.GNSS_FIRST_FIX -> R.string.hwtest_name_gnss_first_fix
    TestId.BIOMETRIC -> R.string.hwtest_name_biometric
    TestId.CHARGING -> R.string.hwtest_name_charging
    TestId.HEADPHONE_JACK -> R.string.hwtest_name_headphone_jack
    TestId.USB_OTG -> R.string.hwtest_name_usb_otg
    TestId.NFC_TAG -> R.string.hwtest_name_nfc_tag
    TestId.BLUETOOTH_SCAN -> R.string.hwtest_name_bluetooth_scan
    TestId.WIFI_SCAN -> R.string.hwtest_name_wifi_scan
    TestId.IR_EMIT -> R.string.hwtest_name_ir_emit
}

private fun copyReport(context: Context, text: String) {
    try {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(context.getString(R.string.hwtest_report_subject), text))
    } catch (e: Exception) {
        // A clipboard refused by the system, or text past Binder's limit: say so rather than crash.
        Toast.makeText(context, e.toString(), Toast.LENGTH_LONG).show()
        return
    }
    // Android 13 and later show their own confirmation.
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
}

private fun shareReport(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.hwtest_report_subject))
        .putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(Intent.createChooser(send, null))
    } catch (e: Exception) {
        Toast.makeText(context, e.toString(), Toast.LENGTH_LONG).show()
    }
}

/** The screen for one test. Each group's file adds its tests here. */
@Composable
private fun RunTest(id: TestId, finish: Finish) {
    when (id) {
        TestId.DISPLAY_COLOURS -> ColoursTest(finish)
        TestId.DISPLAY_GRADIENTS -> GradientsTest(finish)
        TestId.DISPLAY_DEAD_PIXELS -> DeadPixelTest(finish)
        TestId.DISPLAY_BURN_IN -> BurnInTest(finish)
        TestId.TOUCH_MULTI -> MultiTouchTest(finish)
        TestId.TOUCH_GRID -> GridTest(finish)
        TestId.TOUCH_EDGES -> EdgesTest(finish)
        TestId.BUTTONS -> ButtonsTest(finish)
        TestId.AUDIO_SPEAKERS -> SpeakersTest(finish)
        TestId.AUDIO_EARPIECE -> EarpieceTest(finish)
        TestId.AUDIO_MICROPHONES -> MicrophonesTest(finish)
        TestId.VIBRATION -> VibrationTest(finish)
        TestId.TORCH -> TorchTest(finish)
        TestId.CAMERAS -> CamerasTest(finish)
        TestId.SENSOR_PROXIMITY -> ProximityTest(finish)
        TestId.SENSOR_LIGHT -> LightTest(finish)
        TestId.SENSOR_COMPASS -> CompassTest(finish)
        TestId.SENSOR_ACCELEROMETER -> AccelerometerTest(finish)
        TestId.SENSOR_GYROSCOPE -> GyroscopeTest(finish)
        TestId.GNSS_FIRST_FIX -> GnssTest(finish)
        TestId.BIOMETRIC -> BiometricTest(finish)
        TestId.CHARGING -> ChargingTest(finish)
        TestId.HEADPHONE_JACK -> HeadphoneJackTest(finish)
        TestId.USB_OTG -> UsbOtgTest(finish)
        TestId.NFC_TAG -> NfcTagTest(finish)
        TestId.BLUETOOTH_SCAN -> BluetoothScanTest(finish)
        TestId.WIFI_SCAN -> WifiScanTest(finish)
        TestId.IR_EMIT -> IrEmitTest(finish)
    }
}
