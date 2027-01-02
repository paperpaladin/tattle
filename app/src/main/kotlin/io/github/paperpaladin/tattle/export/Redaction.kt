// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import io.github.paperpaladin.tattle.model.Stability

/** How much of a document is held back before it is written. */
enum class RedactionLevel { FULL, IDENTIFIERS_REDACTED, SPEC_SHEET }

/**
 * Rows whose id starts with one of these are personal by nature, whether or not a provider
 * tagged them sensitive. Their value is masked, or the row is dropped from a spec sheet.
 */
val personalPrefixes: List<String> = listOf(
    "id.", "fp.hash.", "exposure.lab.", "account.", "clipboard.",
    "net.if", "net.vpn", "net.networks", "wifi.",
    "cell.cells.", "cell.subscriptions.", "cell.service.",
    "bt.bonded", "bt.companion", "bt.device", "usb.devices",
    // Every running process, so the names list the installed apps as the app list does.
    "elevated.ps.",
)

/** Digit-indexed network groups such as net.0.wifi. */
private val indexedNetwork = Regex("^net\\.\\d+\\.")

/** The installed-app rows: one group per package, the package list, and the hashes over that list. */
private fun isAppList(id: String) = id.startsWith("app.") || id.startsWith("apps.summary.hash_")

private fun isPersonal(id: String) = personalPrefixes.any { id.startsWith(it) } || indexedNetwork.containsMatchIn(id)

/** Sections kept in a spec sheet. Settings, identifiers, network and the rest are left out. */
val specSheetSections: Set<String> =
    setOf("device", "system", "cpu", "gpu", "memory", "battery", "display", "camera", "audio", "codec", "sensor", "input")

// Rows where a long digit run is an IMEI, MEID, IMSI, ICCID or phone number.
private fun isTelephonyOrIdentifier(id: String) =
    id.startsWith("id.") || id.startsWith("cell.") || id.startsWith("telephony.") || id.startsWith("radio.")

private const val HEX4 = "[0-9A-Fa-f]{1,4}"
private val ipv4 = Regex("(?<![\\w.])(?:(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)(?!\\w)")
private val mac = Regex("(?<![\\w:-])[0-9A-Fa-f]{2}(?:[:-][0-9A-Fa-f]{2}){5}(?![\\w:-])")
private val ipv6 = Regex(
    "(?<![\\w:])(?:(?:$HEX4:){7}$HEX4|(?:$HEX4:){0,6}[0-9A-Fa-f]{0,4}::(?:$HEX4:){0,6}[0-9A-Fa-f]{0,4})(?:%[\\w.]+)?(?![\\w:])",
)
private val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}")
// The "Serial : value" line some kernels put in /proc/cpuinfo.
private val serialLine = Regex("(?im)^(\\s*serial\\s*:\\s*).+$")
private val digitRun = Regex("(?<!\\d)\\d{14,20}(?!\\d)")

/** Masks MAC, IPv6, IPv4 and email addresses in free text, and long digit runs when [digits] is set. */
fun maskPatterns(text: String, marker: String, digits: Boolean): String {
    var out = text
    // MAC first: its colons would otherwise be read as part of an IPv6 address.
    for (re in listOf(mac, ipv6, ipv4, email)) out = re.replace(out) { marker }
    out = serialLine.replace(out) { it.groupValues[1] + marker }
    if (digits) out = digitRun.replace(out) { marker }
    return out
}

private fun mask(f: Field, marker: String, digits: Boolean): Field {
    val masked = when (val v = f.value) {
        is FieldValue.Ok -> v.copy(text = maskPatterns(v.text, marker, digits), unit = v.unit?.let { maskPatterns(it, marker, false) })
        is FieldValue.Unavailable -> v.copy(reason = maskPatterns(v.reason, marker, digits))
        is FieldValue.Blocked -> v.copy(exceptionText = maskPatterns(v.exceptionText, marker, digits))
        else -> v
    }
    return f.copy(value = masked)
}

/** The whole value is replaced. Only a value that exists is hidden: a refusal carries no data. */
private fun hide(f: Field, marker: String): Field =
    if (f.value is FieldValue.Ok) f.copy(value = FieldValue.Ok(marker)) else mask(f, marker, true)

/**
 * Returns new sections with the level applied. Nothing is mutated. A section that loses all its
 * fields is dropped. [marker] replaces whatever is hidden. FULL returns the input as it is.
 */
fun redact(
    sections: List<Section>,
    level: RedactionLevel,
    includeAppList: Boolean,
    marker: String = "[redacted]",
): List<Section> {
    if (level == RedactionLevel.FULL) return sections
    val spec = level == RedactionLevel.SPEC_SHEET
    return sections.mapNotNull { section ->
        if (spec && section.id !in specSheetSections) return@mapNotNull null
        val kept = section.fields.mapNotNull { f -> redactField(f, spec, includeAppList, marker) }
        if (kept.isEmpty() && section.fields.isNotEmpty()) null else section.copy(fields = kept)
    }
}

private fun redactField(f: Field, spec: Boolean, includeAppList: Boolean, marker: String): Field? {
    val app = isAppList(f.id)
    if (app && (spec || !includeAppList)) return null
    if (spec) {
        if (f.sensitive || isPersonal(f.id)) return null
        if (f.stability == Stability.USER_CHANGEABLE || f.stability == Stability.PER_BOOT) return null
        return mask(f, marker, isTelephonyOrIdentifier(f.id))
    }
    // The app rows are tagged sensitive, but the user asked for them, so only patterns are masked.
    if (app) return mask(f, marker, false)
    if (f.sensitive || isPersonal(f.id)) return hide(f, marker)
    return mask(f, marker, isTelephonyOrIdentifier(f.id))
}

/** Whether the row's value shows the marker, whole or in part. */
fun isRedacted(f: Field, marker: String): Boolean = when (val v = f.value) {
    is FieldValue.Ok -> v.text.contains(marker) || v.unit?.contains(marker) == true
    is FieldValue.Unavailable -> v.reason.contains(marker)
    is FieldValue.Blocked -> v.exceptionText.contains(marker)
    else -> false
}

/** Fields written, fields whose value is masked, and fields left out entirely. */
data class RedactionCounts(val exported: Int, val masked: Int, val omitted: Int)

fun countFields(original: List<Section>, redacted: List<Section>, marker: String): RedactionCounts {
    val all = original.sumOf { it.fields.size }
    val out = redacted.sumOf { it.fields.size }
    return RedactionCounts(out, redacted.sumOf { s -> s.fields.count { isRedacted(it, marker) } }, all - out)
}
