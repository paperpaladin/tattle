// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.overlay

import io.github.paperpaladin.tattle.monitor.ZoneTemp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OverlayLogicTest {
    @Test fun stepsAreClamped() {
        assertEquals(11f, OverlayLogic.textSp(-5), 0f)
        assertEquals(18f, OverlayLogic.textSp(9), 0f)
        assertEquals(0.7f, OverlayLogic.opacity(1), 0f)
        assertEquals(0.4f, OverlayLogic.opacity(-1), 0f)
        assertEquals(1.0f, OverlayLogic.opacity(3), 0f)
    }

    @Test fun positionInsideIsUnchanged() {
        assertEquals(ScreenPoint(100, 200), OverlayLogic.clampPosition(100, 200, 300, 150, 1080, 2400))
    }

    @Test fun positionIsPulledOnScreen() {
        assertEquals(ScreenPoint(0, 0), OverlayLogic.clampPosition(-40, -9, 300, 150, 1080, 2400))
        assertEquals(ScreenPoint(780, 2250), OverlayLogic.clampPosition(5000, 5000, 300, 150, 1080, 2400))
    }

    @Test fun oversizedWindowSitsAtZero() {
        assertEquals(ScreenPoint(0, 0), OverlayLogic.clampPosition(50, 50, 2000, 3000, 1080, 2400))
    }

    @Test fun highestCoreIgnoresUnreadable() {
        assertEquals(2_400_000L, OverlayLogic.highestKhz(listOf(null, 1_800_000, 2_400_000, null)))
        assertNull(OverlayLogic.highestKhz(listOf(null, null)))
        assertNull(OverlayLogic.highestKhz(emptyList()))
    }

    @Test fun hottestZone() {
        val zones = listOf(ZoneTemp("a", 31.0), ZoneTemp("b", 44.5), ZoneTemp("c", 40.0))
        assertEquals("b", OverlayLogic.hottestZone(zones)?.name)
        assertNull(OverlayLogic.hottestZone(emptyList()))
    }
}
