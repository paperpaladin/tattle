// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.paperpaladin.tattle.R

/** At most this many strength buttons; a torch with 100 levels gets ten evenly spaced ones. */
private const val MAX_LEVEL_BUTTONS = 10

/**
 * The torch on and off through CameraManager.setTorchMode, and on Android 13 and later each strength level
 * when the flash reports more than one. It is always switched off when the test ends. Needs no camera permission.
 */
@Composable
internal fun TorchTest(finish: Finish) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val manager = remember { context.getSystemService(CameraManager::class.java) }
    val flash = remember {
        runCatching {
            manager?.cameraIdList?.firstOrNull { manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        }.getOrNull()
    }
    if (manager == null || flash == null) {
        UnavailableFrame(stringResource(R.string.hwtest_torch_none), finish)
        return
    }
    val maxLevel = remember {
        if (Build.VERSION.SDK_INT >= 33) runCatching { manager.getCameraCharacteristics(flash).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) }.getOrNull() ?: 1 else 1
    }
    var reported by remember { mutableStateOf<Boolean?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == flash) reported = enabled
            }
        }
        runCatching { manager.registerTorchCallback(callback, null) }
        // The torch stays on when the app goes to the background, so it is switched off there too.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) runCatching { manager.setTorchMode(flash, false) }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            runCatching { manager.unregisterTorchCallback(callback) }
            runCatching { manager.setTorchMode(flash, false) }
        }
    }
    fun act(block: () -> Unit) {
        error = try {
            block()
            null
        } catch (t: Throwable) {
            t.toString()
        }
    }
    val levels = if (maxLevel <= MAX_LEVEL_BUTTONS) (1..maxLevel).toList() else (1..MAX_LEVEL_BUTTONS).map { it * maxLevel / MAX_LEVEL_BUTTONS }.distinct()
    TestFrame(
        stringResource(R.string.hwtest_torch_help),
        finish,
        note = { if (maxLevel > 1) resources.getQuantityString(R.plurals.hwtest_torch_note_levels, maxLevel, maxLevel) else null },
    ) {
        Text(
            stringResource(
                when (reported) {
                    true -> R.string.hwtest_torch_state_on
                    false -> R.string.hwtest_torch_state_off
                    null -> R.string.hwtest_torch_state_unknown
                },
                flash,
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        TextButton(onClick = { act { manager.setTorchMode(flash, true) } }) { Text(stringResource(R.string.hwtest_torch_on)) }
        TextButton(onClick = { act { manager.setTorchMode(flash, false) } }) { Text(stringResource(R.string.hwtest_torch_off)) }
        if (maxLevel > 1) {
            levels.forEach { level ->
                TextButton(onClick = { act { if (Build.VERSION.SDK_INT >= 33) manager.turnOnTorchWithStrengthLevel(flash, level) } }) {
                    Text(stringResource(R.string.hwtest_torch_level, level, maxLevel))
                }
            }
        } else {
            Text(stringResource(R.string.hwtest_torch_one_level), style = MaterialTheme.typography.bodySmall)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
