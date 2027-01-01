// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.SensorLogic
import io.github.paperpaladin.tattle.providers.sensorPermissionFor
import kotlinx.coroutines.delay

/** What the screen shows for one sensor: nothing yet, a refusal, or its last values and how often it reported. */
private class LiveSlot(val index: Int, val sensor: Sensor) {
    @Volatile var values: FloatArray? = null
    @Volatile var count = 0
    @Volatile var refused: Int? = null
}

/**
 * Every sensor the phone lists, numbered as the cards below, with its values as they arrive. Listeners are
 * registered only while the screen is in the foreground, at the UI rate, on a thread of their own; the screen
 * redraws four times a second from the latest values, so a fast sensor does not redraw it on every event.
 */
@Composable
internal fun LiveSensorsPanel() {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(SensorManager::class.java) }
    val slots = remember {
        runCatching { manager.getSensorList(Sensor.TYPE_ALL) + manager.getDynamicSensorList(Sensor.TYPE_ALL) }
            .getOrDefault(emptyList()).mapIndexed { i, s -> LiveSlot(i, s) }
    }
    if (slots.isEmpty()) return
    var tick by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    DisposableEffect(lifecycle) {
        var thread: HandlerThread? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                slots.firstOrNull { it.sensor == event.sensor }?.let { it.values = event.values.copyOf(); it.count++ }
            }
            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        fun start() {
            if (thread != null) return
            val t = HandlerThread("tattle-live-sensors").also { it.start() }
            thread = t
            val handler = Handler(t.looper)
            slots.forEach { slot ->
                val permission = sensorPermissionFor(slot.sensor.type)
                slot.refused = when {
                    permission != null && context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED -> R.string.live_sensor_needs_permission
                    // A one-shot sensor (significant motion) fires once and cannot be listened to like the others.
                    slot.sensor.reportingMode == Sensor.REPORTING_MODE_ONE_SHOT -> R.string.live_sensor_one_shot
                    runCatching { manager.registerListener(listener, slot.sensor, SensorManager.SENSOR_DELAY_UI, handler) }.getOrDefault(false) -> null
                    else -> R.string.live_sensor_refused
                }
            }
            running = true
        }
        fun stop() {
            runCatching { manager.unregisterListener(listener) }
            thread?.quitSafely()
            thread = null
            running = false
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> start()
                Lifecycle.Event.ON_STOP -> stop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) start()
        onDispose {
            lifecycle.removeObserver(observer)
            stop()
        }
    }

    // Counts from the last redraw, to give each sensor's reports per second.
    val lastCounts = remember { IntArray(slots.size) }
    val rates = remember { IntArray(slots.size) }
    var lastTickAt by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(running) {
        while (running) {
            delay(250)
            val now = SystemClock.elapsedRealtime()
            val seconds = ((now - lastTickAt) / 1000.0).coerceAtLeast(0.001)
            slots.forEach { s -> rates[s.index] = ((s.count - lastCounts[s.index]) / seconds).toInt(); lastCounts[s.index] = s.count }
            lastTickAt = now
            tick++
        }
    }

    val waiting = stringResource(R.string.live_sensor_waiting)
    val perSecond = stringResource(R.string.live_sensor_rate)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.live_sensor_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.live_sensor_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        @Suppress("UNUSED_EXPRESSION") tick // read, so each tick redraws the values
        slots.forEach { s ->
            Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                Text("${s.index} · ${s.sensor.name}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val v = s.values
                val text = when {
                    s.refused != null -> stringResource(s.refused!!)
                    v == null -> waiting
                    else -> SensorLogic.formatValues(s.sensor.type, v).let { (t, unit) -> if (unit == null) t else "$t $unit" } +
                        "  ·  " + String.format(perSecond, rates[s.index])
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            }
        }
    }
}
