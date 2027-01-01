// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagramTest {
    @Test fun `a centred punch hole lands in the middle near the top`() {
        val s = screenShape(1080, 2400, 540f, 60f)
        assertEquals(0.45f, s.aspect, 0.001f)
        assertEquals(Offset(0.5f, 0.025f), s.cutout)
    }

    @Test fun `a corner cut-out keeps its side`() = assertEquals(0.1f, screenShape(1440, 2960, 144f, 70f).cutout!!.x, 0.001f)

    @Test fun `a phone on its side is drawn upright with the cut-out back at the top`() {
        // A top-left punch hole, as each sideways rotation reports it.
        for (s in listOf(screenShape(2340, 1080, 60f, 1000f, 1), screenShape(2340, 1080, 2280f, 80f, 3))) {
            assertEquals(1080f / 2340, s.aspect, 0.001f)
            assertEquals(80f / 1080, s.cutout!!.x, 0.001f)
            assertEquals(60f / 2340, s.cutout!!.y, 0.001f)
        }
        assertEquals(Offset(0.5f, 0.025f), screenShape(1080, 2400, 540f, 2340f, 2).cutout)
    }

    @Test fun `no cut-out and no screen size still give a phone`() {
        assertNull(screenShape(1080, 1920, null, null).cutout)
        assertEquals(0.46f, screenShape(0, 0, 5f, 5f).aspect, 0.001f)
        assertNull(screenShape(0, 0, 5f, 5f).cutout)
    }

    @Test fun `the cut-out keeps its size and turns with the screen`() {
        val up = screenShape(1080, 2400, 540f, 60f, 0, 120, 120, 108)
        assertEquals(120f / 1080, up.cutoutSize!!.width, 0.001f)
        assertEquals(120f / 2400, up.cutoutSize!!.height, 0.001f)
        assertEquals(0.1f, up.corner!!, 0.001f)
        // Sideways, a wide notch reported 80 wide and 300 tall is 300 wide again.
        val side = screenShape(2400, 1080, 40f, 540f, 1, 80, 300)
        assertEquals(300f / 1080, side.cutoutSize!!.width, 0.001f)
    }

    @Test fun `every reported camera is drawn, widest first, one side only`() {
        val lenses = listOf(
            LensFan("2", true, 77.0, 24.0), LensFan("3", true, 108.0, 13.0), LensFan("4", true, 76.0, 25.0),
            LensFan("1", false, 85.0, 20.0), LensFan("5", true, 77.0, 24.0),
        )
        assertEquals(listOf("3", "2", "5", "4"), lensFans(lenses, back = true).map { it.id })
        assertEquals(listOf("1"), lensFans(lenses, back = false).map { it.id })
    }

    @Test fun `a camera with optical zoom shows its range`() {
        assertEquals("24 mm", lensFanMm(LensFan("0", true, 80.0, 24.2)))
        assertEquals("24-70 mm", lensFanMm(LensFan("0", true, 80.0, 24.2, 70.4)))
        assertNull(lensFanMm(LensFan("0", true, 80.0, null)))
    }

    @Test fun `refresh rates are those of the current resolution, rounded and in order`() {
        val modes = listOf(Triple(1080, 2400, 120.00001f), Triple(1080, 2400, 60f), Triple(1440, 3200, 90f), Triple(1080, 2400, 59.94f))
        assertEquals(listOf(60, 120), refreshRates(modes, 1080, 2400))
    }

    @Test fun `a mode that reports no refresh rate is left out, so the bars never divide zero by zero`() {
        assertEquals(emptyList<Int>(), refreshRates(listOf(Triple(1080, 2400, 0f)), 1080, 2400))
    }

    @Test fun `diagram numbers and flags come only from rows that hold a value`() {
        val fields = listOf(
            io.github.paperpaladin.tattle.model.Field("a", "A", io.github.paperpaladin.tattle.model.FieldValue.Ok("4500.0", "mAh"), "s"),
            io.github.paperpaladin.tattle.model.Field("b", "B", io.github.paperpaladin.tattle.model.FieldValue.Ok("true"), "s"),
            io.github.paperpaladin.tattle.model.Field("c", "C", io.github.paperpaladin.tattle.model.FieldValue.Unsupported(31), "s"),
        )
        assertEquals(4500.0, fieldNumber(fields, "a")!!, 0.0)
        assertEquals(true, fieldFlag(fields, "b"))
        assertNull(fieldFlag(fields, "c"))
        assertNull(fieldNumber(fields, "missing"))
    }

    @Test fun `codec support prefers hardware, then software, per direction`() {
        val codecs = listOf(Triple("video/avc", false, true), Triple("video/avc", true, false), Triple("VIDEO/HEVC", false, false))
        assertEquals(CodecSupport.HARDWARE, codecSupport(codecs, "video/avc", encoder = false))
        assertEquals(CodecSupport.SOFTWARE, codecSupport(codecs, "video/avc", encoder = true))
        assertEquals(CodecSupport.SOFTWARE, codecSupport(codecs, "video/hevc", encoder = false))
        assertEquals(CodecSupport.NONE, codecSupport(codecs, "video/av01", encoder = false))
    }

    @Test fun `graphics versions decode as Android packs them`() {
        assertEquals(0x403000, vulkanVersion(3))
        assertTrue(glEsCovers(0x30002, 3, 1))
        assertTrue(glEsCovers(0x30002, 3, 2))
        assertFalse(glEsCovers(0x30001, 3, 2))
        assertFalse(glEsCovers(0x20000, 3, 0))
    }

    @Test fun `live graph range covers the values with room, and centres a flat line`() {
        val r = liveRange(listOf(floatArrayOf(0f, 10f), floatArrayOf(5f, 2f)))
        assertTrue(r.start < 0f && r.endInclusive > 10f)
        val flat = liveRange(listOf(floatArrayOf(884f), floatArrayOf(884f)))
        assertTrue(flat.start < 884f && flat.endInclusive > 884f)
        assertEquals(0f..1f, liveRange(emptyList()))
    }

    @Test fun `live numbers are short`() {
        assertEquals("9.81", liveNumber(9.80665f))
        assertEquals("0.00", liveNumber(-0.0001f))
        assertEquals("-0.50", liveNumber(-0.5f))
        assertEquals("1013", liveNumber(1013.25f))
        // Decimals are fixed per sensor, so a reading never changes width by losing them.
        assertEquals("5.00", liveNumber(5f))
        assertEquals("143.00", liveNumber(143f))
        assertEquals("5", liveNumber(5f, whole = true))
        assertEquals("-1.00e+30", liveNumber(-1e30f))
        assertEquals("1013", liveNumber(1013.2f))
        assertEquals("0", liveNumber(-0.2f, whole = true))
    }

    @Test fun `hard to change shows only what the phone let an app read, in a fixed order`() {
        val f = { id: String, v: io.github.paperpaladin.tattle.model.FieldValue -> io.github.paperpaladin.tattle.model.Field(id, id, v, "") }
        val sections = listOf(
            io.github.paperpaladin.tattle.model.Section("identifiers", "Identifiers", listOf(
                f("id.android_id", io.github.paperpaladin.tattle.model.FieldValue.Ok("a1")),
                f("id.gms.gsf_id", io.github.paperpaladin.tattle.model.FieldValue.Unavailable("not present")),
            )),
            io.github.paperpaladin.tattle.model.Section("drm", "DRM", listOf(
                f("id.mediadrm.widevine.device_unique_id", io.github.paperpaladin.tattle.model.FieldValue.Ok("w1")),
            )),
        )
        assertEquals(listOf("id.mediadrm.widevine.device_unique_id" to "w1", "id.android_id" to "a1"), hardToChange(sections))
        assertTrue(hardToChange(emptyList()).isEmpty())
    }
}
