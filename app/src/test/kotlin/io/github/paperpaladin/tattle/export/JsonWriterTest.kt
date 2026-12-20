// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonWriterTest {
    private val out = writeJson(sampleSections(), testMeta, testLabels)
    private val root = Json.parseToJsonElement(out).jsonObject
    private fun fields(section: Int) = root["sections"]!!.jsonArray[section].jsonObject["fields"]!!.jsonArray.map { it.jsonObject }

    @Test
    fun headerCarriesTheMeta() {
        assertEquals("0.1.0", root["app"]!!.jsonPrimitive.content)
        assertEquals("2026-12-20T10:00:00Z", root["exportedAt"]!!.jsonPrimitive.content)
        assertEquals("identifiers_redacted", root["redaction"]!!.jsonPrimitive.content)
        assertEquals(36, root["sdk"]!!.jsonPrimitive.int)
        assertEquals(listOf("device", "identifiers"), (root["sections"] as JsonArray).map { it.jsonObject["id"]!!.jsonPrimitive.content })
    }

    @Test
    fun everyValueStateKeepsItsDetail() {
        val f = fields(0)
        assertEquals(listOf("ok", "ok", "unavailable", "blocked", "needs_permission", "unsupported"), f.map { it["state"]!!.jsonPrimitive.content })
        assertEquals("GiB", f[1]["unit"]!!.jsonPrimitive.content)
        assertEquals("null", f[2]["reason"]!!.jsonPrimitive.content)
        assertEquals("java.lang.SecurityException: no", f[3]["exception"]!!.jsonPrimitive.content)
        assertEquals("android.permission.READ_PHONE_STATE", f[4]["permission"]!!.jsonPrimitive.content)
        assertEquals(33, f[5]["minSdk"]!!.jsonPrimitive.int)
    }

    @Test
    fun accessStabilityAndFlagsAreKept() {
        val f = fields(0)
        assertEquals("normal", f[3]["access"]!!.jsonPrimitive.content)
        assertEquals("android.permission.FOO", f[3]["accessName"]!!.jsonPrimitive.content)
        assertEquals("PERMANENT_HARDWARE", f[0]["stability"]!!.jsonPrimitive.content)
        assertNull(f[1]["stability"])
        val id = fields(1).single()
        assertEquals("root", id["access"]!!.jsonPrimitive.content)
        assertTrue(id["sensitive"]!!.jsonPrimitive.boolean)
        assertTrue(id["redacted"]!!.jsonPrimitive.boolean)
        assertFalse(f[0]["redacted"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun isPrettyPrintedWithStableKeyOrder() {
        assertTrue(out.contains("\n  \"sections\""))
        assertEquals(out, writeJson(sampleSections(), testMeta, testLabels))
        val keys = (fields(0)[0] as JsonObject).keys.toList()
        assertEquals(listOf("id", "label", "state", "text", "source", "access", "stability", "sensitive", "redacted"), keys)
    }
}
