// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ElevatedParsersSystemTest {
    private val first = """
        cpu  1000 0 500 8000 500 0 0 0 0 0
        cpu0 400 0 200 4000 400 0 0 0 0 0
        cpu1 600 0 300 4000 100 0 0 0 0 0
        intr 123456 0 0
    """.trimIndent()
    private val second = """
        cpu  1100 0 600 8100 500 0 0 0 0 0
        cpu0 450 0 250 4050 400 0 0 0 0 0
        cpu1 650 0 350 4050 100 0 0 0 0 0
    """.trimIndent()

    @Test
    fun procStatGivesBusyAndTotalPerLine() {
        val rows = parseProcStat(first)
        assertEquals(listOf("cpu", "cpu0", "cpu1"), rows.map { it.name })
        assertEquals(CpuTicks("cpu", 1500, 10000), rows[0])
    }

    @Test
    fun loadIsBusyOverTotalBetweenTwoReads() {
        val load = cpuLoad(parseProcStat(first), parseProcStat(second))
        assertEquals(2.0 / 3, load["cpu"]!!, 1e-9) // 200 busy of 300
        assertEquals(2.0 / 3, load["cpu0"]!!, 1e-9) // 100 of 150
    }

    @Test
    fun aCounterThatWentBackwardsOrDidNotMoveGivesNoLoad() {
        val load = cpuLoad(parseProcStat(second), parseProcStat(first))
        assertNull(load["cpu"])
        assertNull(cpuLoad(parseProcStat(first), parseProcStat(first))["cpu"])
    }

    @Test
    fun thermalPairsTypeWithTemperatureAndScalesMillidegrees() {
        val zones = parseThermal(
            "zone thermal_zone0 cpu-1-0\ntemp thermal_zone0 42500\nzone thermal_zone1 battery\ntemp thermal_zone1 31.5\n" +
                "zone thermal_zone2 gpu\ntemp thermal_zone2 \n",
        )
        assertEquals(
            listOf(ThermalZone("thermal_zone0", "cpu-1-0", 42.5), ThermalZone("thermal_zone1", "battery", 31.5), ThermalZone("thermal_zone2", "gpu", null)),
            zones,
        )
    }

    @Test
    fun psSkipsTheHeaderAndKeepsNamesWithSpaces() {
        val rows = parsePs("  PID USER  RSS NAME\n    1 root  2048 init\n 1234 u0_a12 90000 com.example app\nbad line\n")
        assertEquals(listOf(ProcessRow(1, "root", 2048, "init"), ProcessRow(1234, "u0_a12", 90000, "com.example app")), rows)
        assertEquals(listOf(1234), topByRss(rows, 1).map { it.pid })
    }

    @Test
    fun catBlocksSplitOnTheMarkerAndErrorsAreRecognised() {
        val text = "== /sys/a/gpuclk\n600000000\n== /sys/a/gpu_model\ncat: /sys/a/gpu_model: No such file or directory\n== /sys/a/list\n1 2\n3 4\n"
        val blocks = parseCatBlocks(text)
        assertEquals(listOf("/sys/a/gpuclk", "/sys/a/gpu_model", "/sys/a/list"), blocks.map { it.first })
        assertEquals("600000000", blocks[0].second)
        assertEquals("1 2\n3 4", blocks[2].second)
        assertEquals(listOf(false, true, false), blocks.map { catFailed(it.second) })
        assertEquals(emptyList<Pair<String, String>>(), parseCatBlocks("stray\n"))
    }

    @Test
    fun firstLinesCountsAllLines() {
        assertEquals("a\nb" to 4, firstLines("a\nb\nc\nd\n", 2))
        assertEquals("" to 0, firstLines("", 5))
    }

    @Test fun thermalTenthsOfADegree() {
        val zones = parseThermal("zone thermal_zone0 mtktscpu\ntemp thermal_zone0 365\nzone thermal_zone1 battery\ntemp thermal_zone1 41500\n")
        assertEquals(listOf(36.5, 41.5), zones.map { it.celsius })
    }

    @Test
    fun thermalPlaceholderIsNotKeptAsTheRawNumber() {
        val zones = parseThermal("zone thermal_zone0 x\ntemp thermal_zone0 -273000\nzone thermal_zone1 y\ntemp thermal_zone1 0\n")
        assertEquals(listOf(null, null), zones.map { it.celsius })
    }
}

class ProcessMemoryUnitTest {
    @org.junit.Test
    fun residentSizeIsInMebibytesBecauseRssIsDividedBy1024() {
        // ps prints RSS in KiB, and the row divides it by 1024, so the label must be MiB.
        val xml = java.io.File("src/main/res/values/strings_elevated.xml").readText()
        org.junit.Assert.assertTrue(xml.contains("%1\$d MiB resident"))
        org.junit.Assert.assertFalse(xml.contains("%1\$d MB resident"))
    }
}
