// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

// A small DER reader and the parser for the Android key description extension
// (OID 1.3.6.1.4.1.11129.2.1.17). Pure Kotlin with no Android imports, so it runs in plain
// JUnit. Schema: https://source.android.com/docs/security/features/keystore/attestation

const val KEY_DESCRIPTION_OID = "1.3.6.1.4.1.11129.2.1.17"

/** Present on a certificate in the chain when the attestation key came from Remote Key Provisioning. */
const val PROVISIONING_INFO_OID = "1.3.6.1.4.1.11129.2.1.30"

/** One DER element. tagClass is 0 universal, 1 application, 2 context-specific, 3 private. */
class DerNode(val tagClass: Int, val constructed: Boolean, val tag: Int, val content: ByteArray) {
    /** The elements inside a constructed element. */
    val children: List<DerNode> by lazy {
        require(constructed) { "DER tag $tag is primitive and has no children" }
        val reader = DerReader(content)
        buildList { while (reader.hasMore()) add(reader.next()) }
    }

    /** The first child with this context-specific tag number, or null. */
    fun tagged(number: Int): DerNode? = children.firstOrNull { it.tagClass == 2 && it.tag == number }

    /** The single element wrapped by an EXPLICIT tag. */
    fun explicit(): DerNode = children.singleOrNull() ?: throw IllegalArgumentException("EXPLICIT tag $tag does not wrap one element")

    /** INTEGER or ENUMERATED content as a signed two's complement number. */
    fun toLong(): Long {
        require(content.isNotEmpty() && content.size <= 8) { "DER integer of ${content.size} bytes does not fit a Long" }
        var value = content[0].toLong() // keeps the sign of the first byte
        for (i in 1 until content.size) value = (value shl 8) or (content[i].toLong() and 0xff)
        return value
    }

    fun toInt(): Int = toLong().also { require(it in Int.MIN_VALUE..Int.MAX_VALUE) { "DER integer $it does not fit an Int" } }.toInt()

    /** BOOLEAN content. DER says 0xff for true. Any non-zero byte is read as true. */
    fun toBoolean(): Boolean {
        require(content.size == 1) { "DER boolean of ${content.size} bytes" }
        return content[0].toInt() != 0
    }
}

private class DerReader(private val bytes: ByteArray) {
    private var pos = 0

    fun hasMore() = pos < bytes.size

    private fun byte(): Int {
        require(pos < bytes.size) { "DER data ends early at offset $pos" }
        return bytes[pos++].toInt() and 0xff
    }

    fun next(): DerNode {
        val first = byte()
        var tag = first and 0x1f
        if (tag == 0x1f) {
            // High tag number form: base 128, most significant group first, top bit set on all but the last.
            tag = 0
            do {
                val b = byte()
                require(tag <= 0xffffff) { "DER tag number is too large" }
                tag = (tag shl 7) or (b and 0x7f)
            } while (b and 0x80 != 0)
        }
        val lengthByte = byte()
        val length = if (lengthByte < 0x80) {
            lengthByte // short form
        } else {
            val count = lengthByte and 0x7f // long form: the next count bytes hold the length
            require(count in 1..4) { "DER length form 0x${lengthByte.toString(16)} is not supported" }
            var n = 0L
            repeat(count) { n = (n shl 8) or byte().toLong() }
            require(n <= Int.MAX_VALUE) { "DER length $n is too large" }
            n.toInt()
        }
        require(length <= bytes.size - pos) { "DER length $length runs past the end of the data" }
        val content = bytes.copyOfRange(pos, pos + length)
        pos += length
        return DerNode(first ushr 6, first and 0x20 != 0, tag, content)
    }
}

/** Parses exactly one DER element. Trailing bytes are an error. */
fun parseDer(bytes: ByteArray): DerNode {
    val reader = DerReader(bytes)
    val node = reader.next()
    require(!reader.hasMore()) { "DER data has trailing bytes" }
    return node
}

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

data class RootOfTrust(
    val verifiedBootKey: String, // hex
    val deviceLocked: Boolean,
    val verifiedBootState: Int,
    val verifiedBootHash: String?, // hex. Absent before attestation version 3.
)

data class AttestationPackage(val name: String, val version: Long)

data class AttestationApplicationId(val packages: List<AttestationPackage>, val signatureDigests: List<String>)

