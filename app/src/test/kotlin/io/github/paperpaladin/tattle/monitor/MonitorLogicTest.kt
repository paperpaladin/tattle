// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MonitorLogicTest {
    private val second = 1_000_000_000L

    @Test fun counterDeltaNormal() = assertEquals(50L, MonitorLogic.counterDelta(100, 150))

    @Test fun counterDeltaZero() = assertEquals(0L, MonitorLogic.counterDelta(100, 100))

    @Test fun counterDeltaResetIsNull() = assertNull(MonitorLogic.counterDelta(500, 20))

    @Test fun counterDeltaUnsupportedIsNull() {
        assertNull(MonitorLogic.counterDelta(-1, 20))
        assertNull(MonitorLogic.counterDelta(20, -1))
    }

    @Test fun bytesPerSecondScalesByInterval() {
        assertEquals(1000.0, MonitorLogic.bytesPerSecond(0, 1000, second)!!, 1e-9)
        assertEquals(500.0, MonitorLogic.bytesPerSecond(0, 1000, 2 * second)!!, 1e-9)
        assertNull(MonitorLogic.bytesPerSecond(0, 1000, 0))
        assertNull(MonitorLogic.bytesPerSecond(1000, 0, second))
    }

    @Test fun loadFractionOneCoreBusy() {
        // 100 ticks at 100 Hz in one second is one core fully busy.
        assertEquals(1.0, MonitorLogic.loadFraction(0, 100, 100, second)!!, 1e-9)
        assertEquals(0.25, MonitorLogic.loadFraction(10, 35, 100, second)!!, 1e-9)
        assertEquals(2.0, MonitorLogic.loadFraction(0, 200, 100, second)!!, 1e-9)
    }

    @Test fun loadFractionHandlesBadInput() {
        assertNull(MonitorLogic.loadFraction(0, 100, 0, second))
        assertNull(MonitorLogic.loadFraction(100, 0, 100, second))
        assertNull(MonitorLogic.loadFraction(0, 100, 100, 0))
    }

    @Test fun threadCountFromStatus() {
        assertEquals(42, MonitorLogic.threadCount("Name:\tx\nThreads:\t42\nVmRSS: 1 kB\n"))
        assertNull(MonitorLogic.threadCount("Name:\tx\n"))
        assertNull(MonitorLogic.threadCount("Threads:\tmany\n"))
    }

    @Test fun fractionOf() {
        assertEquals(0.5f, MonitorLogic.fractionOf(500, 1000)!!, 1e-6f)
        assertNull(MonitorLogic.fractionOf(500, null))
        assertNull(MonitorLogic.fractionOf(null, 1000))
        assertNull(MonitorLogic.fractionOf(500, 0))
    }

    @Test fun axisRange() {
        assertNull(MonitorLogic.axisRange(listOf(null, null), true))
        val zero = MonitorLogic.axisRange(listOf(2f, null, 10f), true)!!
        assertEquals(0f, zero.start, 0f)
        assertEquals(10.4f, zero.endInclusive, 1e-4f)
        val free = MonitorLogic.axisRange(listOf(30f, 40f), false)!!
        assertEquals(29.5f, free.start, 1e-4f)
        val flat = MonitorLogic.axisRange(listOf(5f, 5f), false)!!
        assertEquals(4.45f, flat.start, 1e-4f)
        // A series that goes negative (battery current) is never forced to zero.
        assertEquals(-11f, MonitorLogic.axisRange(listOf(-10f, 10f), true)!!.start, 1e-4f)
    }

    @Test
    fun zeroMaxFrequencyIsNotPlausible() {
        assertNull(MonitorLogic.plausibleMax(0))
        assertNull(MonitorLogic.plausibleMax(-5))
        assertEquals(2800000L, MonitorLogic.plausibleMax(2800000))
    }
}
