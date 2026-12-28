// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CpuLogicTest {
    @Test fun cpuLists() {
        assertEquals(listOf(0, 1, 2, 3, 6), CpuLogic.parseCpuList("0-3,6\n"))
        assertEquals(emptyList<Int>(), CpuLogic.parseCpuList(""))
        assertEquals(emptyList<Int>(), CpuLogic.parseCpuList("a-b"))
        assertEquals(emptyList<Int>(), CpuLogic.parseCpuList("3-1"))
        assertEquals("0-3, 6", CpuLogic.formatCpuList(listOf(0, 1, 2, 3, 6)))
        assertEquals("0, 2-3", CpuLogic.formatCpuList(listOf(0, 2, 3)))
    }

    @Test fun clustersGroupedBySharedMaximum() {
        val cores = listOf(
            CpuCore(0, 1_804_800, 0), CpuCore(1, 1_804_800, 0), CpuCore(2, 1_804_800, 0), CpuCore(3, 1_804_800, 0),
            CpuCore(4, 2_419_200, 1), CpuCore(5, 2_419_200, 1), CpuCore(6, 2_419_200, 1),
            CpuCore(7, 2_841_600, 2),
        )
        val groups = CpuLogic.clusters(cores)
        assertEquals(3, groups.size)
        assertEquals("cpu0-3 at 1804.8 MHz maximum", CpuLogic.clusterText(groups[0]))
        assertEquals("cpu7 at 2841.6 MHz maximum", CpuLogic.clusterText(groups[2]))
    }

    @Test fun clustersWithNoIdsUseFrequencyAndUnknownGoesLast() {
        val groups = CpuLogic.clusters(
            listOf(CpuCore(0, 1_000_000, null), CpuCore(1, 2_000_000, null), CpuCore(2, null, null), CpuCore(3, 1_000_000, null)),
        )
        assertEquals(listOf(listOf(0, 3), listOf(1), listOf(2)), groups.map { g -> g.map { it.index } })
        assertEquals("cpu2, maximum frequency unknown", CpuLogic.clusterText(groups[2]))
        assertEquals("cpu0, cpu3 at 1000 MHz maximum", CpuLogic.clusterText(groups[0]))
    }

    @Test fun timeInState() {
        val rows = CpuLogic.parseTimeInState("300000 7500\n576000 0\n1804800 2500\nbroken\n")
        assertEquals(3, rows.size)
        assertEquals(
            listOf("300 MHz: 75.0 s (75.0%)", "1804.8 MHz: 25.0 s (25.0%)", "1 more with no time recorded"),
            CpuLogic.timeInStateLines(rows),
        )
    }

    @Test fun timeInStateAllZero() {
        assertEquals(listOf("1 more with no time recorded"), CpuLogic.timeInStateLines(CpuLogic.parseTimeInState("300000 0")))
    }

    @Test fun cacheSizes() {
        assertEquals(32768L, CpuLogic.cacheBytes("32K\n"))
        assertEquals(2L * 1024 * 1024, CpuLogic.cacheBytes("2M"))
        assertEquals(512L, CpuLogic.cacheBytes("512"))
        assertNull(CpuLogic.cacheBytes("big"))
        assertEquals("32 KiB", CpuLogic.cacheSize(32768))
        assertEquals("2 MiB", CpuLogic.cacheSize(2L * 1024 * 1024))
        assertEquals("1.5 MiB", CpuLogic.cacheSize(1536L * 1024))
        assertEquals("512 B", CpuLogic.cacheSize(512))
    }

    @Test fun selfStat() {
        // The command name holds a space and a bracket on purpose. utime 120, stime 30.
        val line = "4242 (tattle (x)) S 1 4242 0 0 -1 4194560 100 0 0 0 120 30 0 0 20 0 5 0 99"
        assertEquals(150L, CpuLogic.selfCpuTicks(line))
        assertNull(CpuLogic.selfCpuTicks("garbage"))
        assertNull(CpuLogic.selfCpuTicks("1 (a) S 1 2"))
    }

    @Test fun load() {
        // 10 ticks of 100 Hz is 0.1 s of CPU in 0.5 s of wall time: 20 % of one core.
        assertEquals(20.0, CpuLogic.loadPercent(100, 110, 100, 500_000_000)!!, 1e-9)
        assertNull(CpuLogic.loadPercent(0, 1, 0, 1000))
        assertNull(CpuLogic.loadPercent(0, 1, 100, 0))
    }

    @Test fun comparisonAndNativeLines() {
        assertEquals("detected, not listed in /proc/cpuinfo", CpuLogic.flagComparison(true, false))
        assertEquals("not detected, but listed in /proc/cpuinfo", CpuLogic.flagComparison(false, true))
        val m = CpuLogic.parseNative("arch=aarch64\nfeature.asimd=1\nbrand=Intel(R) Core(TM) i7 = x\n")
        assertEquals("1", m["feature.asimd"])
        assertEquals("Intel(R) Core(TM) i7 = x", m["brand"])
    }

    // cpu5 offline: its maximum came from the cpufreq policy, but its cluster id is gone with its topology folder.
    @Test fun offlineCoreStaysInItsCluster() {
        val cores = (0..3).map { CpuCore(it, 1_800_000, 0) } + listOf(4, 6, 7).map { CpuCore(it, 2_800_000, 1) } + CpuCore(5, 2_800_000, null)
        assertEquals(listOf(listOf(0, 1, 2, 3), listOf(4, 5, 6, 7)), CpuLogic.clusters(cores).map { c -> c.map { it.index }.sorted() })
    }
}
