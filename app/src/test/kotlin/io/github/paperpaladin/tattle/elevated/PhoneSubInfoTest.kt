// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class PhoneSubInfoTest {
    // An invented 15-digit number, laid out the way `service call` prints it.
    private val imei = """
        Result: Parcel(
          0x00000000: 00000000 0000000f 00320031 00340033 '........1.2.3.4.'
          0x00000010: 00360035 00380037 00300039 00320031 '5.6.7.8.9.0.1.2.'
          0x00000020: 00340033 00000035                   '3.4.5...        ')
    """.trimIndent()

    @Test
    fun decodesUtf16FromTheHexWords() {
        assertEquals("123456789012345", decodeServiceCallString(imei))
    }

    @Test
    fun aNullStringIsNull() {
        assertNull(decodeServiceCallString("Result: Parcel(\n  0x00000000: 00000000 ffffffff                   '........')"))
    }

    @Test
    fun anExceptionCodeIsReportedWithItsMessage() {
        // exception -1 (SecurityException), then the message "no"
        val e = runCatching {
            decodeServiceCallString("Result: Parcel(\n  0x00000000: ffffffff 00000002 006f006e 00000000 '........n.o.....')")
        }.exceptionOrNull()
        assertEquals("the service threw exception code -1: no", e?.message)
    }

    @Test
    fun textThatIsNotAParcelIsRejected() {
        val e = runCatching { decodeServiceCallString("Service iphonesubinfo does not exist") }.exceptionOrNull()
        assertEquals(true, e?.message?.startsWith("no parcel in the output"))
    }

    @Test
    fun aTruncatedParcelIsRejected() {
        val e = runCatching { decodeServiceCallString("Result: Parcel(\n  0x00000000: 00000000 00000010 00330031 '........')") }.exceptionOrNull()
        assertEquals(true, e?.message?.contains("shorter"))
    }

    @Test
    fun commandsFollowTheCodeTableAndArgumentShape() {
        assertEquals("service call iphonesubinfo 3 i32 0 s16 com.android.shell", phoneCallCommand(28, "imei", 0))
        assertEquals("service call iphonesubinfo 10 s16 com.android.shell", phoneCallCommand(29, "iccid"))
        assertEquals("service call iphonesubinfo 4 i32 1 s16 com.android.shell s16 \"\"", phoneCallCommand(34, "imei", 1))
        assertEquals("service call iphonesubinfo 14 s16 com.android.shell s16 \"\"", phoneCallCommand(36, "iccid"))
        assertEquals("service call iphonesubinfo 9 s16 com.android.shell s16 \"\"", phoneCallCommand(30, "imsi"))
    }

    @Test
    fun unknownReleasesGiveNoCommand() {
        assertNull(phoneCallCommand(25, "imei"))
        assertNull(phoneCallCommand(37, "imei"))
        assertNull(phoneCallCommand(34, "serial"))
    }

    // Made-up values of each shape, none a real identifier.
    @Test fun answersOfTheWrongShapeAreRejected() {
        assertTrue(phoneIdentifierLooksRight("imei", "490154203237518"))
        assertTrue(phoneIdentifierLooksRight("imei", "A0000012345678"))
        assertFalse(phoneIdentifierLooksRight("imei", "310150123456789012"))
        assertTrue(phoneIdentifierLooksRight("iccid", "8944500102198304826F"))
        assertFalse(phoneIdentifierLooksRight("iccid", "310150123456789"))
        assertTrue(phoneIdentifierLooksRight("imsi", "310150123456789"))
        assertFalse(phoneIdentifierLooksRight("imsi", "8944500102198304826"))
        assertTrue(phoneIdentifierLooksRight("number", "+44 20 7946 0000"))
        assertFalse(phoneIdentifierLooksRight("number", "com.android.phone"))
    }
}
