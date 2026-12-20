// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import kotlin.math.abs
import kotlin.math.sqrt

/** Standard gravity in m/s2, and how far a phone at rest may read from it before the accelerometer test fails to pass. */
internal const val GRAVITY = 9.81

// ponytail: a flat tolerance. A cheap accelerometer with a large offset error would not pass at 0.6.
internal const val ACCEL_TOLERANCE = 0.6

/** A calibrated gyroscope at rest reads under about 0.05 rad/s; 0.1 rad/s (5.7 degrees a second) leaves margin. */
internal const val GYRO_LIMIT = 0.1

/** How long the accelerometer or gyroscope must stay inside its limit for the test to pass. */
internal const val REST_HOLD_MS = 1000L

/** The light reading must change by this factor, measured on lux plus one so a dark room is not a division by zero. */
internal const val LIGHT_FACTOR = 10.0

internal fun magnitude(x: Float, y: Float, z: Float): Double = sqrt((x * x + y * y + z * z).toDouble())

/** The proximity sensor's near state: most report only two values, the maximum range for far and something lower for near. */
internal fun proximityIsNear(value: Float, maxRange: Float): Boolean = value < maxRange

/** Highest over lowest, each plus one. A phone moved from a dark room to a lit window gives well over 10. */
internal fun luxFactor(lowest: Float, highest: Float): Double = (highest + 1.0) / (lowest + 1.0)

internal fun accelerometerAtRest(x: Float, y: Float, z: Float): Boolean = abs(magnitude(x, y, z) - GRAVITY) <= ACCEL_TOLERANCE

internal fun gyroscopeAtRest(x: Float, y: Float, z: Float): Boolean = magnitude(x, y, z) <= GYRO_LIMIT

/** Time a condition has held without a break. Feed it every reading; it returns the milliseconds so far. */
internal class HoldTimer {
    private var since = -1L

    fun update(nowMs: Long, ok: Boolean): Long {
        if (!ok) {
            since = -1L
            return 0L
        }
        if (since < 0) since = nowMs
        return nowMs - since
    }
}
