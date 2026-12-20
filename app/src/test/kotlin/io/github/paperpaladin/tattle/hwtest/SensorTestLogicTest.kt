// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorTestLogicTest {
    @Test
    fun proximityNearIsBelowMaxRange() {
        assertTrue(proximityIsNear(0f, 5f))
        assertFalse(proximityIsNear(5f, 5f))
    }

    @Test
    fun luxFactorHandlesDarkness() {
        assertEquals(1.0, luxFactor(0f, 0f), 1e-9)
        assertTrue(luxFactor(0f, 9f) >= LIGHT_FACTOR)
        assertTrue(luxFactor(20f, 100f) < LIGHT_FACTOR)
        assertTrue(luxFactor(20f, 300f) >= LIGHT_FACTOR)
    }

    @Test
    fun accelerometerRestWindow() {
        assertTrue(accelerometerAtRest(0f, 0f, 9.81f))
        assertTrue(accelerometerAtRest(0.5f, 0.2f, 9.7f))
        assertFalse(accelerometerAtRest(0f, 0f, 10.5f))
        assertFalse(accelerometerAtRest(0f, 0f, 0f))
    }

    @Test
    fun gyroscopeRestLimit() {
        assertTrue(gyroscopeAtRest(0.01f, -0.02f, 0.01f))
        assertFalse(gyroscopeAtRest(0.2f, 0f, 0f))
    }

    @Test
    fun holdTimerResetsOnABreak() {
        val t = HoldTimer()
        assertEquals(0L, t.update(100, true))
        assertEquals(400L, t.update(500, true))
        assertEquals(0L, t.update(600, false))
        assertEquals(0L, t.update(700, true))
        assertEquals(300L, t.update(1000, true))
    }
}
