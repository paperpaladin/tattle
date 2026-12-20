// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.hardware.camera2.CameraMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraLogicTest {
    @Test fun megapixelsAndPitch() {
        assertEquals(12.192, cameraMegapixels(4000, 3048)!!, 1e-9)
        assertNull(cameraMegapixels(0, 3000))
        // A 6.4 mm wide sensor with 4000 columns has a 1.6 micrometre pitch.
        assertEquals(1.6, cameraPixelPitchUm(6.4f, 4000)!!, 1e-6)
        assertNull(cameraPixelPitchUm(0f, 4000))
    }

    @Test fun equivalentFocalLength() {
        // A 36 x 24 mm sensor is the reference, so the focal length is unchanged.
        assertEquals(50.0, cameraEquivalentFocal35(50f, 36.0, 24.0)!!, 0.01)
        // A 6.4 x 4.8 mm sensor (8 mm diagonal) with a 5 mm lens is about 27 mm.
        assertEquals(27.0, cameraEquivalentFocal35(5f, 6.4, 4.8)!!, 0.1)
        assertNull(cameraEquivalentFocal35(0f, 6.4, 4.8))
        assertNull(cameraEquivalentFocal35(5f, 0.0, 0.0))
    }

    @Test fun activeArea() {
        val (w, h) = cameraActiveSizeMm(6.4f, 4.8f, 4000, 3000, 2000, 1500)!!
        assertEquals(3.2, w, 1e-6)
        assertEquals(2.4, h, 1e-6)
        assertNull(cameraActiveSizeMm(6.4f, 4.8f, 0, 3000, 2000, 1500))
    }

    @Test fun fieldOfView() {
        // 50 mm on a 36 mm width gives 39.6 degrees.
        assertEquals(39.6, cameraFieldOfView(50f, 36.0)!!, 0.05)
        assertNull(cameraFieldOfView(0f, 36.0))
        assertEquals("39.6 x 27 (diagonal 46.8)", cameraFieldOfViewText(50f, 36.0, 24.0))
        assertNull(cameraFieldOfViewText(-1f, 36.0, 24.0))
    }

    @Test fun rangesAndDurations() {
        assertEquals("50 to 3200", cameraRange(50, 3200))
        assertEquals("0.5 to 8 x", cameraRange(0.5f, 8f, "x"))
        assertEquals("30", cameraFpsRange(30, 30))
        assertEquals("15-60", cameraFpsRange(15, 60))
        assertEquals("500 ns", cameraDuration(500))
        assertEquals("13.5 µs", cameraDuration(13_500))
        assertEquals("33.33 ms", cameraDuration(33_333_333))
        assertEquals("2.5 s", cameraDuration(2_500_000_000))
    }

    @Test fun sizeLists() {
        assertNull(cameraSizeList(emptyList()))
        assertEquals("1 size, largest 640x480 (0.3 MP): 640x480", cameraSizeList(listOf(640 to 480, 640 to 480)))
        assertEquals(
            "3 sizes, largest 4000x3000 (12 MP): 4000x3000, 1920x1080, 640x480",
            cameraSizeList(listOf(640 to 480, 4000 to 3000, 1920 to 1080)),
        )
    }

    @Test fun names() {
        assertEquals("LEVEL_3", cameraHardwareLevelName(CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3))
        assertEquals("unknown (9)", cameraHardwareLevelName(9))
        assertEquals("front", cameraFacingName(0))
        assertEquals("BACKWARD_COMPATIBLE, RAW, LOGICAL_MULTI_CAMERA", cameraCapabilityNames(intArrayOf(0, 3, 11)))
        assertNull(cameraCapabilityNames(intArrayOf()))
        assertNull(cameraAfModeNames(null))
        assertEquals("OFF, AUTO, CONTINUOUS_PICTURE, unknown (9)", cameraAfModeNames(intArrayOf(0, 1, 4, 9)))
        assertEquals("RGGB", cameraColorFilterName(0))
        assertEquals("PREVIEW, unknown (99)", cameraStreamUseCaseNames(longArrayOf(1, 99)))
        assertEquals("HLG10", cameraDynamicRangeName(2))
    }

    @Test fun keysAndIds() {
        assertTrue(cameraIsVendorKey("com.vendor.sensor.foo"))
        assertTrue(!cameraIsVendorKey("android.lens.facing"))
        assertEquals(listOf("0", "1", "2", "10", "ext"), cameraIdOrder(listOf("10", "ext", "2", "0", "1")))
    }
}
