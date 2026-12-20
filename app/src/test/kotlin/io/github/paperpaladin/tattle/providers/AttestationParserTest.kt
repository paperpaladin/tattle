// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AttestationParserTest {
    private fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    // Key description extensions cut from real attestation certificates in the test data of
    // https://github.com/android/keyattestation (Apache-2.0). The expected values below are
    // the ones in the JSON file next to each certificate there.

    // testdata/caiman/sdk36/TEE_EC_RKP.pem: Pixel 9 Pro, Android 16, KeyMint 4.0.
    private val caiman = hex(
        "308201a6020201900a0101020201900a0101042464363838643736332d363131382d346361362d393462322d653663" +
            "6439656437653465340400308185bf853d080206019986a67904bf85454f044d304b31253023041e636f6d2e676f" +
            "6f676c652e616e64726f69642e6174746573746174696f6e02010031220420103938ee4537e59e8ee792f654504f" +
            "b8346fc6b346d0bbc4415fc339fcfc8ec1bf85542204201bca17ee6ee1487b5fa8215d7003bf6a4a3632703d2a3a" +
            "025237235ba6fdde613081e5a1083106020102020103a203020103a30402020100a5053103020104aa03020101bf" +
            "8377020500bf853e03020100bf85404c304a04200000000000000000000000000000000000000000000000000000" +
            "0000000000000101ff0a0100042006a23925b6547ec124086ca5eddd35c35f58ce6eb68a13afdfd4195c41c61ed4" +
            "bf8541050203027100bf854205020303170fbf8546080406676f6f676c65bf85470804066361696d616ebf854808" +
            "04066361696d616ebf854c080406476f6f676c65bf854d0d040b506978656c20392050726fbf854e060204013501" +
            "e1bf854f060204013501e1",
    )

    // testdata/blueline/sdk28/TEE_EC_NONE.pem: Pixel 3, Android 9, Keymaster 4.0, bootloader unlocked.
    private val blueline = hex(
        "308201190201030a01010201040a010104096368616c6c656e67650400308183bf853d0802060166228e2d76bf8545" +
            "730471306f314930470442636f6d2e676f6f676c652e776972656c6573732e616e64726f69642e73656375726974" +
            "792e6174746573746174696f6e76657269666965722e636f6c6c6563746f7202010031220420103938ee4537e59e" +
            "8ee792f654504fb8346fc6b346d0bbc4415fc339fcfc8ec13078a1053103020102a203020103a30402020100aa03" +
            "020101bf8377020500bf853e03020100bf85402c302a04000101000a010204206e9d0c5bea2cda99f3e5c76fb274" +
            "0cdf8793d1d363422cd065d22bf0a2bb5badbf8541050203015f90bf85420502030314b4bf854e050203031451bf" +
            "854f0502030314b4",
    )

    private val digest = "103938ee4537e59e8ee792f654504fb8346fc6b346d0bbc4415fc339fcfc8ec1"

    @Test fun parsesKeyMint4Attestation() {
        val d = parseKeyDescription(caiman)
        assertEquals(400, d.attestationVersion)
        assertEquals(1, d.attestationSecurityLevel)
        assertEquals(400, d.keyMintVersion)
        assertEquals(1, d.keyMintSecurityLevel)
        assertEquals("d688d763-6118-4ca6-94b2-e6cd9ed7e4e4", String(hex(d.attestationChallenge)))
        assertEquals("", d.uniqueId)
        assertEquals(
            AuthorizationList(
                rootOfTrust = null, osVersion = null, osPatchLevel = null, vendorPatchLevel = null, bootPatchLevel = null,
                applicationId = AttestationApplicationId(
                    listOf(AttestationPackage("com.google.android.attestation", 0)), listOf(digest),
                ),
            ),
            d.softwareEnforced,
        )
        assertEquals(
            AuthorizationList(
                rootOfTrust = RootOfTrust(
                    verifiedBootKey = "00".repeat(32),
                    deviceLocked = true,
                    verifiedBootState = 0,
                    verifiedBootHash = "06a23925b6547ec124086ca5eddd35c35f58ce6eb68a13afdfd4195c41c61ed4",
                ),
                osVersion = 160000, osPatchLevel = 202511, vendorPatchLevel = 20251105, bootPatchLevel = 20251105,
                applicationId = null,
            ),
            d.hardwareEnforced,
        )
    }

    @Test fun parsesKeymaster4Attestation() {
        val d = parseKeyDescription(blueline)
        assertEquals(3, d.attestationVersion)
        assertEquals(4, d.keyMintVersion)
        assertEquals(1, d.keyMintSecurityLevel)
        assertEquals("challenge", String(hex(d.attestationChallenge)))
        assertEquals(
            AttestationPackage("com.google.wireless.android.security.attestationverifier.collector", 0),
            d.softwareEnforced.applicationId!!.packages.single(),
        )
        assertEquals(listOf(digest), d.softwareEnforced.applicationId!!.signatureDigests)
        val hw = d.hardwareEnforced
        assertEquals(
            RootOfTrust("", false, 2, "6e9d0c5bea2cda99f3e5c76fb2740cdf8793d1d363422cd065d22bf0a2bb5bad"),
            hw.rootOfTrust,
        )
        assertEquals(90000, hw.osVersion)
        assertEquals(201908, hw.osPatchLevel)
        assertEquals(201809, hw.vendorPatchLevel)
        assertEquals(201908, hw.bootPatchLevel)
    }

    @Test fun truncatedExtensionIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { parseKeyDescription(caiman.copyOf(caiman.size - 1)) }
        assertThrows(IllegalArgumentException::class.java) { parseKeyDescription(hex("3003020101")) }
    }

    @Test fun shortAndLongLengthForms() {
        assertEquals(3, parseDer(hex("0403010203")).content.size)
        assertEquals(0, parseDer(hex("0400")).content.size)
        assertEquals(127, parseDer(hex("047f") + ByteArray(127)).content.size)
        assertEquals(128, parseDer(hex("048180") + ByteArray(128)).content.size)
        assertEquals(300, parseDer(hex("0482012c") + ByteArray(300)).content.size)
    }

    @Test fun badLengthsAreRejected() {
        for (bad in listOf("04030102", "0480", "0485", "04820001", "020101ff", "", "04")) {
            assertThrows(bad, IllegalArgumentException::class.java) { parseDer(hex(bad)) }
        }
    }

    @Test fun integers() {
        assertEquals(0L, parseDer(hex("020100")).toLong())
        assertEquals(127L, parseDer(hex("02017f")).toLong())
        assertEquals(128L, parseDer(hex("02020080")).toLong())
        assertEquals(-1L, parseDer(hex("0201ff")).toLong())
        assertEquals(-128L, parseDer(hex("020180")).toLong())
        assertEquals(400, parseDer(hex("02020190")).toInt())
        assertEquals(1758900680964L, parseDer(hex("0206019986a67904")).toLong())
        assertEquals(Long.MIN_VALUE, parseDer(hex("02088000000000000000")).toLong())
        assertThrows(IllegalArgumentException::class.java) { parseDer(hex("0209010000000000000000")).toLong() }
        assertThrows(IllegalArgumentException::class.java) { parseDer(hex("02050100000000")).toInt() }
        assertThrows(IllegalArgumentException::class.java) { parseDer(hex("0200")).toLong() }
    }

    @Test fun tagClassAndConstructedBit() {
        val sequence = parseDer(hex("3006020101040141"))
        assertEquals(0, sequence.tagClass)
        assertTrue(sequence.constructed)
        assertEquals(16, sequence.tag)
        assertEquals(listOf(2, 4), sequence.children.map { it.tag })
        assertFalse(sequence.children[0].constructed)
        assertTrue(parseDer(hex("0101ff")).toBoolean())
        assertFalse(parseDer(hex("010100")).toBoolean())
        assertThrows(IllegalArgumentException::class.java) { parseDer(hex("020101")).children }
    }

    @Test fun tagNumbersAbove30() {
        // [704] EXPLICIT is bf 85 40: 704 = 5 * 128 + 64.
        val list = parseDer(hex("3018" + "a203020103" + "bf1f03020107" + "bf854003020109" + "bf8377020500"))
        assertEquals(listOf(2, 31, 704, 503), list.children.map { it.tag })
        assertTrue(list.children.all { it.tagClass == 2 && it.constructed })
        assertEquals(3, list.tagged(2)!!.explicit().toInt())
        assertEquals(7, list.tagged(31)!!.explicit().toInt())
        assertEquals(9, list.tagged(704)!!.explicit().toInt())
        assertEquals(0, list.tagged(503)!!.explicit().content.size)
        assertNull(list.tagged(705))
        // A universal tag with the same number is not a match.
        assertNull(parseDer(hex("3003020101")).tagged(2))
        // A tag number that never ends.
        assertThrows(IllegalArgumentException::class.java) { parseDer(hex("bf8580")) }
    }

    @Test fun names() {
        assertEquals("TrustedEnvironment (1)", securityLevelName(1))
        assertEquals("StrongBox (2)", securityLevelName(2))
        assertEquals("unknown (9)", securityLevelName(9))
        assertEquals("Unverified (2)", verifiedBootStateName(2))
        assertEquals("Keymaster 4.0", attestationVersionName(3))
        assertEquals("Keymaster 4.1", attestationVersionName(4))
        assertEquals("KeyMint 4.0", attestationVersionName(400))
        assertEquals("Keymaster 4.1", keyMintVersionName(41))
        assertEquals("Keymaster 4.0", keyMintVersionName(4))
        assertEquals("KeyMint 1.0", keyMintVersionName(100))
        assertEquals("unknown", keyMintVersionName(7))
        assertEquals("2025-11", patchLevelText(202511))
        assertEquals("2025-11-05", patchLevelText(20251105))
        assertEquals("0", patchLevelText(0))
        assertEquals("16.0.0", osVersionText(160000))
        assertEquals("8.1.0", osVersionText(80100))
        assertEquals("00ff10", byteArrayOf(0, -1, 16).toHex())
    }
}
