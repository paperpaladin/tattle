// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.hardware.Sensor
import android.hardware.SensorAdditionalInfo
import android.hardware.SensorEvent
import android.hardware.SensorEventCallback
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread

/** What one sensor delivered during the window. */
internal class SensorSample {
    var count = 0
    var firstNs = 0L
    var lastNs = 0L
    var last: FloatArray? = null
    val frames = ArrayList<String>()
    var frameCount = 0
}

/** Everything the one-shot window collected. `refused` holds the sensors that were not registered, with the reason. */
internal class SensorSnapshot(val samples: Map<Sensor, SensorSample>, val refused: Map<Sensor, String>, val windowMs: Long)

internal const val SENSOR_WINDOW_MS = 400L
private const val MAX_FRAMES_KEPT = 8

/**
 * Registers one listener for every sensor in `sensors` (except those in `skip`) at
 * SENSOR_DELAY_FASTEST on a HandlerThread, waits `windowMs` in total, then unregisters and stops the
 * thread. Observed on the Android 16 emulator: for an app targeting 31 or later without
 * HIGH_SAMPLING_RATE_SENSORS, SENSOR_DELAY_FASTEST is refused with a SecurityException, not
 * quietly lowered. In that case the sensor is registered again at 200 Hz, the fastest allowed.
 */
/** 200 Hz, the fastest rate an app without HIGH_SAMPLING_RATE_SENSORS may ask for. */
private const val SENSOR_CAPPED_PERIOD_US = 5000

internal fun sensorTakeSnapshot(
    manager: SensorManager,
    sensors: List<Sensor>,
    skip: Map<Sensor, String>,
    windowMs: Long = SENSOR_WINDOW_MS,
): SensorSnapshot {
    val samples = HashMap<Sensor, SensorSample>()
    val refused = HashMap<Sensor, String>(skip)
    val lock = Any()
    val thread = HandlerThread("tattle-sensors")
    thread.start()
    // SensorEventCallback is a SensorEventListener2 that also receives additional-info frames.
    val callback = object : SensorEventCallback() {
        override fun onSensorChanged(event: SensorEvent) {
            synchronized(lock) {
                val s = samples.getOrPut(event.sensor) { SensorSample() }
                if (s.count == 0) s.firstNs = event.timestamp
                s.lastNs = event.timestamp
                s.count++
                // The framework reuses the values array between events, so it is copied.
                s.last = event.values.copyOf()
            }
        }

        override fun onSensorAdditionalInfo(info: SensorAdditionalInfo) {
            synchronized(lock) {
                val s = samples.getOrPut(info.sensor) { SensorSample() }
                s.frameCount++
                if (s.frames.size < MAX_FRAMES_KEPT) s.frames += sensorFrameText(info)
            }
        }
    }
    try {
        val handler = Handler(thread.looper)
        for (sensor in sensors) {
            if (sensor in skip) continue
            // Seen on a Galaxy Note9: registerListener returns false for these, with no reason given.
            if (sensor.reportingMode == Sensor.REPORTING_MODE_ONE_SHOT) {
                refused[sensor] = "a one-shot sensor takes no listener: it fires once, through requestTriggerSensor"
                continue
            }
            try {
                if (!manager.registerListener(callback, sensor, SensorManager.SENSOR_DELAY_FASTEST, handler)) {
                    refused[sensor] = "registerListener returned false"
                }
            } catch (fastestRefused: SecurityException) {
                try {
                    if (!manager.registerListener(callback, sensor, SENSOR_CAPPED_PERIOD_US, handler)) {
                        refused[sensor] = "registerListener returned false"
                    }
                } catch (t: Throwable) {
                    refused[sensor] = t.toString()
                }
            } catch (t: Throwable) {
                refused[sensor] = t.toString()
            }
        }
        Thread.sleep(windowMs)
    } finally {
        manager.unregisterListener(callback)
        thread.quitSafely()
        thread.join(300)
    }
    return synchronized(lock) { SensorSnapshot(HashMap(samples), refused, windowMs) }
}

private fun sensorFrameText(info: SensorAdditionalInfo): String {
    val floats = info.floatValues?.takeIf { it.isNotEmpty() }?.joinToString(", ") { SensorLogic.number(it) }
    val ints = info.intValues?.takeIf { it.isNotEmpty() }?.joinToString(", ")
    val body = listOfNotNull(floats?.let { "floats $it" }, ints?.let { "ints $it" }).joinToString("; ")
    return "${SensorLogic.additionalInfoName(info.type)} (serial ${info.serial})" + if (body.isEmpty()) "" else ": $body"
}
