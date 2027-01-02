// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.res.Configuration
import android.view.Display
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DisplayLogicTest {
    @Test fun numbers() {
        assertEquals("60", trimNumber(60.000004f))
        assertEquals("59.94", trimNumber(59.94f))
        assertEquals("120", trimNumber(120.0))
        assertEquals("0.5", trimNumber(0.5))
        assertEquals("Infinity", trimNumber(Float.POSITIVE_INFINITY))
    }

    @Test fun diagonal() {
        // 1080 x 2400 at 400 dpi is 2.7 in by 6 in.
        assertEquals(6.58, diagonalInches(1080, 2400, 400f, 400f)!!, 0.005)
        // Unequal densities are applied per axis: 3 in by 4 in.
        assertEquals(5.0, diagonalInches(300, 800, 100f, 200f)!!, 1e-9)
        assertNull(diagonalInches(1080, 2400, 0f, 400f))
        assertNull(diagonalInches(0, 2400, 400f, 400f))
    }

    @Test fun aspect() {
        assertEquals("2.22:1 (20:9)", aspectRatio(1080, 2400))
        assertEquals("2.17:1 (19.5:9)", aspectRatio(2340, 1080))
        assertEquals("1.78:1 (16:9)", aspectRatio(1920, 1080))
        assertEquals("1:1 (9:9)", aspectRatio(400, 400))
        assertNull(aspectRatio(0, 10))
    }

    @Test fun flags() {
        assertEquals(listOf("none"), displayFlagNames(0, "none"))
        assertEquals(
            listOf("supports protected buffers", "secure"),
            displayFlagNames(Display.FLAG_SECURE or Display.FLAG_SUPPORTS_PROTECTED_BUFFERS, "none"),
        )
        assertEquals(listOf("private", "presentation", "round"), displayFlagNames(4 or 8 or 16, "none"))
        // Bits with no public name are kept, as hex.
        assertEquals(listOf("secure", "0x80"), displayFlagNames(Display.FLAG_SECURE or 0x80, "none"))
        assertEquals(listOf("0x40000000"), displayFlagNames(1 shl 30, "none"))
    }

    @Test fun statesAndRotations() {
        assertEquals("on", displayStateName(Display.STATE_ON))
        assertEquals("doze, suspended", displayStateName(4))
        assertEquals("on, suspended", displayStateName(6))
        assertEquals("unknown (42)", displayStateName(42))
        assertEquals("0°", rotationName(0))
        assertEquals("270°", rotationName(3))
        assertEquals("unknown (4)", rotationName(4))
    }

    @Test fun hdr() {
        assertEquals("Dolby Vision, HDR10, HLG, HDR10+", hdrTypeNames(intArrayOf(1, 2, 3, 4), "none"))
        assertEquals("HLG+", hdrTypeName(6))
        assertEquals("unknown (9)", hdrTypeName(9))
        assertEquals("none", hdrTypeNames(intArrayOf(), "none"))
        assertEquals("none", hdrTypeNames(null, "none"))
        assertEquals("500", luminance(500f))
        assertEquals("0.0005", luminance(0.0005f))
        assertNull(luminance(-1f))
        assertNull(luminance(Float.NaN))
    }

    @Test fun modes() {
        assertEquals("#1 1080 x 2400 at 60 Hz", formatMode(1, 1080, 2400, 60.000004f))
        assertEquals(
            "#2 1080 x 2400 at 120 Hz, also 60, 90 Hz, HDR: HDR10, HLG",
            formatMode(2, 1080, 2400, 120f, floatArrayOf(90f, 60f), intArrayOf(2, 3)),
        )
        assertEquals("#3 3840 x 2160 at 59.94 Hz, HDR: none", formatMode(3, 3840, 2160, 59.94f, floatArrayOf(), intArrayOf()))
    }

    @Test fun screenLayout() {
        val layout = Configuration.SCREENLAYOUT_SIZE_LARGE or Configuration.SCREENLAYOUT_LONG_YES or
            Configuration.SCREENLAYOUT_ROUND_NO or Configuration.SCREENLAYOUT_LAYOUTDIR_RTL
        assertEquals("large", screenSizeClass(layout))
        assertEquals("yes", screenLongName(layout))
        assertEquals("no", screenRoundName(layout))
        assertEquals("right to left", layoutDirectionName(layout))
        assertEquals("undefined", screenSizeClass(0))
        assertEquals("xlarge", screenSizeClass(Configuration.SCREENLAYOUT_SIZE_XLARGE))
    }

    @Test fun configurationValues() {
        val uiMode = Configuration.UI_MODE_TYPE_TELEVISION or Configuration.UI_MODE_NIGHT_YES
        assertEquals("yes", uiModeNightName(uiMode))
        val colorMode = Configuration.COLOR_MODE_HDR_YES or Configuration.COLOR_MODE_WIDE_COLOR_GAMUT_NO
        assertEquals("yes", colorModeHdrName(colorMode))
        assertEquals("no", colorModeWideGamutName(colorMode))
        assertEquals("finger", touchscreenName(Configuration.TOUCHSCREEN_FINGER))
        assertEquals("QWERTY", keyboardName(Configuration.KEYBOARD_QWERTY))
        assertEquals("D-pad", navigationName(Configuration.NAVIGATION_DPAD))
        assertEquals("hidden", hiddenName(Configuration.HARDKEYBOARDHIDDEN_YES))
        assertEquals("exposed", hiddenName(Configuration.KEYBOARDHIDDEN_NO))
        assertEquals("landscape", orientationName(Configuration.ORIENTATION_LANDSCAPE))
        assertEquals("unknown (9)", orientationName(9))
    }

    @Test fun settingsValues() {
        assertEquals("three buttons", navBarModeName(0))
        assertEquals("gestures", navBarModeName(2))
        assertEquals("custom schedule", nightModeName(3))
        assertEquals("seamless only", matchContentFrameRateName(1))
        assertEquals("unknown", matchContentFrameRateName(-1))
        assertEquals("force", hdrConversionName(3))
        assertEquals("built in", connectionToSinkName(1))
        assertEquals("digital", videoInputTypeName(1))
    }

    @Test fun aTinyNegativeIsZero() {
        assertEquals("0", trimNumber(-0.001))
        assertEquals("-0.5", trimNumber(-0.5))
    }
}
