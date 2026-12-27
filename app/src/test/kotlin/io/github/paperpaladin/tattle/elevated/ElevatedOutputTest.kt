// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevatedOutputTest {
    @Test
    fun readCappedKeepsTheStartAndReportsTheCut() {
        val (text, dropped) = readCapped("abcdefghij".byteInputStream(), 4)
        assertEquals("abcd", text)
        assertTrue(dropped)
    }

    @Test
    fun readCappedLeavesShortInputAlone() {
        val (text, dropped) = readCapped("abc".byteInputStream(), 4)
        assertEquals("abc", text)
        assertFalse(dropped)
        assertEquals("abcd" to false, readCapped("abcd".byteInputStream(), 4))
    }

    @Test
    fun readCappedDrainsPastTheCapAcrossBuffers() {
        val big = ByteArray(100_000) { 'x'.code.toByte() }
        val (text, dropped) = readCapped(big.inputStream(), 10)
        assertEquals(10, text.length)
        assertTrue(dropped)
    }

    @Test
    fun suRefusalIsRecognisedButAnOrdinaryFailureIsNot() {
        assertEquals("su refused: su: Permission denied", classifySuFailure(1, "su: Permission denied\n"))
        assertNull(classifySuFailure(1, "grep: no match"))
        // Root was granted; the service itself turned the caller away.
        assertNull(classifySuFailure(1, "Permission Denial: can't dump thermalservice from pid=1, uid=0\n"))
        assertNull(classifySuFailure(0, "denied"))
        assertNull(classifySuFailure(null, ""))
    }

    @Test
    fun findSuChecksPathAndStandardDirectories() {
        val found = findSu("/usr/bin:/odd/dir") { it == "/odd/dir/su" || it == "/sbin/su" }
        assertEquals(listOf("/odd/dir/su", "/sbin/su"), found)
        assertTrue(findSu(null) { false }.isEmpty())
    }

    @Test
    fun serviceResultSurvivesPackingIncludingNewlines() {
        val r = ElevatedResult("line one\nline two\n", "warn\n", 3, null, true)
        assertEquals(r, decodeServiceResult(encodeServiceResult(r)))
        val failed = ElevatedResult("", "", null, "timed out")
        assertEquals(failed, decodeServiceResult(encodeServiceResult(failed)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun malformedServiceReplyIsRejected() {
        decodeServiceResult("0\n0\n\n999\nshort")
    }

    @Test
    fun stdoutOrThrowCarriesTheReason() {
        assertEquals("ok", ElevatedResult("ok", "", 0, null).stdoutOrThrow())
        val e = runCatching { ElevatedResult("", "boom", 2, null).stdoutOrThrow() }.exceptionOrNull()
        assertEquals("exit code 2: boom", e?.message)
    }
}
