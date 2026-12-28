// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.BatteryLogic
import kotlinx.coroutines.delay
import kotlin.math.abs

/** Two readings differing by at least this many milliamps count as clearly different. */
internal const val CHARGE_DIFFERENCE_MA = 100.0

/**
 * Whether a reading taken while plugged in and one taken on battery show a charger at work: the signs are
 * opposite, or the two differ by at least [CHARGE_DIFFERENCE_MA]. Both readings are in the unit the device
 * reports, scaled to milliamps but with the sign as given, so a phone that reports the sign the wrong way
 * round still shows the flip.
 */
internal fun chargingEvidence(pluggedMa: Double?, unpluggedMa: Double?): Boolean {
    if (pluggedMa == null || unpluggedMa == null) return false
    return pluggedMa * unpluggedMa < 0 || abs(pluggedMa - unpluggedMa) >= CHARGE_DIFFERENCE_MA
}

/** The battery's current once a second. Passes by itself once a plugged and an unplugged reading satisfy [chargingEvidence]. */
@Composable
internal fun ChargingTest(finish: Finish) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val battery = remember { context.getSystemService(BatteryManager::class.java) }
    var plugged by remember { mutableStateOf<Boolean?>(null) }
    var rawNow by remember { mutableStateOf<Int?>(null) }
    var milliamps by remember { mutableStateOf<Double?>(null) }
    var watts by remember { mutableStateOf<Double?>(null) }
    var pluggedMa by remember { mutableStateOf<Double?>(null) }
    var unpluggedMa by remember { mutableStateOf<Double?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            try {
                val sticky: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val mv = sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) ?: -1
                val isPlugged = (sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
                // Unsupported reads as Int.MIN_VALUE from Android 9, but as 0 before it, which no working battery holds for long.
                val raw = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
                    ?.takeIf { it != Int.MIN_VALUE && (it != 0 || Build.VERSION.SDK_INT >= 28) }
                plugged = isPlugged
                rawNow = raw
                if (raw == null) {
                    error = resources.getString(R.string.hwtest_charging_unsupported)
                } else {
                    error = null
                    val scale = BatteryLogic.guessScale(raw)
                    // The shown figure follows the app's own sign guess; the evidence uses the sign as reported.
                    milliamps = BatteryLogic.currentMilliamps(raw, scale, BatteryLogic.guessInvert(raw, status))
                    watts = if (mv > 0) BatteryLogic.watts(milliamps!!, mv) else null
                    val asReported = BatteryLogic.currentMilliamps(raw, scale, false)
                    if (isPlugged) pluggedMa = asReported else unpluggedMa = asReported
                    if (chargingEvidence(pluggedMa, unpluggedMa)) {
                        finish(
                            TestResult.PASS,
                            resources.getString(R.string.hwtest_charging_note, BatteryLogic.oneDecimal(pluggedMa!!), BatteryLogic.oneDecimal(unpluggedMa!!)),
                        )
                    }
                }
            } catch (t: Throwable) {
                error = t.toString()
            }
            delay(1000)
        }
    }

    TestFrame(
        stringResource(R.string.hwtest_charging_help, CHARGE_DIFFERENCE_MA.toInt()),
        finish,
        note = { pluggedMa?.let { p -> unpluggedMa?.let { u -> resources.getString(R.string.hwtest_charging_note, BatteryLogic.oneDecimal(p), BatteryLogic.oneDecimal(u)) } } },
        passEnabled = false,
    ) {
        Text(
            stringResource(
                when (plugged) {
                    true -> R.string.hwtest_charging_plugged
                    false -> R.string.hwtest_charging_unplugged
                    null -> R.string.hwtest_sensor_waiting
                },
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        milliamps?.let { Text(stringResource(R.string.hwtest_charging_current, BatteryLogic.oneDecimal(it), rawNow ?: 0)) }
        watts?.let { Text(stringResource(R.string.hwtest_charging_power, BatteryLogic.threeDecimals(it))) }
        Text(stringResource(R.string.hwtest_charging_seen, pluggedMa?.let(BatteryLogic::oneDecimal) ?: "-", unpluggedMa?.let(BatteryLogic::oneDecimal) ?: "-"))
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
