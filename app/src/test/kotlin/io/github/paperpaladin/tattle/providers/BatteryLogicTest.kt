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

    @Test fun scaleGuessedFromMagnitude() {
        assertEquals(MICROAMPS, BatteryLogic.guessScale(-450_000))
        assertEquals(MICROAMPS, BatteryLogic.guessScale(20_000))
        assertEquals(MILLIAMPS, BatteryLogic.guessScale(-450))
        assertEquals(MILLIAMPS, BatteryLogic.guessScale(3_000))
        assertEquals(MILLIAMPS, BatteryLogic.guessScale(0))
        assertEquals(MICROAMPS, BatteryLogic.guessScale(Int.MIN_VALUE))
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
}
