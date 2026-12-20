// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

enum class TestResult { NOT_RUN, PASS, FAIL, SKIP }

/** Every test, in the order the list shows them and "Run all in order" runs them. */
enum class TestId {
    DISPLAY_COLOURS, DISPLAY_GRADIENTS, DISPLAY_DEAD_PIXELS, DISPLAY_BURN_IN,
    TOUCH_MULTI, TOUCH_GRID, TOUCH_EDGES,
    BUTTONS,
    AUDIO_SPEAKERS, AUDIO_EARPIECE, AUDIO_MICROPHONES,
    VIBRATION, TORCH, CAMERAS,
    SENSOR_PROXIMITY, SENSOR_LIGHT, SENSOR_COMPASS, SENSOR_ACCELEROMETER, SENSOR_GYROSCOPE,
    GNSS_FIRST_FIX, BIOMETRIC, CHARGING,
    HEADPHONE_JACK, USB_OTG, NFC_TAG, BLUETOOTH_SCAN, WIFI_SCAN, IR_EMIT,
}

/** The words a report is written in, supplied by the caller so this file needs no Android resources. */
class ReportLabels(
    val title: String,
    val counts: (pass: Int, fail: Int, skip: Int, notRun: Int) -> String,
    val testName: (TestId) -> String,
    val resultName: (TestResult) -> String,
    /** One line: name, result, and the note when there is one. */
    val line: (name: String, result: String, note: String?) -> String,
)

/** Plain text: a title, the counts, then one line per test in [TestId] order, whatever order they were run in. */
fun hardwareTestReport(results: Map<TestId, TestResult>, notes: Map<TestId, String>, labels: ReportLabels): String {
    val all = TestId.entries.associateWith { results[it] ?: TestResult.NOT_RUN }
    fun count(r: TestResult) = all.values.count { it == r }
    return buildString {
        appendLine(labels.title)
        appendLine(labels.counts(count(TestResult.PASS), count(TestResult.FAIL), count(TestResult.SKIP), count(TestResult.NOT_RUN)))
        appendLine()
        for ((id, result) in all) {
            appendLine(labels.line(labels.testName(id), labels.resultName(result), notes[id]?.takeIf { it.isNotBlank() }))
        }
    }.trimEnd()
}
