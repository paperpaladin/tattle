// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TestModelTest {
    private val labels = ReportLabels(
        title = "Hardware tests",
        counts = { p, f, s, n -> "Passed $p, failed $f, skipped $s, not run $n" },
        testName = { it.name },
        resultName = { it.name },
        line = { name, result, note -> if (note == null) "$name: $result" else "$name: $result ($note)" },
    )

    @Test
    fun emptyReportCountsEverythingAsNotRun() {
        val lines = hardwareTestReport(emptyMap(), emptyMap(), labels).lines()
        assertEquals("Hardware tests", lines[0])
        assertEquals("Passed 0, failed 0, skipped 0, not run ${TestId.entries.size}", lines[1])
        assertEquals("", lines[2])
        assertEquals(3 + TestId.entries.size, lines.size)
    }

    @Test
    fun countsAndNotes() {
        val results = mapOf(
            TestId.TOUCH_MULTI to TestResult.PASS,
            TestId.GNSS_FIRST_FIX to TestResult.PASS,
            TestId.TORCH to TestResult.FAIL,
            TestId.IR_EMIT to TestResult.SKIP,
        )
        val notes = mapOf(TestId.TOUCH_MULTI to "10 touch points", TestId.TORCH to "  ")
        val lines = hardwareTestReport(results, notes, labels).lines()
        assertEquals("Passed 2, failed 1, skipped 1, not run ${TestId.entries.size - 4}", lines[1])
        assertTrue("TOUCH_MULTI: PASS (10 touch points)" in lines)
        assertTrue("TORCH: FAIL" in lines)
    }

    @Test
    fun linesFollowTheFixedOrderNotTheMapOrder() {
        val results = linkedMapOf(TestId.IR_EMIT to TestResult.PASS, TestId.DISPLAY_COLOURS to TestResult.PASS)
        val names = hardwareTestReport(results, emptyMap(), labels).lines().drop(3).map { it.substringBefore(':') }
        assertEquals(TestId.entries.map { it.name }, names)
    }
}
