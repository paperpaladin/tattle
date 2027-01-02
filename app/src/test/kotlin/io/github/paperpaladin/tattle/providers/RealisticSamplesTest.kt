// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Input shaped like what real phones print, for the parsers the sections depend on. */
class RealisticSamplesTest {

    private fun cores(text: String) = CpuInfoParser.parse(text).processors

    @Test fun pixelTensorCpuinfoWithoutHardwareLine() {
        val text = buildString {
            val parts = listOf(0xd05, 0xd05, 0xd05, 0xd05, 0xd0b, 0xd0b, 0xd44, 0xd44)
            parts.forEachIndexed { i, p ->
                append("processor\t: $i\nBogoMIPS\t: 50.00\nFeatures\t: fp asimd evtstrm aes pmull sha1 sha2 crc32 atomics fphp asimdhp cpuid asimdrdm lrcpc dcpop asimddp\n")
                append("CPU implementer\t: 0x41\nCPU architecture: 8\nCPU variant\t: 0x${if (p == 0xd05) 2 else 1}\nCPU part\t: 0x${p.toString(16)}\nCPU revision\t: 0\n\n")
            }
        }
        val info = CpuInfoParser.parse(text)
        assertEquals(8, info.processors.size)
        assertNull(info.hardware)
        assertEquals("Cortex-A55", CpuCoreNames.describe(info.processors[0].implementer!!, info.processors[0].part!!))
        assertEquals("Cortex-X1", CpuCoreNames.describe(info.processors[7].implementer!!, info.processors[7].part!!))
    }

    @Test fun recentArmCores() {
        assertEquals("Cortex-X3", CpuCoreNames.describe(0x41, 0xd4e))
        assertEquals("Cortex-A715", CpuCoreNames.describe(0x41, 0xd4d))
        assertEquals("Cortex-A510", CpuCoreNames.describe(0x41, 0xd46))
        assertEquals("Cortex-X4", CpuCoreNames.describe(0x41, 0xd82))
        assertEquals("Cortex-A720", CpuCoreNames.describe(0x41, 0xd81))
        assertEquals("Cortex-A520", CpuCoreNames.describe(0x41, 0xd80))
    }

    @Test fun armv7WithModelLineAndHardware() {
        val text = "Processor\t: ARMv7 Processor rev 4 (v7l)\nprocessor\t: 0\nBogoMIPS\t: 38.40\nFeatures\t: swp half thumb fastmult vfp edsp neon vfpv3 tls vfpv4 idiva idivt\n" +
            "CPU implementer\t: 0x41\nCPU architecture: 7\nCPU variant\t: 0x0\nCPU part\t: 0xc07\nCPU revision\t: 4\n\n" +
            "processor\t: 1\nBogoMIPS\t: 38.40\nCPU implementer\t: 0x41\nCPU part\t: 0xc07\n\n" +
            "Hardware\t: Qualcomm Technologies, Inc MSM8226\nRevision\t: 000c\nSerial\t\t: 0000000000000000\n"
        val info = CpuInfoParser.parse(text)
        assertEquals(2, info.processors.size)
        assertEquals("Qualcomm Technologies, Inc MSM8226", info.hardware)
        assertEquals(0xc07, info.processors[1].part)
    }

    @Test fun exynosAndKryoCores() {
        assertEquals("Samsung Exynos M4", CpuCoreNames.describe(0x53, 0x003))
        assertEquals("Qualcomm Kryo 4xx Silver (Cortex-A55 based)", CpuCoreNames.describe(0x51, 0x805))
    }

