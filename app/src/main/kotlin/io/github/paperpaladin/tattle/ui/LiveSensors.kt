// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import java.util.Locale
import io.github.paperpaladin.tattle.monitor.RingBuffer
import io.github.paperpaladin.tattle.monitor.LineGraph
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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

    // The last few seconds of each sensor's first three values, sampled at each redraw, for its graph.
    val history = remember { slots.map { RingBuffer<FloatArray>(LIVE_HISTORY) } }
    LaunchedEffect(running) {
        while (running) {
            delay(LIVE_TICK_MS)
            slots.forEach { s -> s.values?.let { history[s.index].append(it.copyOf(minOf(3, it.size))) } }
            tick++
        }
    }

    val waiting = stringResource(R.string.live_sensor_waiting)
    val scheme = MaterialTheme.colorScheme
    val axisColours = if (scheme.background.luminance() > 0.5f) AXIS_COLOURS_LIGHT else AXIS_COLOURS
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.live_sensor_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.live_sensor_note), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        @Suppress("UNUSED_EXPRESSION") tick // read, so each tick redraws the values
        slots.forEach { s ->
            val v = s.values
            // One phrase a sensor for a screen reader: its name and values, not the name, the coloured pieces and the graph.
            val valueText = if (s.refused == null) v?.let { liveValueText(s.sensor.type, it, s.sensor.resolution >= 1f, scheme.onSurface, axisColours) } else null
            val spoken = "${s.sensor.name}, " + (s.refused?.let { stringResource(it) } ?: valueText?.text?.trim()?.replace(SPACES, " ") ?: waiting)
            Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    // The unit sits with the name, so the value line below never grows or wraps when a number does.
                    val unit = liveUnit(s.sensor.type, v?.size ?: 0)
                    Text(
                        "${s.index} · ${s.sensor.name}" + (unit?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    when {
                        s.refused != null -> Text(stringResource(s.refused!!), style = MaterialTheme.typography.bodySmall)
                        v == null -> Text(waiting, style = MaterialTheme.typography.bodySmall)
                        // One line, fixed-width numbers: the row keeps its size however the values change.
                        else -> Text(
                            valueText!!,
                            style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                        )
                    }
                }
                if (s.refused == null && v != null) {
                    val points = history[s.index].snapshot()
                    val count = points.maxOfOrNull { it.size } ?: 0
                    val series = (0 until count).map { axis -> points.map { it.getOrNull(axis) } }
                    LineGraph(
                        series, liveRange(points), LIVE_HISTORY, s.sensor.name,
                        if (count == 1) listOf(scheme.primary) else axisColours,
                        Modifier.width(96.dp), strokeWidth = 1.5.dp, height = 32.dp,
                    )
                }
            }
        }
    }
}

private val SPACES = Regex(" +")

private const val LIVE_TICK_MS = 150L
/** About nine seconds at one point every 150 ms. */
private const val LIVE_HISTORY = 60

/** x, y and z, in the usual red, green and blue; each axis letter in the values is coloured the same. */
private val AXIS_COLOURS = listOf(Color(0xFFE5534B), Color(0xFF3FB950), Color(0xFF539BF5))

/** Darker versions for a light background, where the set above is only 2.5 to 3.7 to 1 and the axis letters are text. */
private val AXIS_COLOURS_LIGHT = listOf(Color(0xFFB3261E), Color(0xFF1B7A2B), Color(0xFF1A5FB4))

/**
 * Pure, for tests: the graph's vertical range, from the lowest to the highest value shown, with a little room.
 * A flat line (an on-change sensor that has not changed) gets a small range around its value, so it sits in the
 * middle instead of on an edge.
 */
internal fun liveRange(points: List<FloatArray>): ClosedFloatingPointRange<Float> {
    val all = points.flatMap { p -> p.filter { it.isFinite() } }
    if (all.isEmpty()) return 0f..1f
    val lo = all.min()
    val hi = all.max()
    val pad = ((hi - lo) * 0.1f).takeIf { it > 0f } ?: (kotlin.math.abs(lo) * 0.05f).coerceAtLeast(0.5f)
    return (lo - pad)..(hi + pad)
}

/**
 * Pure, for tests: a value as shown in a live row. A sensor that only reports whole steps (a step counter, most
 * proximity sensors) shows no decimals; every other one always shows two, so a reading never flips between
 * "143" and "143.59". Values of 1000 or more drop the decimals to stay short.
 */
internal fun liveNumber(v: Float, whole: Boolean = false): String = when {
    !v.isFinite() -> v.toString()
    // Some sensors report a placeholder such as -1e30 when they have no reading; 31 digits would not fit.
    kotlin.math.abs(v) >= 1e7f -> String.format(Locale.ROOT, "%.2e", v)
    whole || kotlin.math.abs(v) >= 1000f -> String.format(Locale.ROOT, "%.0f", v).let { if (it == "-0") "0" else it }
    // A tiny negative would print as -0.00, which only flickers; it reads as 0.00.
    else -> String.format(Locale.ROOT, "%.2f", v).let { if (it == "-0.00") "0.00" else it }
}

/** Each number is right-aligned in this many characters, so digits stay in the same columns as they change. */
private const val LIVE_NUMBER_WIDTH = 7

/** The unit the first values share, or null. It is shown after the sensor's name. */
private fun liveUnit(type: Int, size: Int): String? =
    SensorLogic.layout(type)?.take(minOf(3, size))?.map { it.unit }?.distinct()?.singleOrNull()?.takeIf { it.isNotEmpty() }

/** At most three values, each after its axis letter in its graph colour, each in a fixed-width slot. */
private fun liveValueText(type: Int, values: FloatArray, whole: Boolean, ink: Color, axisColours: List<Color>): AnnotatedString = buildAnnotatedString {
    val slots = SensorLogic.layout(type)
    val n = minOf(3, values.size)
    for (i in 0 until n) {
        if (i > 0) append(" ")
        val axis = slots?.getOrNull(i)?.axis?.takeIf { it.length <= 3 }
        if (axis != null && n > 1) {
            withStyle(SpanStyle(color = axisColours[i])) { append(axis) }
        }
        val number = liveNumber(values[i], whole)
        // Without a short axis letter the number itself takes its line's colour, so each still matches the graph.
        withStyle(SpanStyle(color = if (axis == null && n > 1) axisColours[i] else ink)) {
            append(if (n > 1) number.padStart(LIVE_NUMBER_WIDTH) else number)
        }
    }
}
