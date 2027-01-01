// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownWriterTest {
    @Test
    fun hasTitleMetaAndOneHeadingPerSection() {
        val md = writeMarkdown(sampleSections(), testMeta, testLabels)
        assertTrue(md.startsWith("# Tattle device report\n"))
        assertTrue(md.contains("- Device: Pixel 9\n"))
        assertTrue(md.contains("- Redaction: Identifiers redacted\n"))
        assertEquals(listOf("## Device", "## Identifiers"), md.lines().filter { it.startsWith("## ") })
    }

    @Test
    fun numbersStayAsciiInArabicLocale() {
        val saved = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG"))
            val md = writeMarkdown(sampleSections(), testMeta, testLabels)
            assertTrue(md.contains("Needs Android API 33 or later"))
        } finally {
            java.util.Locale.setDefault(saved)
        }
    }

    @Test
    fun rowsShowValueStatesAndAccess() {
        val md = writeMarkdown(sampleSections(), testMeta, testLabels)
        assertTrue(md.contains("| Model | Pixel 9 | No permission |"))
        assertTrue(md.contains("| Memory | 11.2 GiB | No permission |"))
        assertTrue(md.contains("| Refused | Blocked: java.lang.SecurityException: no | Normal permission: android.permission.FOO |"))
        assertTrue(md.contains("| Newer | Needs Android API 33 or later | Special access: Usage access |"))
    }

    @Test
    fun pipesAndNewlinesAreEscaped() {
        val s = Section("device", "Device", listOf(Field("a", "A|B", FieldValue.Ok("x|y\nz\r\nw"), "src")))
        val md = writeMarkdown(listOf(s), testMeta, testLabels)
        assertTrue(md.contains("| A\\|B | x\\|y<br>z<br>w | No permission |"))
        // Every table row has exactly the four unescaped pipes of three columns.
        for (row in md.lines().filter { it.startsWith("| A") }) assertEquals(4, row.replace("\\|", "").count { it == '|' })
    }

    @Test fun phoneTextCannotBreakTheTableOrBecomeHtml() {
        // A Bluetooth name ending in a backslash would otherwise cancel the pipe escape and split the row.
        assertEquals("a\\\\\\|b", cell("a\\|b"))
        assertEquals("&lt;img src=x onerror=alert(1)&gt;", cell("<img src=x onerror=alert(1)>"))
        assertEquals("R&amp;D<br>lab", cell("R&D\nlab"))
        assertEquals("&lt;b&gt; x", line("<b>\nx"))
    }
}