/** The parts of an AuthorizationList that this app shows. Every tag is optional. */
data class AuthorizationList(
    val rootOfTrust: RootOfTrust?,
    val osVersion: Int?,
    val osPatchLevel: Int?,
    val vendorPatchLevel: Int?,
    val bootPatchLevel: Int?,
    val applicationId: AttestationApplicationId?,
)

data class KeyDescription(
    val attestationVersion: Int,
    val attestationSecurityLevel: Int,
    val keyMintVersion: Int,
    val keyMintSecurityLevel: Int,
    val attestationChallenge: String, // hex
    val uniqueId: String, // hex
    val softwareEnforced: AuthorizationList,
    val hardwareEnforced: AuthorizationList,
)

/** Parses the value of the key description extension, without the OCTET STRING that wraps it in the certificate. */
fun parseKeyDescription(extension: ByteArray): KeyDescription {
    val fields = parseDer(extension).children
    require(fields.size >= 8) { "KeyDescription has ${fields.size} fields, expected 8" }
    return KeyDescription(
        attestationVersion = fields[0].toInt(),
        attestationSecurityLevel = fields[1].toInt(),
        keyMintVersion = fields[2].toInt(),
        keyMintSecurityLevel = fields[3].toInt(),
        attestationChallenge = fields[4].content.toHex(),
        uniqueId = fields[5].content.toHex(),
        softwareEnforced = authorizationList(fields[6]),
        hardwareEnforced = authorizationList(fields[7]),
    )
}

// Tag numbers from the AuthorizationList schema. Each is an EXPLICIT context-specific tag.
private fun authorizationList(list: DerNode): AuthorizationList {
    fun int(tag: Int) = list.tagged(tag)?.explicit()?.toInt()
    return AuthorizationList(
        rootOfTrust = list.tagged(704)?.explicit()?.children?.let {
            RootOfTrust(it[0].content.toHex(), it[1].toBoolean(), it[2].toInt(), it.getOrNull(3)?.content?.toHex())
        },
        osVersion = int(705),
        osPatchLevel = int(706),
        vendorPatchLevel = int(718),
        bootPatchLevel = int(719),
        // The OCTET STRING holds a DER-encoded AttestationApplicationId.
        applicationId = list.tagged(709)?.explicit()?.let { applicationId(parseDer(it.content)) },
    )
}

private fun applicationId(id: DerNode): AttestationApplicationId = AttestationApplicationId(
    packages = id.children[0].children.map { AttestationPackage(String(it.children[0].content, Charsets.UTF_8), it.children[1].toLong()) },
    signatureDigests = id.children[1].children.map { it.content.toHex() },
)

fun securityLevelName(level: Int): String = when (level) {
    0 -> "Software"
    1 -> "TrustedEnvironment"
    2 -> "StrongBox"
    else -> "unknown"
} + " ($level)"

fun verifiedBootStateName(state: Int): String = when (state) {
    0 -> "Verified"
    1 -> "SelfSigned"
    2 -> "Unverified"
    3 -> "Failed"
    else -> "unknown"
} + " ($state)"

/** attestationVersion is the schema version. The table is the one on source.android.com. */
fun attestationVersionName(version: Int): String = when (version) {
    1 -> "Keymaster 2.0"
    2 -> "Keymaster 3.0"
    3 -> "Keymaster 4.0"
    4 -> "Keymaster 4.1"
    else -> keyMintVersionName(version)
}

/** keyMintVersion is the HAL version: 2, 3, 4 and 41 are Keymaster, 100 and up are KeyMint. */
fun keyMintVersionName(version: Int): String = when {
    version == 41 -> "Keymaster 4.1"
    version in 2..4 -> "Keymaster $version.0"
    version >= 100 && version % 100 == 0 -> "KeyMint ${version / 100}.0"
    else -> "unknown"
}

/** 201808 becomes 2018-08 and 20180805 becomes 2018-08-05. Devices use either form. */
fun patchLevelText(level: Int): String {
    val s = level.toString()
    return when (s.length) {
        6 -> "${s.take(4)}-${s.drop(4)}"
        8 -> "${s.take(4)}-${s.substring(4, 6)}-${s.drop(6)}"
        else -> s
    }
}

/** 160000 becomes 16.0.0. */
fun osVersionText(version: Int): String = "${version / 10000}.${version / 100 % 100}.${version % 100}"