    @Test fun threeClusterLayoutWithOfflineCore() {
        // Tensor G3 style 4 + 4 + 1, cpu5 offline and unreadable.
        val list = listOf(
            CpuCore(0, 1_700_000, 0), CpuCore(1, 1_700_000, 0), CpuCore(2, 1_700_000, 0), CpuCore(3, 1_700_000, 0),
            CpuCore(4, 2_150_000, 0), CpuCore(5, null, null), CpuCore(6, 2_150_000, 0), CpuCore(7, 2_150_000, 0),
            CpuCore(8, 2_914_000, 0),
        )
        val texts = CpuLogic.clusters(list).map(CpuLogic::clusterText)
        assertEquals(listOf("cpu0-3 at 1700 MHz maximum", "cpu4, cpu6-7 at 2150 MHz maximum", "cpu8 at 2914 MHz maximum", "cpu5, maximum frequency unknown"), texts)
    }

    @Test fun thermalValuesAsVendorsPrintThem() {
        assertEquals(42.0, BatteryLogic.thermalZoneCelsius("42000\n")!!, 1e-9)
        assertEquals(-5.0, BatteryLogic.thermalZoneCelsius("-5000")!!, 1e-9)
        assertEquals(36.0, BatteryLogic.thermalZoneCelsius("36")!!, 1e-9)
        assertEquals(30.5, BatteryLogic.thermalZoneCelsius("305")!!, 1e-9)
        assertEquals(37.5, BatteryLogic.thermalZoneCelsius("37500")!!, 1e-9)
        for (bad in listOf("0", "-273000", "2147483647", "", "N/A")) assertNull(bad, BatteryLogic.thermalZoneCelsius(bad))
    }

    @Test fun currentAsPixelAndSamsungReportIt() {
        val un = BatteryLogic.UnitChoice.AUTO
        val sg = BatteryLogic.SignChoice.AUTO
        assertEquals(-450.0, BatteryLogic.milliamps(-450_000, 3, un, sg), 1e-9)
        assertEquals(2100.0, BatteryLogic.milliamps(2_100_000, 2, un, sg), 1e-9)
        assertEquals(-450.0, BatteryLogic.milliamps(-450, 3, un, sg), 1e-9)
        assertEquals(-450.0, BatteryLogic.milliamps(450, 3, un, sg), 1e-9)
        assertEquals(1500.0, BatteryLogic.milliamps(1500, 2, un, sg), 1e-9)
    }

    @Test fun meminfoWithoutMemAvailableAndWithZram() {
        val text = "MemTotal:        3845256 kB\nMemFree:          112340 kB\nBuffers:           10240 kB\nCached:           901234 kB\n" +
            "SwapTotal:       2097148 kB\nSwapFree:        1500000 kB\nActive(anon):     812340 kB\nHugePages_Total:       0\n"
        val e = MemoryLogic.parseMeminfo(text).associateBy { it.name }
        assertEquals(3845256L * 1024, e["MemTotal"]!!.value)
        assertNull(e["MemAvailable"])
        assertEquals(0L, e["HugePages_Total"]!!.value)
        val swaps = MemoryLogic.parseSwaps("Filename\t\t\t\tType\t\tSize\tUsed\tPriority\n/dev/block/zram0                        partition\t2097148\t597148\t-2\n")
        assertEquals(1, swaps.size)
        assertEquals(2097148L * 1024, swaps[0].sizeBytes)
        assertEquals(-2, swaps[0].priority)
    }

    @Test fun getpropWithEmptyAndSpacedValues() {
        val props = parseGetprop("[ro.soc.model]: [SM8550]\n[ro.board.platform]: [kalama]\n[ro.product.model]: [SM-S918B]\n[persist.x]: []\n[ro.build.description]: [a b c]\n")
        assertEquals("kalama", props["ro.board.platform"])
        assertEquals("", props["persist.x"])
        assertEquals("a b c", props["ro.build.description"])
    }

    @Test fun timeInStateAsKernelPrintsIt() {
        val rows = CpuLogic.parseTimeInState("300000 123456\n576000 0\n1804800 7890\n")
        assertEquals(3, rows.size)
        assertEquals(listOf("300 MHz: 1234.6 s (99.4%)", "1804.8 MHz: 78.9 s (0.6%)", "1 more with no time recorded").size, CpuLogic.timeInStateLines(rows).size)
    }
}
