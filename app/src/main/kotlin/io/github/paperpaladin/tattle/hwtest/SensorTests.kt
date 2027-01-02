// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.monitor.LineGraph
import io.github.paperpaladin.tattle.providers.SensorLogic
import kotlin.math.log10
import kotlinx.coroutines.delay

/** The latest reading of one sensor. [sensor] is null when the device has none of that type. */
private class SensorLive(val sensor: Sensor?) {
    var values by mutableStateOf<FloatArray?>(null)
    var accuracy by mutableIntStateOf(-1)
    var count by mutableIntStateOf(0)
    var error by mutableStateOf<String?>(null)

    /** No event at all within [SENSOR_SILENT_MS] of registering. */
    var silent by mutableStateOf(false)
}

/** A registered sensor that has sent nothing after this long is switched off, as GrapheneOS's Sensors permission does. */
private const val SENSOR_SILENT_MS = 5000L

/** Listens to the default sensor of [type] for as long as the caller is in the composition, then lets go of it. */
@Composable
private fun rememberSensor(type: Int): SensorLive {
    val manager = LocalContext.current.getSystemService(SensorManager::class.java)
    val live = remember(type) { SensorLive(runCatching { manager?.getDefaultSensor(type) }.getOrNull()) }
    LaunchedEffect(live) {
        if (live.sensor == null) return@LaunchedEffect
        delay(SENSOR_SILENT_MS)
        if (live.count == 0) live.silent = true
    }
    DisposableEffect(live) {
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                live.values = event.values.copyOf()
                live.accuracy = event.accuracy
                live.count++
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
                live.accuracy = accuracy
            }
        }
        if (manager != null && live.sensor != null) {
            try {
                if (!manager.registerListener(listener, live.sensor, SensorManager.SENSOR_DELAY_UI)) live.error = "registerListener returned false"
            } catch (t: Throwable) {
                live.error = t.toString()
            }
        }
        onDispose { runCatching { manager?.unregisterListener(listener) } }
    }
    return live
}

/** Shows why a sensor test cannot run, with Skip, or runs [content]. */
@Composable
private fun WithSensor(live: SensorLive, finish: Finish, content: @Composable () -> Unit) {
    when {
        live.sensor == null -> UnavailableFrame(stringResource(R.string.hwtest_sensor_missing), finish)
        live.error != null -> UnavailableFrame(stringResource(R.string.hwtest_sensor_error, live.error.orEmpty()), finish)
        live.silent && live.count == 0 -> UnavailableFrame(stringResource(R.string.hwtest_sensor_silent), finish)
        else -> content()
    }
}

/** Cover the top of the phone and uncover it: passes when both the near and the far state have been seen. */
@Composable
internal fun ProximityTest(finish: Finish) {
    val live = rememberSensor(Sensor.TYPE_PROXIMITY)
    var near by remember { mutableStateOf(false) }
    var far by remember { mutableStateOf(false) }
    val max = live.sensor?.maximumRange ?: 0f
    val value = live.values?.getOrNull(0)
    val resources = LocalResources.current
    LaunchedEffect(live.count) {
        if (value != null) if (proximityIsNear(value, max)) near = true else far = true
        if (near && far) finish(TestResult.PASS, resources.getString(R.string.hwtest_proximity_note))
    }
    WithSensor(live, finish) {
        TestFrame(stringResource(R.string.hwtest_proximity_help), finish, passEnabled = false) {
            Text(
                if (value == null) stringResource(R.string.hwtest_sensor_waiting) else stringResource(R.string.hwtest_proximity_value, value, max),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(R.string.hwtest_proximity_seen, flagText(near), flagText(far)))
        }
    }
}

@Composable
private fun flagText(seen: Boolean): String = stringResource(if (seen) R.string.hwtest_seen else R.string.hwtest_not_seen)

private const val LIGHT_WINDOW = 120

