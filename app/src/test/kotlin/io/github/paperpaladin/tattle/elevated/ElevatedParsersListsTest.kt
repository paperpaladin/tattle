// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ElevatedParsersListsTest {
    @Test
    fun settingsListKeepsMultiLineValues() {
        val rows = parseSettingsList("airplane_mode_on=0\nnote=first\nsecond line\nandroid_id=abc123\nempty=\n")
        assertEquals(
            listOf("airplane_mode_on" to "0", "note" to "first\nsecond line", "android_id" to "abc123", "empty" to ""),
            rows,
        )
    }

    @Test
    fun featureNamesDropVersionsAndDuplicates() {
        val names = parseFeatureNames("feature:android.hardware.wifi\nfeature:reqGlEsVersion=0x30002\nfeature:android.software.webview=1\nfeature:android.hardware.wifi\nnoise\n")
        assertEquals(listOf("android.hardware.wifi", "android.software.webview", "reqGlEsVersion"), names)
    }

    @Test
    fun batteryRowsHaveLevelHealthChargeAndCycles() {
        val text = """
            Current Battery Service state:
              AC powered: false
              status: 3
              health: 2
              level: 87
              Charge counter: 3012345
              Cycle count: 212
        """.trimIndent()
        assertEquals(
            listOf("level" to "87 %", "health" to "2 (good)", "charge counter" to "3012345 µAh", "cycle count" to "212"),
            parseDumpsysBattery(text),
        )
        assertEquals(emptyList<Pair<String, String>>(), parseDumpsysBattery("nothing here"))
    }

    @Test
    fun thermalServiceStatusAndHalTemperaturesOnly() {
        val text = """
            IsStatusOverride: false
            ThermalEventListeners:
            Thermal Status: 1
            Cached temperatures:
                Temperature{mValue=99.0, mType=0, mName=old, mStatus=0}
            HAL Ready: true
            Current temperatures from HAL:
                Temperature{mValue=36.5, mType=0, mName=cpu0, mStatus=0}
                Temperature{mValue=31.2, mType=2, mName=battery, mStatus=1}
            Current cooling devices from HAL:
                CoolingDevice{mValue=0, mType=1, mName=fan}
        """.trimIndent()
        val d = parseDumpsysThermal(text)
        assertEquals("1", d.status)
        assertEquals(listOf(Triple("cpu0", 36.5, 0), Triple("battery", 31.2, 1)), d.temperatures)
    }

    @Test
    fun thermalServiceTabIndentedWithASensorThatHasNoReading() {
        // As Android prints it: tab-indented entries, and NaN for a sensor that reports nothing.
        val text = "Thermal Status: 0\nCurrent temperatures from HAL:\n" +
            "\tTemperature{mValue=NaN, mType=0, mName=cpu0, mStatus=0}\n" +
            "\tTemperature{mValue=1.0E-5, mType=1, mName=gpu, mStatus=0}\n" +
            "\tTemperature{mValue=31.2, mType=2, mName=battery, mStatus=0}\n" +
            "Current cooling devices from HAL:\n"
        assertEquals(listOf(Triple("gpu", 1.0E-5, 0), Triple("battery", 31.2, 0)), parseDumpsysThermal(text).temperatures)
    }

    @Test
    fun cpuInfoLoadAndTopFive() {
        val text = """
            Load: 4.52 / 4.10 / 3.87
            CPU usage from 5301ms to 301ms ago (2026-12-01 10:00:00.000 to 2026-12-01 10:00:05.000):
              23% 1201/system_server: 15% user + 8.1% kernel / faults: 1200 minor
              9.5% 3456/com.example.app: 7% user + 2.5% kernel
              1.2% 12/kworker/0:1: 0% user + 1.2% kernel
            41% TOTAL: 25% user + 14% kernel
        """.trimIndent()
        val fresh = parseDumpsysCpuInfo(" +31% 777/com.example.new: 30% user + 1% kernel\n -5% 778/com.example.gone: 5% user + 0% kernel\n")
        assertEquals(listOf("com.example.new (pid 777): 31 %, 30% user + 1% kernel"), fresh.top)
        val d = parseDumpsysCpuInfo(text, 2)
        assertEquals("4.52 / 4.10 / 3.87", d.load)
        assertEquals(2, d.top.size)
        assertEquals("system_server (pid 1201): 23 %, 15% user + 8.1% kernel / faults: 1200 minor", d.top[0])
    }

    @Test
    fun displayActiveModeIsResolvedWhenListed() {
        val text = "  mActiveModeId=2\n  supportedModes\n    Mode{id=1, width=1080, height=2400, fps=60.0}\n    Mode{id=2, width=1080, height=2400, fps=120.0}\n"
        assertEquals("mode 2, 1080x2400, 120.0 Hz", parseDumpsysDisplayMode(text))
        assertEquals("mActiveModeId=7", parseDumpsysDisplayMode("  mActiveModeId=7\n"))
        assertNull(parseDumpsysDisplayMode("nothing"))
    }

    @Test
    fun bluetoothCodecLineIsFoundOrNull() {
        assertEquals("Current Codec: {codecName:AAC}", parseBluetoothCodec("x\n  Current Codec: {codecName:AAC}\ny"))
        assertNull(parseBluetoothCodec("Bluetooth Status\n  enabled: true"))
    }

    @Test
    fun meminfoTotalsAreTheFourRamLines() {
        val text = "Total PSS by process:\n  Total RAM: 7,800,000K (status normal)\n Free RAM: 2,000,000K\n Used RAM: 5,000,000K\n Lost RAM: 10K\n"
        assertEquals(4, parseMeminfoTotals(text).size)
        assertEquals("Total RAM: 7,800,000K (status normal)", parseMeminfoTotals(text)[0])
    }
}
