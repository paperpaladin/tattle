// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import io.github.paperpaladin.tattle.providers.BatteryLogic.CurrentScale.MICROAMPS
import io.github.paperpaladin.tattle.providers.BatteryLogic.CurrentScale.MILLIAMPS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryLogicTest {
    private val charging = 2
    private val discharging = 3
    private val full = 5

    @Test fun currentConversion() {
        assertEquals(-450.0, BatteryLogic.currentMilliamps(-450_000, MICROAMPS, false), 0.0)
        assertEquals(450.0, BatteryLogic.currentMilliamps(-450_000, MICROAMPS, true), 0.0)
        assertEquals(-450.0, BatteryLogic.currentMilliamps(-450, MILLIAMPS, false), 0.0)
        assertEquals(450.0, BatteryLogic.currentMilliamps(-450, MILLIAMPS, true), 0.0)
        assertEquals(0.0, BatteryLogic.currentMilliamps(0, MICROAMPS, false), 0.0)
    }

    @Test fun userChoicesOverrideTheGuesses() {
        // 450000 with status discharging (3): guessed as microamperes and inverted, so -450 mA.
        assertEquals(-450.0, BatteryLogic.milliamps(450_000, 3, BatteryLogic.UnitChoice.AUTO, BatteryLogic.SignChoice.AUTO), 1e-9)
        assertEquals(450.0, BatteryLogic.milliamps(450_000, 3, BatteryLogic.UnitChoice.AUTO, BatteryLogic.SignChoice.AS_REPORTED), 1e-9)
        assertEquals(-450_000.0, BatteryLogic.milliamps(450_000, 3, BatteryLogic.UnitChoice.MILLIAMPS, BatteryLogic.SignChoice.INVERTED), 1e-9)
        // 15000 is guessed as milliamperes; the user says it is microamperes.
        assertEquals(15.0, BatteryLogic.milliamps(15_000, 2, BatteryLogic.UnitChoice.MICROAMPS, BatteryLogic.SignChoice.AS_REPORTED), 1e-9)
    }

    @Test fun scaleGuessedFromMagnitude() {
        assertEquals(MICROAMPS, BatteryLogic.guessScale(-450_000, 3))
        assertEquals(MICROAMPS, BatteryLogic.guessScale(20_000, 3))
        assertEquals(MILLIAMPS, BatteryLogic.guessScale(-450, 3))
        assertEquals(MILLIAMPS, BatteryLogic.guessScale(3_000, 3))
        assertEquals(MILLIAMPS, BatteryLogic.guessScale(0, 3))
        assertEquals(MICROAMPS, BatteryLogic.guessScale(Int.MIN_VALUE, 3))
    }

    @Test fun signGuessedFromStatus() {
        assertTrue(BatteryLogic.guessInvert(450_000, discharging))
        assertFalse(BatteryLogic.guessInvert(-450_000, discharging))
        assertTrue(BatteryLogic.guessInvert(-450_000, charging))
        assertFalse(BatteryLogic.guessInvert(450_000, charging))
        assertFalse(BatteryLogic.guessInvert(-10_000, full))
        assertFalse(BatteryLogic.guessInvert(0, discharging))
    }

    @Test fun watts() {
        assertEquals(-1.9, BatteryLogic.watts(-500.0, 3800), 1e-9)
        assertEquals(18.0, BatteryLogic.watts(4000.0, 4500), 1e-9)
    }

    @Test fun estimatedCapacity() {
        assertEquals(4000.0, BatteryLogic.estimatedFullCapacityMah(2_000_000, 50, 100)!!, 1e-9)
        assertEquals(4000.0, BatteryLogic.estimatedFullCapacityMah(1_000_000, 50, 200)!!, 1e-9)
        assertNull(BatteryLogic.estimatedFullCapacityMah(2_000_000, 0, 100))
        assertNull(BatteryLogic.estimatedFullCapacityMah(Int.MIN_VALUE, 50, 100))
        assertNull(BatteryLogic.estimatedFullCapacityMah(2_000_000, 50, 0))
    }

    @Test fun chargeCounterAlreadyInMilliampHoursIsNotReadAsMicro() {
        // 2500 mAh left at 50% of a 5000 mAh battery, counter reported in mAh rather than µAh.
        assertEquals(5000.0, BatteryLogic.estimatedFullCapacityMah(2500, 50, 100)!!, 1e-9)
    }

    @Test fun percent() {
        assertEquals(50.0, BatteryLogic.percent(100, 200)!!, 0.0)
        assertNull(BatteryLogic.percent(-1, 100))
        assertNull(BatteryLogic.percent(50, 0))
    }

    @Test fun temperatureTenths() {
        assertEquals(30.5, BatteryLogic.tenthsToCelsius(305), 0.0)
        assertEquals(-2.5, BatteryLogic.tenthsToCelsius(-25), 0.0)
        assertEquals("30.5", BatteryLogic.oneDecimal(30.5))
        assertEquals("-1.900", BatteryLogic.threeDecimals(-1.9))
    }

    @Test fun pluggedNames() {
        assertEquals("not plugged in (0)", BatteryLogic.pluggedName(0))
        assertEquals("AC (1)", BatteryLogic.pluggedName(1))
        assertEquals("USB (2)", BatteryLogic.pluggedName(2))
        assertEquals("wireless (4)", BatteryLogic.pluggedName(4))
        assertEquals("dock (8)", BatteryLogic.pluggedName(8))
        assertEquals("USB + dock (10)", BatteryLogic.pluggedName(10))
        assertEquals("AC + unknown bits 16 (17)", BatteryLogic.pluggedName(17))
    }

    @Test fun codeNames() {
        assertEquals("charging (2)", BatteryLogic.statusName(2))
        assertEquals("full (5)", BatteryLogic.statusName(5))
        assertEquals("unrecognised (0)", BatteryLogic.statusName(0))
        assertEquals("good (2)", BatteryLogic.healthName(2))
        assertEquals("cold (7)", BatteryLogic.healthName(7))
        assertEquals("unrecognised (8)", BatteryLogic.healthName(8))
        assertEquals("none (0)", BatteryLogic.thermalStatusName(0))
        assertEquals("shutdown (6)", BatteryLogic.thermalStatusName(6))
        assertEquals("unrecognised (-1)", BatteryLogic.thermalStatusName(-1))
        assertEquals("no change (0)", BatteryLogic.locationModeName(0))
        assertEquals("requests throttled when screen off (4)", BatteryLogic.locationModeName(4))
        assertEquals("unsupported (-1)", BatteryLogic.capacityLevelName(-1))
        assertEquals("full (5)", BatteryLogic.capacityLevelName(5))
        assertEquals("default (1)", BatteryLogic.chargingPolicyName(1))
        assertEquals("unrecognised (0)", BatteryLogic.chargingPolicyName(0))
    }

    @Test fun thermalZones() {
        assertEquals(12, BatteryLogic.thermalZoneIndex("thermal_zone12"))
        assertNull(BatteryLogic.thermalZoneIndex("cooling_device3"))
        assertNull(BatteryLogic.thermalZoneIndex("thermal_zone"))
        assertEquals(35.0, BatteryLogic.thermalZoneCelsius("35000\n")!!, 0.0)
        assertEquals(-5.5, BatteryLogic.thermalZoneCelsius("-5500")!!, 0.0)
        assertEquals(35.0, BatteryLogic.thermalZoneCelsius("35")!!, 0.0)
        assertEquals(31.2, BatteryLogic.thermalZoneCelsius("312")!!, 1e-9)
        assertEquals(-20.0, BatteryLogic.thermalZoneCelsius("-200")!!, 1e-9)
        assertNull(BatteryLogic.thermalZoneCelsius("n/a"))
    }

    @Test fun unsupportedPropertyIsMinValueFromAndroid9AndZeroBefore() {
        assertEquals(null, BatteryLogic.intProperty(Int.MIN_VALUE, 28))
        assertEquals(0, BatteryLogic.intProperty(0, 28))
        assertEquals(null, BatteryLogic.intProperty(0, 27))
        assertEquals(-350_000, BatteryLogic.intProperty(-350_000, 26))
    }

    @Test fun aSmallReadingWhileFullOrHoldingChargeIsMicroamps() {
        // A Pixel 7a plugged in at its 80% limit: about 14 mA, reported as 14000 µA.
        assertEquals(MICROAMPS, BatteryLogic.guessScale(14_000, 4))
        assertEquals(MICROAMPS, BatteryLogic.guessScale(-3_000, 5))
        assertEquals(MILLIAMPS, BatteryLogic.guessScale(3_000, 2))
        val watts = BatteryLogic.watts(BatteryLogic.milliamps(14_000, 4, BatteryLogic.UnitChoice.AUTO, BatteryLogic.SignChoice.AUTO), 4_100)
        assertTrue("was $watts W", kotlin.math.abs(watts) < 0.1)
    }

    @Test fun thermalZonePlaceholdersAreNotTemperatures() {
        // A sensor with no reading: 0, the -273 degree filler, and the largest and smallest 32-bit integers.
        for (raw in listOf("0", "-273000", "-273150", "2147483647", "-2147483648")) assertNull(raw, BatteryLogic.thermalZoneCelsius(raw))
        // Real readings next to them still convert: millidegrees, tenths, whole degrees, and sub-zero outdoors.
        assertEquals(-12.5, BatteryLogic.thermalZoneCelsius("-12500")!!, 1e-9)
        assertEquals(1.0, BatteryLogic.thermalZoneCelsius("1000")!!, 1e-9)
        assertEquals(98.0, BatteryLogic.thermalZoneCelsius("98000\r\n")!!, 1e-9)
    }

    @Test fun percentAboveOneHundredIsNotShown() {
        assertNull(BatteryLogic.percent(255, 100))
        assertEquals(100.0, BatteryLogic.percent(100, 100)!!, 0.0)
        assertEquals(0.0, BatteryLogic.percent(0, 100)!!, 0.0)
        assertEquals(50.0, BatteryLogic.percent(500, 1000)!!, 0.0)
    }

    @Test fun voltageInMicrovoltsIsReducedToMillivolts() {
        assertEquals(4350, BatteryLogic.millivolts(4350))
        assertEquals(4350, BatteryLogic.millivolts(4350000))
        assertEquals(-1, BatteryLogic.millivolts(-1))
        // The power figure is then the right size for a phone, not thousands of watts.
        assertEquals(-6.525, BatteryLogic.watts(-1500.0, BatteryLogic.millivolts(4350000)), 1e-9)
    }

    @Test
    fun healthOverHundredSaysSo() {
        assertEquals("%", BatteryLogic.healthUnit(100.0))
        assertEquals("% (over design capacity)", BatteryLogic.healthUnit(103.2))
    }
}