/** A live lux value and graph. Passes when the highest reading is at least [LIGHT_FACTOR] times the lowest, each plus one. */
@Composable
internal fun LightTest(finish: Finish) {
    val live = rememberSensor(Sensor.TYPE_LIGHT)
    val history = remember { mutableStateListOf<Float?>() }
    var lowest by remember { mutableStateOf(Float.MAX_VALUE) }
    var highest by remember { mutableStateOf(0f) }
    val lux = live.values?.getOrNull(0)
    val resources = LocalResources.current
    LaunchedEffect(live.count) {
        if (lux == null) return@LaunchedEffect
        lowest = minOf(lowest, lux)
        highest = maxOf(highest, lux)
        // The graph is logarithmic: lux spans five orders of magnitude.
        history.add(log10(1f + lux))
        while (history.size > LIGHT_WINDOW) history.removeAt(0)
        if (luxFactor(lowest, highest) >= LIGHT_FACTOR) {
            finish(TestResult.PASS, resources.getString(R.string.hwtest_light_note, oneDp(lowest.toDouble()), oneDp(highest.toDouble())))
        }
    }
    WithSensor(live, finish) {
        TestFrame(stringResource(R.string.hwtest_light_help, LIGHT_FACTOR.toInt()), finish, passEnabled = false) {
            Text(
                if (lux == null) stringResource(R.string.hwtest_sensor_waiting) else stringResource(R.string.hwtest_light_value, oneDp(lux.toDouble())),
                style = MaterialTheme.typography.titleMedium,
            )
            if (lux != null) {
                Text(stringResource(R.string.hwtest_light_range, oneDp(lowest.toDouble()), oneDp(highest.toDouble()), oneDp(luxFactor(lowest, highest))))
            }
            LineGraph(
                series = listOf(history.toList()),
                range = 0f..5.5f,
                window = LIGHT_WINDOW,
                label = stringResource(R.string.hwtest_light_graph),
                colors = listOf(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

/** The live heading from the rotation vector and the magnetometer's accuracy. Pass is the user's judgement. */
@Composable
internal fun CompassTest(finish: Finish) {
    val magnet = rememberSensor(Sensor.TYPE_MAGNETIC_FIELD)
    val rotation = rememberSensor(Sensor.TYPE_ROTATION_VECTOR)
    val resources = LocalResources.current
    val heading = rotation.values?.let { SensorLogic.headingFromRotationVector(it) }
    val accuracyName = when (magnet.accuracy) {
        SensorManager.SENSOR_STATUS_UNRELIABLE -> R.string.hwtest_accuracy_unreliable
        SensorManager.SENSOR_STATUS_ACCURACY_LOW -> R.string.hwtest_accuracy_low
        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> R.string.hwtest_accuracy_medium
        SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> R.string.hwtest_accuracy_high
        else -> R.string.hwtest_accuracy_unknown
    }
    WithSensor(magnet, finish) {
        TestFrame(
            stringResource(R.string.hwtest_compass_help),
            finish,
            note = { resources.getString(R.string.hwtest_compass_note, resources.getString(accuracyName), magnet.accuracy) },
        ) {
            Text(
                if (heading == null) stringResource(R.string.hwtest_compass_no_heading) else stringResource(R.string.hwtest_compass_heading, oneDp(heading)),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(R.string.hwtest_compass_accuracy, stringResource(accuracyName), magnet.accuracy))
            magnet.values?.let { Text(stringResource(R.string.hwtest_compass_field, oneDp(magnitude(it[0], it[1], it[2])))) }
        }
    }
}

/** Passes when the acceleration magnitude stays within [ACCEL_TOLERANCE] of 9.81 m/s2 for a second. */
@Composable
internal fun AccelerometerTest(finish: Finish) {
    val live = rememberSensor(Sensor.TYPE_ACCELEROMETER)
    val timer = remember { HoldTimer() }
    var held by remember { mutableStateOf(0L) }
    val v = live.values
    val resources = LocalResources.current
    LaunchedEffect(live.count) {
        if (v == null) return@LaunchedEffect
        held = timer.update(SystemClock.elapsedRealtime(), accelerometerAtRest(v[0], v[1], v[2]))
        if (held >= REST_HOLD_MS) finish(TestResult.PASS, resources.getString(R.string.hwtest_accel_note, twoDp(magnitude(v[0], v[1], v[2]))))
    }
    WithSensor(live, finish) {
        TestFrame(stringResource(R.string.hwtest_accel_help, GRAVITY, ACCEL_TOLERANCE, REST_HOLD_MS / 1000.0), finish, passEnabled = false) {
            if (v == null) {
                Text(stringResource(R.string.hwtest_sensor_waiting))
            } else {
                val m = magnitude(v[0], v[1], v[2])
                Text(stringResource(R.string.hwtest_accel_value, twoDp(m)), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.hwtest_accel_axes, twoDp(v[0].toDouble()), twoDp(v[1].toDouble()), twoDp(v[2].toDouble())))
                Text(stringResource(R.string.hwtest_hold, held))
            }
        }
    }
}

/** Passes when the angular rate stays under [GYRO_LIMIT] rad/s for a second. */
@Composable
internal fun GyroscopeTest(finish: Finish) {
    val live = rememberSensor(Sensor.TYPE_GYROSCOPE)
    val timer = remember { HoldTimer() }
    var held by remember { mutableStateOf(0L) }
    val v = live.values
    val resources = LocalResources.current
    LaunchedEffect(live.count) {
        if (v == null) return@LaunchedEffect
        held = timer.update(SystemClock.elapsedRealtime(), gyroscopeAtRest(v[0], v[1], v[2]))
        if (held >= REST_HOLD_MS) finish(TestResult.PASS, resources.getString(R.string.hwtest_gyro_note, twoDp(magnitude(v[0], v[1], v[2]))))
    }
    WithSensor(live, finish) {
        TestFrame(stringResource(R.string.hwtest_gyro_help, GYRO_LIMIT, REST_HOLD_MS / 1000.0), finish, passEnabled = false) {
            if (v == null) {
                Text(stringResource(R.string.hwtest_sensor_waiting))
            } else {
                Text(stringResource(R.string.hwtest_gyro_value, twoDp(magnitude(v[0], v[1], v[2]))), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.hwtest_hold, held))
            }
        }
    }
}
