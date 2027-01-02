// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebFingerprintProviderTest {
    private val abcSha256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    @Test fun valueIsShownAsText() = assertEquals(FieldValue.Ok("Linux armv81"), webValue(WebResult(v = "Linux armv81"), hash = false, "missing"))

    @Test fun hashRowShowsTheSha256OfTheValue() = assertEquals(FieldValue.Ok(abcSha256), webValue(WebResult(v = "abc"), hash = true, "missing"))

    @Test fun errorTextIsBlocked() =
        assertEquals(FieldValue.Blocked("Error: no result after 3000 ms"), webValue(WebResult(e = "Error: no result after 3000 ms"), hash = true, "missing"))

    @Test fun missingApiIsUnavailable() =
        assertEquals(FieldValue.Unavailable("navigator.gpu is undefined"), webValue(WebResult(u = "navigator.gpu is undefined"), hash = false, "missing"))

    @Test fun emptyValueIsUnavailableEvenForAHashRow() {
        assertEquals(FieldValue.Unavailable("empty"), webValue(WebResult(v = ""), hash = false, "missing"))
        assertEquals(FieldValue.Unavailable("empty"), webValue(WebResult(v = ""), hash = true, "missing"))
    }

    @Test fun signalThePageLeftOutIsUnavailable() = assertTrue(webValue(null, hash = false, "missing") is FieldValue.Unavailable)

    private fun input(id: String, value: FieldValue) = Field(id, id, value, id, stability = Stability.USER_CHANGEABLE)

    @Test fun combinedFingerprintHashesIdAndValueLines() {
        val inputs = listOf(input("web.a", FieldValue.Ok("1")), input("web.b", FieldValue.Unavailable("x")))
        assertEquals(sha256Hex("web.a=1\nweb.b=".toByteArray()), combinedFingerprint(inputs))
        assertNotEquals(combinedFingerprint(inputs), combinedFingerprint(listOf(input("web.a", FieldValue.Ok("2")), inputs[1])))
    }

    @Test fun everySignalIdIsUniqueAndStartsWithWeb() {
        val ids = webSignals.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it.startsWith("web.") })
    }

    @Test fun hashRowsAreSensitive() = assertEquals(emptyList<String>(), webSignals.filter { it.hash && !it.sensitive }.map { it.id })

    // Gradle runs unit tests with the module directory as the working directory.
    @Test fun kotlinRowsMatchTheSignalsInTheScript() {
        val script = File("src/main/assets/web/fingerprint.js").readText()
        val inScript = Regex("""ignal\("(web\.[a-z0-9_.]+)"""").findAll(script).map { it.groupValues[1] }.toSet()
        assertEquals(inScript, webSignals.map { it.id }.toSet())
    }
}
