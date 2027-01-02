// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportIoTest {
    @Test
    fun fileNameIsSanitised() {
        assertEquals("tattle-pixel-9-pro-2026-12-20.json", exportFileName("Pixel 9 Pro", "2026-12-20T10:00:00Z", ExportFormat.JSON))
        assertEquals("tattle-sm-g991b-x-2026-12-20.html", exportFileName("SM-G991B/../x", "2026-12-20T10:00:00Z", ExportFormat.HTML))
        assertEquals("tattle-device-2026-12-20.md", exportFileName("???", "2026-12-20T10:00:00Z", ExportFormat.MARKDOWN))
    }

    @Test
    fun oldExportsAreDeletedAndRecentOnesKept() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        val old = java.io.File(dir, "old.json").apply { writeText("x"); setLastModified(1_000L) }
        val recent = java.io.File(dir, "recent.json").apply { writeText("x"); setLastModified(9_000L) }
        deleteOldExports(dir, now = 10_000L, maxAgeMillis = 5_000L)
        assertFalse(old.exists())
        assertTrue(recent.exists())
        dir.deleteRecursively()
    }

    @Test
    fun onlyBareFileNamesPassTheShareCheck() {
        assertTrue(isPlainFileName("tattle-pixel-2026-12-20.json"))
        for (bad in listOf("", ".", "..", "../x.json", "a/b", "a\\b", "/etc/x", "a\u0000b")) assertFalse(bad, isPlainFileName(bad))
    }

    @Test
    fun fileNameNeverHoldsASeparator() {
        val n = exportFileName("a/b\\c..d", "2026-12-20T10:00:00Z", ExportFormat.JSON)
        assertFalse(n.contains('/') || n.contains('\\') || n.contains(".."))
    }

    @Test
    fun renderAppliesTheLevelBeforeWriting() {
        val s = sampleSections().map { it.copy(fields = it.fields.map { f -> if (f.sensitive) f.copy(value = io.github.paperpaladin.tattle.model.FieldValue.Ok("SECRET123")) else f }) }
        val full = renderExport(s, RedactionLevel.FULL, false, ExportFormat.MARKDOWN, testMeta, testLabels)
        val safe = renderExport(s, RedactionLevel.IDENTIFIERS_REDACTED, false, ExportFormat.MARKDOWN, testMeta, testLabels)
        val spec = renderExport(s, RedactionLevel.SPEC_SHEET, false, ExportFormat.JSON, testMeta, testLabels)
        assertTrue(full.contains("SECRET123"))
        assertFalse(safe.contains("SECRET123"))
        assertTrue(safe.contains("| Android ID | [redacted] |"))
        assertFalse(spec.contains("SECRET123") || spec.contains("android_id"))
        assertTrue(spec.contains("spec_sheet"))
    }
}
