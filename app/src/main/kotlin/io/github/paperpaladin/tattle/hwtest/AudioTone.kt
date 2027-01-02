// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val TONE_SAMPLE_RATE = 44100
internal const val TONE_HZ = 440.0

/** Half of full scale: loud enough to hear, kind to a small speaker. */
private const val TONE_LEVEL = 0.5
private const val FADE_MS = 10

/**
 * A sine tone as 16-bit PCM. [channels] is 1 or 2; two channels are interleaved left, right, and
 * [left] and [right] (0 to 1) scale each side, so (1, 0) plays on the left speaker only. A mono
 * tone uses [left]. The first and last 10 ms fade so the start and end do not click.
 */
internal fun sineTone(sampleRate: Int, millis: Int, hz: Double, channels: Int, left: Float, right: Float): ShortArray {
    val frames = sampleRate * millis / 1000
    val fade = (sampleRate * FADE_MS / 1000).coerceAtLeast(1)
    val out = ShortArray(frames * channels)
    for (i in 0 until frames) {
        val envelope = min(1.0, min(i, frames - 1 - i).toDouble() / fade)
        val v = sin(2 * PI * hz * i / sampleRate) * TONE_LEVEL * envelope * Short.MAX_VALUE
        if (channels == 1) {
            out[i] = (v * left).roundToInt().toShort()
        } else {
            out[2 * i] = (v * left).roundToInt().toShort()
            out[2 * i + 1] = (v * right).roundToInt().toShort()
        }
    }
    return out
}

/** The loudest sample as a whole percentage of full scale. Zero for silence or an empty array. */
internal fun peakPercent(samples: ShortArray, count: Int = samples.size): Int {
    var peak = 0
    for (i in 0 until min(count, samples.size)) peak = maxOf(peak, abs(samples[i].toInt()))
    return (peak * 100.0 / Short.MAX_VALUE).roundToInt()
}

/**
 * Whether a recording is digital silence: the loudest sample is within a few steps of zero. A working
 * microphone in a quiet room still shows some noise, so this means the input was muted, blocked by a
 * privacy switch or taken by another app.
 */
internal fun recordingIsSilent(samples: ShortArray, count: Int = samples.size): Boolean {
    for (i in 0 until min(count, samples.size)) if (abs(samples[i].toInt()) > SILENT_PEAK) return false
    return true
}

private const val SILENT_PEAK = 2
