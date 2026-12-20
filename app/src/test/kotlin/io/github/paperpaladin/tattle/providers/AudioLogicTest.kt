// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.media.AudioFormat
import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioLogicTest {
    @Test fun deviceTypes() {
        assertEquals("built-in speaker", audioDeviceTypeName(2))
        assertEquals("Bluetooth A2DP (media)", audioDeviceTypeName(8))
        assertEquals("unknown (999)", audioDeviceTypeName(999))
        assertTrue(audioIsBluetooth(8))
        assertFalse(audioIsBluetooth(2))
    }

    @Test fun encodings() {
        assertEquals("PCM 16-bit", audioEncodingName(AudioFormat.ENCODING_PCM_16BIT))
        assertEquals("Dolby Atmos (E-AC-3 JOC)", audioEncodingName(AudioFormat.ENCODING_E_AC3_JOC))
        assertEquals("Dolby TrueHD", audioEncodingName(AudioFormat.ENCODING_DOLBY_TRUEHD))
        assertEquals("unknown (12345)", audioEncodingName(12345))
    }

    @Test fun channelMasksDependOnDirection() {
        assertEquals("stereo", audioChannelMaskName(AudioFormat.CHANNEL_OUT_STEREO, true))
        assertEquals("5.1", audioChannelMaskName(AudioFormat.CHANNEL_OUT_5POINT1, true))
        assertEquals("mono", audioChannelMaskName(AudioFormat.CHANNEL_IN_MONO, false))
        // Bit 2 (value 4) is mono for an output mask but only a left channel for an input mask.
        assertEquals("mono", audioChannelMaskName(AudioFormat.CHANNEL_OUT_MONO, true))
        assertEquals("1 ch (0x4)", audioChannelMaskName(AudioFormat.CHANNEL_OUT_MONO, false))
        assertEquals("2 indexed channels (0x3)", audioIndexMaskName(3))
    }

    @Test fun stateNames() {
        assertEquals("music", audioStreamName(AudioManager.STREAM_MUSIC))
        assertEquals("in call", audioModeName(AudioManager.MODE_IN_CALL))
        assertEquals("vibrate", audioRingerName(AudioManager.RINGER_MODE_VIBRATE))
        assertEquals("media", audioUsageName(1))
        assertEquals("speech", audioContentTypeName(1))
        assertEquals("voice recognition", audioSourceName(6))
        assertEquals("unknown (77)", audioSourceName(77))
    }

    @Test fun flagSets() {
        assertEquals("not supported", audioDirectSupportName(0))
        assertEquals("offload with gapless", audioDirectSupportName(AudioManager.DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED))
        assertEquals(
            "offload, bitstream",
            audioDirectSupportName(AudioManager.DIRECT_PLAYBACK_OFFLOAD_SUPPORTED or AudioManager.DIRECT_PLAYBACK_BITSTREAM_SUPPORTED),
        )
        assertEquals(
            "supported with gapless",
            audioOffloadSupportName(AudioManager.PLAYBACK_OFFLOAD_SUPPORTED or AudioManager.PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED),
        )
        assertEquals("supported", audioOffloadSupportName(AudioManager.PLAYBACK_OFFLOAD_SUPPORTED))
    }

    @Test fun effectTypes() {
        assertEquals("equalizer", audioEffectTypeName("0BED4300-DDD6-11DB-8F34-0002A5D5C51B"))
        assertNull(audioEffectTypeName("00000000-0000-0000-0000-000000000000"))
    }

    @Test fun formatting() {
        assertNull(audioIntList(intArrayOf()))
        assertEquals("44100, 48000", audioIntList(intArrayOf(44100, 48000)))
        assertEquals("x 1.5, y 0, z -0.25", audioCoordinate(1.5f, 0f, -0.25f))
        assertEquals("2", audioNum(2f))
    }

    @Test fun formatText() {
        assertEquals(
            "PCM 16-bit, 48000 Hz, stereo",
            audioFormatText(48000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT, true),
        )
        assertEquals("48000 Hz", audioFormatText(48000, 0, AudioFormat.ENCODING_INVALID, false))
        assertEquals("", audioFormatText(0, 0, AudioFormat.ENCODING_INVALID, false))
    }

    @Test fun hashIgnoresOrder() {
        val a = audioSha256(listOf("b", "a"))
        assertEquals(a, audioSha256(listOf("a", "b")))
        assertEquals(64, a.length)
    }
}
