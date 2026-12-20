// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetLogicTest {
    private val all = WidgetValue.entries

    @Test fun selectionIsCappedAtFour() {
        assertEquals(all.take(4), WidgetLogic.clampSelection(all))
    }

    @Test fun selectionDropsRepeats() {
        assertEquals(listOf(WidgetValue.UPTIME), WidgetLogic.clampSelection(listOf(WidgetValue.UPTIME, WidgetValue.UPTIME)))
    }

    @Test fun fifthToggleIsIgnored() {
        val four = all.take(4)
        assertEquals(four, WidgetLogic.toggle(four, all[4], true))
        assertEquals(four.drop(1), WidgetLogic.toggle(four, four[0], false))
    }

    @Test fun encodeDecodeRoundTrips() {
        val picked = listOf(WidgetValue.REFRESH_RATE, WidgetValue.BATTERY_LEVEL)
        assertEquals(picked, WidgetLogic.decode(WidgetLogic.encode(picked)))
    }

    @Test fun decodeIgnoresUnknownKeysAndNull() {
        assertEquals(listOf(WidgetValue.UPTIME), WidgetLogic.decode("gone, uptime ,"))
        assertEquals(emptyList<WidgetValue>(), WidgetLogic.decode(null))
        assertEquals(emptyList<WidgetValue>(), WidgetLogic.decode(""))
    }

    @Test fun decodeCapsAtFour() {
        assertEquals(4, WidgetLogic.decode(WidgetLogic.encode(all)).size)
    }

    @Test fun simpleFormats() {
        assertEquals("87%", WidgetLogic.percent(86.6))
        assertEquals("31.5 °C", WidgetLogic.celsius(31.45))
        assertEquals("+3.2 W", WidgetLogic.watts(3.21))
        assertEquals("-1.4 W", WidgetLogic.watts(-1.41))
        assertEquals("120 Hz", WidgetLogic.hertz(119.99f))
        assertEquals("2803 MHz", WidgetLogic.mhz(2_803_200))
    }

    @Test fun unknownIsNull() {
        assertNull(WidgetLogic.percent(null))
        assertNull(WidgetLogic.celsius(null))
        assertNull(WidgetLogic.watts(null))
        assertNull(WidgetLogic.hertz(null))
        assertNull(WidgetLogic.mhz(null))
        assertNull(WidgetLogic.uptime(null))
    }

    @Test fun bytesPicksAUnit() {
        assertEquals("512 B", WidgetLogic.bytes(512, true))
        assertEquals("1.0 KiB", WidgetLogic.bytes(1024, true))
        assertEquals("1.5 GB", WidgetLogic.bytes(1_500_000_000, false))
        assertNull(WidgetLogic.bytes(-1, false))
    }

    @Test fun partOfWhole() {
        assertEquals("1.0 GiB / 4.0 GiB", WidgetLogic.partOfWhole(1L shl 30, 4L shl 30, true))
        assertNull(WidgetLogic.partOfWhole(5, 4, true))
        assertNull(WidgetLogic.partOfWhole(1, 0, true))
        assertNull(WidgetLogic.partOfWhole(null, 4, true))
    }

    @Test fun tilesNeedRoomForEveryRow() {
        // Two values are one row of tiles, three or four are two rows.
        assertEquals(true, WidgetLogic.tilesFit(2, 250f, 56f))
        assertEquals(false, WidgetLogic.tilesFit(3, 250f, 91f))
        assertEquals(true, WidgetLogic.tilesFit(4, 250f, 120f))
        assertEquals(false, WidgetLogic.tilesFit(2, 200f, 200f))
    }

    @Test fun fraction() {
        assertEquals(0.25f, WidgetLogic.fraction(1, 4))
        assertEquals(1f, WidgetLogic.fraction(4, 4))
        assertNull(WidgetLogic.fraction(5, 4))
        assertNull(WidgetLogic.fraction(1, 0))
        assertNull(WidgetLogic.fraction(null, 4))
    }

    @Test fun uptimeUnits() {
        assertEquals("0 min", WidgetLogic.uptime(30_000))
        assertEquals("7 min", WidgetLogic.uptime(7 * 60_000L))
        assertEquals("5 h 12 min", WidgetLogic.uptime((5 * 60 + 12) * 60_000L))
        assertEquals("2 d 3 h", WidgetLogic.uptime(((2 * 24 + 3) * 60 + 40) * 60_000L))
        assertNull(WidgetLogic.uptime(-1))
    }

    @Test fun batteryStates() {
        assertEquals(BatteryState.CHARGING, WidgetLogic.batteryState(2))
        assertEquals(BatteryState.DISCHARGING, WidgetLogic.batteryState(3))
        assertEquals(BatteryState.NOT_CHARGING, WidgetLogic.batteryState(4))
        assertEquals(BatteryState.FULL, WidgetLogic.batteryState(5))
        assertEquals(BatteryState.UNKNOWN, WidgetLogic.batteryState(1))
        assertEquals(BatteryState.UNKNOWN, WidgetLogic.batteryState(-1))
    }

    @Test fun networkKindOrder() {
        assertEquals(NetworkKind.NONE, WidgetLogic.networkKind(true, false, false, false, false, false))
        assertEquals(NetworkKind.VPN, WidgetLogic.networkKind(true, false, false, false, true, true))
        assertEquals(NetworkKind.WIFI, WidgetLogic.networkKind(true, true, false, false, false, true))
        assertEquals(NetworkKind.MOBILE, WidgetLogic.networkKind(false, true, false, false, false, true))
        assertEquals(NetworkKind.OTHER, WidgetLogic.networkKind(false, false, false, false, false, true))
    }
}
