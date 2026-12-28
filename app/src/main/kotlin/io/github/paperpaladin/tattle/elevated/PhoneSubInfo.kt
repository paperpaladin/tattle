// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

/**
 * Decodes the text `service call` prints for a method that returns a String. The output is a hex dump of the
 * reply Parcel, for example
 *
 *     Result: Parcel(
 *       0x00000000: 00000000 0000000f 00350033 00330035 '........3.5.3.5.')
 *
 * The first word is the exception code (0 for none), the second the string length in UTF-16 units (-1 for a null
 * string), then the characters as UTF-16LE. Each hex word holds four bytes in little-endian order. The quoted
 * ASCII column is ignored. Returns null for a null string; throws IllegalArgumentException when the dump is not a
 * parcel or the service threw an exception.
 */
fun decodeServiceCallString(output: String): String? {
    val bytes = ArrayList<Byte>()
    for (raw in output.lineSequence()) {
        var line = raw.substringBefore('\'').replace(")", "")
        line = when {
            Regex("^\\s*0x[0-9a-fA-F]+:").containsMatchIn(line) -> line.substringAfter(':')
            line.trimStart().startsWith("Result: Parcel(") -> line.substringAfter('(')
            else -> continue
        }
        for (word in line.trim().split(Regex("\\s+"))) {
            if (word.length != 8 || !word.all { it in "0123456789abcdefABCDEF" }) continue
            val v = word.toLong(16)
            for (shift in 0..24 step 8) bytes.add(((v shr shift) and 0xff).toByte())
        }
    }
    require(bytes.size >= 8) { "no parcel in the output: ${output.trim().take(120).ifEmpty { "empty" }}" }
    fun int(at: Int) = (0..3).fold(0) { acc, i -> acc or ((bytes[at + i].toInt() and 0xff) shl (8 * i)) }
    fun text(at: Int): String? {
        if (bytes.size < at + 4) return null
        val length = int(at)
        if (length < 0) return null
        require(at + 4 + 2 * length <= bytes.size) { "parcel is shorter than its string length of $length" }
        return String(bytes.subList(at + 4, at + 4 + 2 * length).toByteArray(), Charsets.UTF_16LE)
    }
    val exception = int(0)
    // An exception parcel carries the exception message as a string after the code.
    require(exception == 0) { "the service threw exception code $exception${text(4)?.let { ": $it" } ?: ""}" }
    return text(4)
}

/** Which transaction code and argument shape reads one identifier on one Android release. */
data class PhoneCall(val code: Int, val argsAfterFirst: String)

/**
 * The transaction numbers of IPhoneSubInfo, counted from the order of the methods in the AIDL file (the first
 * method is transaction 1). Read from the tags android-8.0.0_r1 to android-16.0.0_r1 of
 * https://android.googlesource.com/platform/frameworks/base/+/refs/tags/<tag>/telephony/java/com/android/internal/telephony/IPhoneSubInfo.aidl
 *
 * Methods used, in AIDL order, with their number on each release (n = index in the declared list):
 *   SDK 26, 27 (8.0, 8.1):    getDeviceIdForPhone 3, getSubscriberId 7, getIccSerialNumber 11, getLine1Number 13
 *   SDK 28, 29 (9, 10):       getDeviceIdForPhone 3, getSubscriberId 7, getIccSerialNumber 10, getLine1Number 12
 *   SDK 30 to 35 (11 to 15):  getDeviceIdForPhone 4, getSubscriberIdWithFeature 9, getIccSerialNumberWithFeature 13,
 *                             getLine1Number 15 (these four are the same in tags 11, 12, 12.1, 13, 14 and 15)
 *   SDK 36 (16):              getDeviceIdForPhone 4, getSubscriberIdWithFeature 9, getIccSerialNumberWithFeature 14,
 *                             getLine1Number 16
 * Argument shapes: before SDK 30 every method takes only the calling package (getDeviceIdForPhone takes the slot
 * first). From SDK 30 the calling feature id follows the package. SDK 37 and later are not in this table: the
 * AIDL for that release was not checked, so the app says so instead of guessing. Vendors can change the service.
 */
private val callsBySdk: Map<IntRange, Map<String, Int>> = mapOf(
    26..27 to mapOf("imei" to 3, "imsi" to 7, "iccid" to 11, "number" to 13),
    28..29 to mapOf("imei" to 3, "imsi" to 7, "iccid" to 10, "number" to 12),
    30..35 to mapOf("imei" to 4, "imsi" to 9, "iccid" to 13, "number" to 15),
    36..36 to mapOf("imei" to 4, "imsi" to 9, "iccid" to 14, "number" to 16),
)

/** The identifiers this table can read: "imei" takes a slot, the others read the default subscription. */
val phoneIdentifierKinds = listOf("imei", "imsi", "iccid", "number")

/**
 * The `service call` command for one identifier, or null when the code for [sdk] is not known to the app.
 * [slot] is only used for "imei". The caller package is the shell's own, which is what the service sees.
 */
fun phoneCallCommand(sdk: Int, kind: String, slot: Int = 0): String? {
    val code = callsBySdk.entries.firstOrNull { sdk in it.key }?.value?.get(kind) ?: return null
    val withFeature = sdk >= 30
    val first = if (kind == "imei") "i32 $slot " else ""
    val feature = if (withFeature) " s16 \"\"" else ""
    return "service call iphonesubinfo $code ${first}s16 com.android.shell$feature"
}

/**
 * Whether a decoded answer has the shape of the identifier asked for. The transaction numbers come from the AOSP
 * AIDL, and a maker that adds methods to the service shifts them, so the call can succeed and return another
 * method's string. That must not be shown under the wrong name. IMEI is 15 digits, 16 with the software version,
 * or a 14-character hex MEID on CDMA phones; an IMSI is up to 15 digits; an ICCID 18 to 22, sometimes ending in F.
 */
fun phoneIdentifierLooksRight(kind: String, value: String): Boolean = when (kind) {
    "imei" -> Regex("[0-9]{15,16}|[0-9A-Fa-f]{14}").matches(value)
    "imsi" -> Regex("[0-9]{6,15}").matches(value)
    "iccid" -> Regex("[0-9]{17,21}[0-9Ff]").matches(value)
    "number" -> Regex("[+0-9 ()*#.-]{0,24}").matches(value)
    else -> true
}
