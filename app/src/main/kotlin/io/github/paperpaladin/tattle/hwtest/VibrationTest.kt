// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.paperpaladin.tattle.R

private val effectIds = listOf(
    "EFFECT_CLICK" to VibrationEffect.EFFECT_CLICK,
    "EFFECT_DOUBLE_CLICK" to VibrationEffect.EFFECT_DOUBLE_CLICK,
    "EFFECT_HEAVY_CLICK" to VibrationEffect.EFFECT_HEAVY_CLICK,
    "EFFECT_TICK" to VibrationEffect.EFFECT_TICK,
)

private val primitiveIds = listOf(
    "PRIMITIVE_CLICK" to 1,
    "PRIMITIVE_THUD" to 2,
    "PRIMITIVE_SPIN" to 3,
    "PRIMITIVE_QUICK_RISE" to 4,
    "PRIMITIVE_SLOW_RISE" to 5,
    "PRIMITIVE_QUICK_FALL" to 6,
    "PRIMITIVE_TICK" to 7,
    // Added in Android 12.
    "PRIMITIVE_LOW_TICK" to 8,
)

/** One button per pattern, effect and primitive the vibrator supports. Pass is what the user feels. */
@Composable
internal fun VibrationTest(finish: Finish) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val vibrator: Vibrator? = remember {
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            else context.getSystemService(Vibrator::class.java)
        }.getOrNull()
    }
    if (vibrator == null || !vibrator.hasVibrator()) {
        UnavailableFrame(stringResource(R.string.hwtest_vibration_none), finish)
        return
    }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { runCatching { vibrator.cancel() } } }

    // Effects: asked about on Android 11 and later; on Android 10 they are all offered, unchecked.
    val effects = remember {
        if (Build.VERSION.SDK_INT < 29) emptyList()
        else if (Build.VERSION.SDK_INT < 30) effectIds
        else {
            val support = runCatching { vibrator.areEffectsSupported(*effectIds.map { it.second }.toIntArray()) }.getOrNull()
            effectIds.filterIndexed { i, _ -> support == null || support[i] != Vibrator.VIBRATION_EFFECT_SUPPORT_NO }
        }
    }
    val primitives = remember {
        if (Build.VERSION.SDK_INT < 30) emptyList()
        else primitiveIds.filter { (_, id) ->
            (id < 8 || Build.VERSION.SDK_INT >= 31) && runCatching { vibrator.areAllPrimitivesSupported(id) }.getOrDefault(false)
        }
    }
    val amplitude = remember { runCatching { vibrator.hasAmplitudeControl() }.getOrDefault(false) }

    fun play(build: () -> VibrationEffect) {
        error = try {
            vibrator.vibrate(build())
            null
        } catch (t: Throwable) {
            t.toString()
        }
    }

    TestFrame(
        stringResource(R.string.hwtest_vibration_help),
        finish,
        note = { resources.getString(R.string.hwtest_vibration_note, effects.size, primitives.size) },
    ) {
        TextButton(onClick = {
            play { VibrationEffect.createWaveform(longArrayOf(0, 200, 100, 200, 100, 500), -1) }
        }) { Text(stringResource(R.string.hwtest_vibration_pattern)) }
        if (amplitude) {
            TextButton(onClick = {
                play { VibrationEffect.createWaveform(LongArray(10) { 150 }, IntArray(10) { (25 * (it + 1)).coerceAtMost(255) }, -1) }
            }) { Text(stringResource(R.string.hwtest_vibration_ramp)) }
        } else {
            Text(stringResource(R.string.hwtest_vibration_no_amplitude), style = MaterialTheme.typography.bodySmall)
        }
        effects.forEach { (name, id) ->
            TextButton(onClick = { if (Build.VERSION.SDK_INT >= 29) play { VibrationEffect.createPredefined(id) } }) { Text(name) }
        }
        primitives.forEach { (name, id) ->
            TextButton(onClick = { if (Build.VERSION.SDK_INT >= 30) play { VibrationEffect.startComposition().addPrimitive(id).compose() } }) { Text(name) }
        }
        if (Build.VERSION.SDK_INT < 30) Text(stringResource(R.string.hwtest_vibration_old), style = MaterialTheme.typography.bodySmall)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
