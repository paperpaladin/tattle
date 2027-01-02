// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioToneTest {
    @Test
    fun stereoLengthIsFramesTimesTwo() {
        assertEquals(44100 / 10 * 2, sineTone(44100, 100, 440.0, 2, 1f, 1f).size)
    }

    @Test
    fun leftOnlyLeavesTheRightChannelSilent() {
        val t = sineTone(44100, 200, 440.0, 2, 1f, 0f)
        assertTrue((0 until t.size / 2).any { t[2 * it].toInt() != 0 })
        assertTrue((0 until t.size / 2).all { t[2 * it + 1].toInt() == 0 })
    }

    @Test
    fun peakIsAboutHalfScaleAndEdgesFade() {
        val t = sineTone(44100, 200, 440.0, 1, 1f, 0f)
        assertEquals(50, peakPercent(t), 2.0)
        assertEquals(0, t[0].toInt())
        assertEquals(0, t[t.lastIndex].toInt())
    }

    @Test
    fun silenceHasNoPeak() {
        assertEquals(0, peakPercent(ShortArray(100)))
        assertEquals(0, peakPercent(ShortArray(0)))
    }

    @Test
    fun silenceIsDetectedButRoomNoiseIsNot() {
        assertTrue(recordingIsSilent(ShortArray(100)))
        assertTrue(recordingIsSilent(ShortArray(0)))
        assertFalse(recordingIsSilent(ShortArray(100) { if (it == 50) 40 else 0 }))
        assertFalse(recordingIsSilent(ShortArray(100) { -30 }))
        // Only the samples actually read count.
        assertTrue(recordingIsSilent(ShortArray(100) { if (it > 10) 900 else 0 }, 10))
    }

    private fun assertEquals(expected: Int, actual: Int, delta: Double) =
        assertEquals(expected.toDouble(), actual.toDouble(), delta)
}
