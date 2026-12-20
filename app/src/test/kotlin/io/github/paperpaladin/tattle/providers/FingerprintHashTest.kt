// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FingerprintHashTest {
    private fun ok(id: String, text: String) = Field(id, id, FieldValue.Ok(text), "test")
    private fun blocked(id: String) = Field(id, id, FieldValue.Blocked("java.lang.SecurityException"), "test")

    @Test fun listHashIgnoresOrder() {
        assertEquals(FingerprintHash.listHash(listOf("b", "a", "c")), FingerprintHash.listHash(listOf("c", "b", "a")))
        assertEquals(sha256Hex("a\nb\nc".toByteArray()), FingerprintHash.listHash(listOf("c", "a", "b")))
        assertNotEquals(FingerprintHash.listHash(listOf("a", "b")), FingerprintHash.listHash(listOf("a", "b", "c")))
    }

    @Test fun listHashKnownVector() {
        // SHA-256 of the empty string and of "abc", the standard test vectors.
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", FingerprintHash.listHash(emptyList()))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", FingerprintHash.listHash(listOf("abc")))
    }

    @Test fun listSummaryHasCountAndHash() = assertEquals(
        "1 entry, SHA-256 of the sorted entries ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
        FingerprintHash.listSummary(listOf("abc")),
    )

    @Test fun canonicalKeepsInputOrderAndBlanksFailedReads() {
        val fields = listOf(ok("b", "2"), blocked("c"), ok("a", "1"), ok("unused", "x"))
        assertEquals("a=1\nb=2\nc=\nmissing=", FingerprintHash.canonical(listOf("a", "b", "c", "missing"), fields))
        assertEquals(2, FingerprintHash.present(listOf("a", "b", "c", "missing"), fields))
    }

    @Test fun fingerprintChangesOnlyWithItsInputs() {
        val ids = listOf("a", "b")
        val base = FingerprintHash.fingerprint(ids, listOf(ok("a", "1"), ok("b", "2")))
        assertEquals(base, FingerprintHash.fingerprint(ids, listOf(ok("b", "2"), ok("a", "1"), ok("other", "9"))))
        assertNotEquals(base, FingerprintHash.fingerprint(ids, listOf(ok("a", "1"), ok("b", "3"))))
        // "a=1\nb=2" hashed directly.
        assertEquals(sha256Hex("a=1\nb=2".toByteArray()), base)
    }

    @Test fun levelsAreNestedAndHaveNoRepeats() {
        assertTrue(FingerprintHash.REINSTALL.containsAll(FingerprintHash.HARDWARE))
        assertTrue(FingerprintHash.EVERYTHING.containsAll(FingerprintHash.REINSTALL))
        assertEquals(FingerprintHash.EVERYTHING.size, FingerprintHash.EVERYTHING.toSet().size)
    }

    @Test fun uniqueIdsSanitiseAndNumberRepeats() = assertEquals(
        listOf("fp.x.Goldfish_3-axis", "fp.x.a_b", "fp.x.a_b.2", "fp.x.unnamed", "fp.x.a_b.3"),
        FingerprintHash.uniqueIds("fp.x", listOf("Goldfish 3-axis", "a.b", "a/b", "...", "a b")),
    )
}
