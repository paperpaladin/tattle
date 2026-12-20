// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.media.MediaCodecInfo.CodecProfileLevel as P
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodecLogicTest {
    private fun video(mime: String, w: Int, h: Int, fpsMax: Int, fpsAt: Int, vararg profiles: Int) =
        CodecTypeDesc(mime, profiles.map { it to 0 }, w, h, fpsAt, fpsMax)

    private fun codec(name: String, enc: Boolean, hw: Boolean, vararg types: CodecTypeDesc, alias: Boolean = false) =
        CodecDesc(name, name, alias, enc, hw, !codecIsSoftwareByName(name), types.toList())

    private val list = listOf(
        codec("c2.qti.avc.decoder", false, true, video("video/avc", 4096, 2304, 240, 60)),
        codec("c2.android.avc.decoder", false, false, video("video/avc", 1920, 1088, 60, 30)),
        codec("c2.qti.hevc.decoder", false, true, video("video/hevc", 8192, 4320, 480, 30, P.HEVCProfileMain, P.HEVCProfileMain10HDR10)),
        codec("c2.qti.avc.encoder", true, true, video("video/avc", 3840, 2160, 120, 60)),
        codec("c2.qti.avc.decoder.secure", false, true, video("video/avc", 3840, 2160, 60, 60), alias = true),
        codec("c2.qti.dv.decoder", false, true, video("video/dolby-vision", 3840, 2160, 60, 60, P.DolbyVisionProfileDvheSt)),
        codec("c2.android.vp9.decoder", false, false, video("video/x-vnd.on2.vp9", 4096, 4096, 60, 30, P.VP9Profile2HDR10Plus)),
    )

    @Test fun counts() {
        val c = codecCounts(list)
        assertEquals(7, c.total)
        assertEquals(6, c.decoders)
        assertEquals(1, c.encoders)
        assertEquals(5, c.hardware)
        assertEquals(2, c.software)
        assertEquals(1, c.aliases)
    }

    @Test fun nameHeuristic() {
        assertTrue(codecIsSoftwareByName("OMX.google.h264.decoder"))
        assertTrue(codecIsSoftwareByName("c2.android.aac.encoder"))
        assertFalse(codecIsSoftwareByName("c2.qti.avc.decoder"))
    }

    @Test fun formatSummaryPicksLargestAndSkipsAliases() {
        val s = codecFormatSummary(list, setOf("video/avc"))
        val hw = s.hardwareDecode!!
        // The alias is larger at 4K but is not counted; the canonical codec has 4096x2304.
        assertEquals("c2.qti.avc.decoder", hw.codec)
        assertEquals(4096, hw.width)
        assertEquals(60, hw.fpsAtMaxSize)
        assertEquals(240, hw.maxFps)
        assertEquals(1, hw.count)
        assertEquals(1920, s.softwareDecode!!.width)
        assertEquals(3840, s.hardwareEncode!!.width)
        assertNull(s.softwareEncode)
    }

    @Test fun formatSummaryMissingFormat() {
        val s = codecFormatSummary(list, setOf("video/av01"))
        assertNull(s.hardwareDecode)
        assertEquals("no", codecLimitsText(s.hardwareDecode))
    }

    @Test fun limitsText() {
        val text = codecLimitsText(codecFormatSummary(list, setOf("video/avc")).hardwareDecode)
        assertEquals("yes, 1 codec, up to 4096x2304 at 60 fps (240 fps at smaller sizes), best c2.qti.avc.decoder", text)
    }

    @Test fun hdrFromProfiles() {
        val rows = codecHdrRows(list).associateBy { it.name }
        assertEquals(listOf("HEVC"), rows["HDR10"]!!.hardware)
        assertTrue(rows["HDR10"]!!.software.isEmpty())
        // VP9 HDR10+ is only in a software decoder here.
        assertEquals(listOf("VP9"), rows["HDR10+"]!!.software)
        assertTrue(rows["HDR10+"]!!.hardware.isEmpty())
        assertEquals(listOf("Dolby Vision"), rows["Dolby Vision"]!!.hardware)
        // HEVC Main 10 HDR10 and Dolby Vision 8.4 are 10-bit, so HLG is inferred for both.
        assertEquals(listOf("Dolby Vision", "HEVC"), rows["HLG"]!!.hardware)
        assertTrue(rows["HLG"]!!.derivation.startsWith("inferred"))
        assertEquals("hardware decode: HEVC; software decode: none", codecHdrText(rows["HDR10"]!!))
    }

    @Test fun profileAndLevelNames() {
        assertEquals("High", codecProfileName("video/avc", P.AVCProfileHigh))
        assertEquals("level 4.1", codecLevelName("video/avc", P.AVCLevel41))
        assertEquals("Main 10 HDR10+", codecProfileName("video/hevc", P.HEVCProfileMain10HDR10Plus))
        assertEquals("level Main tier 5.1", codecLevelName("video/hevc", P.HEVCMainTierLevel51))
        assertEquals("profile 0x7777", codecProfileName("video/avc", 0x7777))
        assertEquals("profile 0x1", codecProfileName("audio/unknown", 1))
        assertEquals("level 0x9999", codecLevelName("video/avc", 0x9999))
    }

    @Test fun profileLevelText() {
        val pairs = listOf(P.AVCProfileHigh to P.AVCLevel41, P.AVCProfileHigh to P.AVCLevel4, P.AVCProfileMain to P.AVCLevel3)
        assertEquals("High (level 4, level 4.1); Main (level 3)", codecProfileLevelText("video/avc", pairs))
        // AAC reports level 0, which is not shown.
        assertEquals("LC; HE (SBR)", codecProfileLevelText("audio/mp4a-latm", listOf(P.AACObjectLC to 0, P.AACObjectHE to 0)))
    }

    @Test fun colourFormats() {
        assertEquals("YUV420 flexible (0x7f420888)", codecColourFormatName(0x7F420888))
        assertEquals("Surface (0x7f000789)", codecColourFormatName(0x7F000789))
        assertEquals("0x7fa30c04", codecColourFormatName(0x7FA30C04))
        assertEquals("YUV420 planar (0x13), YUV420 semi-planar (0x15)", codecColourFormatsText(listOf(21, 19, 21)))
    }

    @Test fun bitrateModes() {
        assertEquals("CBR (constant bitrate)", codecBitrateModeName(2))
        assertEquals("CBR-FD (constant bitrate, frame dropping allowed)", codecBitrateModeName(3))
        assertEquals("mode 9", codecBitrateModeName(9))
    }

    @Test fun featureText() {
        val f = CODEC_FEATURES
        val text = codecFeatureText(
            listOf(
                CodecFeatureState(f[0], true, true), CodecFeatureState(f[1], false, false),
                CodecFeatureState(f[12], null, null),
            ),
        )
        assertEquals("supported: adaptive playback (required); not supported: secure playback; not known on this release: detached surface (API 35)", text)
        assertEquals("supported: none", codecFeatureText(emptyList()))
    }

    @Test fun rangeText() {
        assertEquals("16 to 4096 px", codecRangeText(16, 4096, "px"))
        assertEquals("2", codecRangeText(2, 2))
    }

    @Test fun fingerprintEntriesAndUnusedMimes() {
        val entries = codecFingerprintEntries(list)
        assertEquals(7, entries.size)
        assertTrue(entries.contains("c2.qti.hevc.decoder|video/hevc|${P.HEVCProfileMain}/0,${P.HEVCProfileMain10HDR10}/0"))
        assertEquals(listOf("audio/opus"), codecUnusedMimes(listOf("video/avc", "audio/opus", "VIDEO/avc"), listOf("video/AVC")))
        assertNotNull(CODEC_AUDIO_FORMATS.firstOrNull { it.key == "eac3_joc" })
    }
}
