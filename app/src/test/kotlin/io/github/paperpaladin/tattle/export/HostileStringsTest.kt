// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostileStringsTest {
    private val nasty = listOf(
        "</td><script>x</script>", "a|b\nc", "q\"uote\\back\\", "\u0000\u0001\u001f", "x\u2028y\u2029z", "lone\uD800high", "lone\uDC00low",
        "`code`|`", "\" onmouseover=\"x", "'><img src=x onerror=y>",
    )

    private fun sections(text: String) = listOf(
        Section(text, text, listOf(Field("f.$text", text, FieldValue.Ok(text, text), text))),
    )

    private fun meta(text: String) = testMeta.copy(deviceModel = text, androidRelease = text, appVersionName = text)

    @Test
    fun jsonStaysValidAndKeepsTheText() {
        for (t in nasty) {
            val out = renderExport(sections(t), RedactionLevel.FULL, true, ExportFormat.JSON, meta(t), testLabels)
            val root = Json.parseToJsonElement(out).jsonObject
            assertEquals(t, root["deviceModel"]!!.jsonPrimitive.content)
            val f = root["sections"]!!.jsonArray[0].jsonObject["fields"]!!.jsonArray[0].jsonObject
            assertEquals(t, f["text"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun markdownKeepsEveryRowOnOneLineWithThreeCells() {
        for (t in nasty) {
            val out = renderExport(sections(t), RedactionLevel.FULL, true, ExportFormat.MARKDOWN, meta(t), testLabels)
            val row = out.lines().filter { it.startsWith("| ") && !it.startsWith("| Label") && !it.startsWith("| ---") }.also { assertEquals(t + out, 1, it.size) }.single()
            // Unescaped pipes: the cell separators only.
            assertEquals(t, 4, Regex("(?<!\\\\)\\|").findAll(row.replace("\\\\", "")).count())
            assertFalse(t, out.contains("<script"))
            assertFalse(t, Regex("(?<!\\\\)`").containsMatchIn(out))
        }
    }

    @Test
    fun htmlNeverCarriesARawTagOrBreaksOutOfAnAttribute() {
        for (t in nasty) {
            val out = renderExport(sections(t), RedactionLevel.FULL, true, ExportFormat.HTML, meta(t), testLabels)
            assertFalse(t, out.contains("<script>x"))
            assertFalse(t, out.contains("<img"))
            for (m in Regex("data-t=\"([^\"]*)\"").findAll(out)) assertFalse(t, m.groupValues[1].contains('<'))
            assertEquals(t, 1, Regex("<script>").findAll(out).count())
            assertTrue(t, out.contains("onmouseover") == t.contains("onmouseover"))
            assertFalse(t, out.contains("\" onmouseover=\""))
        }
    }
}
