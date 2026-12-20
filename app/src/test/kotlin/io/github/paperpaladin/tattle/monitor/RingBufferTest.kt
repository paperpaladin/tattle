// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RingBufferTest {
    @Test fun emptyHasEmptySnapshot() {
        assertTrue(RingBuffer<Int>(3).snapshot().isEmpty())
    }

    @Test fun appendKeepsOrder() {
        val b = RingBuffer<Int>(3)
        b.append(1); b.append(2)
        assertEquals(listOf(1, 2), b.snapshot())
        assertEquals(2, b.size)
    }

    @Test fun overflowDropsOldest() {
        val b = RingBuffer<Int>(3)
        (1..4).forEach(b::append)
        assertEquals(listOf(2, 3, 4), b.snapshot())
        (5..9).forEach(b::append)
        assertEquals(listOf(7, 8, 9), b.snapshot())
        assertEquals(3, b.size)
    }

    @Test fun clearEmptiesAndRestartsOrder() {
        val b = RingBuffer<Int>(2)
        (1..3).forEach(b::append)
        b.clear()
        assertTrue(b.snapshot().isEmpty())
        b.append(7); b.append(8); b.append(9)
        assertEquals(listOf(8, 9), b.snapshot())
    }

    @Test fun snapshotIsACopy() {
        val b = RingBuffer<Int>(2)
        b.append(1)
        val before = b.snapshot()
        b.append(2)
        assertEquals(listOf(1), before)
    }
}
