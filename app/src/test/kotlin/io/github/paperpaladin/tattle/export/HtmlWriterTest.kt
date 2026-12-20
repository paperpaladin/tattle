// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlWriterTest {
    private fun page(vararg fields: Field) = writeHtml(listOf(Section("device", "Device", fields.toList())), testMeta, testLabels)

    @Test
    fun scriptInAValueIsEscaped() {
        val html = page(Field("a", "<b>L</b>", FieldValue.Ok("<script>alert(1)</script>\"x\" & 'y'"), "src<"))
        assertFalse(html.contains("<script>alert"))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;&quot;x&quot; &amp; &#39;y&#39;"))
        assertTrue(html.contains("&lt;b&gt;L&lt;/b&gt;"))
        // Only the page's own search script.
        assertEquals(1, Regex("<script").findAll(html).count())
    }

    @Test
    fun loadsNothingFromOutside() {
        val html = writeHtml(sampleSections(), testMeta, testLabels)
        assertFalse(html.contains("http://"))
        assertFalse(html.contains("https://"))
        for (tag in listOf("<link", "<img", "<iframe", "<script src", "@import", "url(")) assertFalse(tag, html.contains(tag))
    }

    @Test
    fun urlInAValueStaysEscapedText() {
        val html = page(Field("a", "A", FieldValue.Ok("https://example.org/x?a=1&b=2"), "src"))
        assertTrue(html.contains("https://example.org/x?a=1&amp;b=2"))
        assertFalse(html.contains("href"))
    }

    @Test
    fun hasSearchDetailsAndColourSchemes() {
        val html = writeHtml(sampleSections(), testMeta, testLabels)
        assertTrue(html.contains("id=\"q\""))
        assertEquals(2, Regex("<details>").findAll(html).count())
        assertTrue(html.contains("prefers-color-scheme:dark"))
        assertTrue(html.contains("<span class=\"t\">Normal permission</span>"))
        assertTrue(html.contains("data-t=\"model pixel 9 device.model build.model\""))
    }
}
