// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class SensorLogicTest {
    @Test fun typeNames() {
        assertEquals("Accelerometer", SensorLogic.typeName(1))
        assertEquals("Heading", SensorLogic.typeName(42))
        assertEquals("Vendor type 65540 (private base + 4)", SensorLogic.typeName(65540))
        assertEquals("Unknown type 99", SensorLogic.typeName(99))
    }

    @Test fun reportingModes() {
        assertEquals("Continuous", SensorLogic.reportingModeName(0))
        assertEquals("One-shot", SensorLogic.reportingModeName(2))
        assertEquals("Unknown (9)", SensorLogic.reportingModeName(9))
    }

    @Test fun sharedUnitGoesToTheUnitSlot() {
        val (text, unit) = SensorLogic.formatValues(1, floatArrayOf(0.5f, -9.80665f, 0f))
        assertEquals("x 0.5, y -9.807, z 0", text)
        assertEquals("m/s²", unit)
    }

    @Test fun mixedUnitsStayInTheText() {
        val (text, unit) = SensorLogic.formatValues(11, floatArrayOf(0f, 0f, 0.5f, 0.8f, 0.1f))
        assertEquals("x*sin 0, y*sin 0, z*sin 0.5, cos 0.8, accuracy 0.1 rad", text)
        assertNull(unit)
        assertEquals("µT", SensorLogic.formatValues(14, FloatArray(6)).second)
    }

    @Test fun vendorTypeIsShownRaw() {
        val (text, unit) = SensorLogic.formatValues(65540, floatArrayOf(1f, 2.5f))
        assertEquals("1, 2.5", text)
        assertNull(unit)
    }

    @Test fun extraValuesAreNotLost() {
        val (text, _) = SensorLogic.formatValues(5, floatArrayOf(120f, 7f))
        assertEquals("illuminance 120, +1 more: 7", text)
    }

    @Test fun measuredRate() {
        assertEquals(200.0, SensorLogic.measuredHz(5, 0, 20_000_000)!!, 1e-9)
        assertNull(SensorLogic.measuredHz(1, 0, 0))
        assertNull(SensorLogic.measuredHz(3, 5, 5))
        assertEquals(400.0, SensorLogic.maxHz(2500)!!, 1e-9)
        assertNull(SensorLogic.maxHz(0))
        assertNull(SensorLogic.maxHz(-1))
    }

    @Test fun headingFromAccelAndMagnet() {
        val flat = floatArrayOf(0f, 0f, 9.81f)
        assertEquals(0.0, SensorLogic.headingFromAccelMagnet(flat, floatArrayOf(0f, 20f, -40f))!!, 1e-6)
        assertEquals(90.0, SensorLogic.headingFromAccelMagnet(flat, floatArrayOf(-20f, 0f, -40f))!!, 1e-6)
        assertEquals(180.0, SensorLogic.headingFromAccelMagnet(flat, floatArrayOf(0f, -20f, -40f))!!, 1e-6)
        // Field parallel to gravity, and free fall: no heading.
        assertNull(SensorLogic.headingFromAccelMagnet(flat, floatArrayOf(0f, 0f, -40f)))
        assertNull(SensorLogic.headingFromAccelMagnet(floatArrayOf(0f, 0f, 0f), floatArrayOf(0f, 20f, -40f)))
    }

    @Test fun headingFromRotationVector() {
        assertEquals(0.0, SensorLogic.headingFromRotationVector(floatArrayOf(0f, 0f, 0f, 1f))!!, 1e-6)
        // Turning the device 90 degrees anticlockwise about z points it west: 270.
        val half = Math.toRadians(45.0)
        val v = floatArrayOf(0f, 0f, sin(half).toFloat(), cos(half).toFloat())
        assertEquals(270.0, SensorLogic.headingFromRotationVector(v)!!, 1e-4)
        // Without the w component it is rebuilt from x, y and z.
        assertEquals(270.0, SensorLogic.headingFromRotationVector(v.copyOf(3))!!, 1e-3)
        assertNull(SensorLogic.headingFromRotationVector(floatArrayOf(0f, 0f)))
    }

    @Test fun altitude() {
        assertEquals(0.0, SensorLogic.altitudeMetres(1013.25), 1e-9)
        assertEquals(988.6, SensorLogic.altitudeMetres(900.0), 3.0)
        assertTrue(SensorLogic.altitudeMetres(1030.0) < 0)
    }

    @Test fun rateCap() {
        assertTrue(SensorLogic.rateCapApplies(37, 36, false))
        assertFalse(SensorLogic.rateCapApplies(37, 36, true))
        assertFalse(SensorLogic.rateCapApplies(30, 36, false))
        assertFalse(SensorLogic.rateCapApplies(37, 30, false))
    }

    @Test fun layoutKnownForStandardTypes() {
        for (t in (1..21) + listOf(29, 30, 31, 34, 35, 36, 38, 39, 40, 41, 42)) {
            assertNotNull("type $t", SensorLogic.layout(t))
        }
        assertNull(SensorLogic.layout(28))
    }

    @Test fun largeValuesKeepTheirDigits() {
        // A light sensor's range of 65535 lx and a step count used to come out as 6.554e+04 and 1.235e+06.
        assertEquals("65535", SensorLogic.number(65535f))
        assertEquals("1234567", SensorLogic.number(1234567f))
        assertEquals("12345.5", SensorLogic.number(12345.5f))
        assertEquals("-20000", SensorLogic.number(-20000f))
        assertEquals("steps", SensorLogic.formatValues(19, floatArrayOf(48213f)).second)
        assertEquals("illuminance 43000", SensorLogic.formatValues(5, floatArrayOf(43000f)).first.replace(" lx", ""))
    }
}
