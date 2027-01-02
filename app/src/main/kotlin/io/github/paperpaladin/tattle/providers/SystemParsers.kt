// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.pm.PermissionInfo
import java.util.Locale

/** Pure logic for the system section, kept free of Android calls so plain JUnit can test it. */
internal object SystemParsers {

    /** Parses `getprop` output, one `[key]: [value]` per line. Lines in any other shape are skipped. */
    fun parseGetprop(output: String): Map<String, String> {
        val line = Regex("""^\[(.+?)]: \[(.*)]$""")
        return output.lineSequence().mapNotNull { line.find(it.trim()) }
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    /** /proc/uptime holds two numbers of seconds: time since boot and summed idle time of all cores. */
    fun parseProcUptime(text: String): Pair<Double, Double>? {
        val parts = text.trim().split(Regex("\\s+")).mapNotNull { it.toDoubleOrNull() }
        return if (parts.size >= 2) parts[0] to parts[1] else null
    }

    /** elapsedRealtime counts deep sleep and uptimeMillis does not, so the difference is deep sleep. */
    fun deepSleepMillis(elapsedRealtime: Long, uptimeMillis: Long): Long =
        (elapsedRealtime - uptimeMillis).coerceAtLeast(0)

    fun bootTimeMillis(nowMillis: Long, elapsedRealtime: Long): Long = nowMillis - elapsedRealtime

    /** 93784000 becomes "1 d 02:03:04". */
    fun formatDuration(millis: Long): String {
        // A reported duration can be negative on an odd device; the sign goes in front, not inside each field.
        if (millis < 0) return "-" + formatDuration(if (millis == Long.MIN_VALUE) Long.MAX_VALUE else -millis)
        val s = millis / 1000
        val clock = String.format(Locale.ROOT, "%02d:%02d:%02d", s % 86400 / 3600, s % 3600 / 60, s % 60)
        return if (s >= 86400) "${s / 86400} d $clock" else clock
    }

    /** AndroidCAStore aliases start with "system:" or "user:". Returns system aliases, then user aliases. */
    fun splitCaAliases(aliases: List<String>): Pair<List<String>, List<String>> {
        val (user, system) = aliases.partition { it.startsWith("user:") }
        return system.sorted() to user.sorted()
    }

    /** "system:5ad8a5d6.0" becomes "ca.system.5ad8a5d6.0". */
    fun caFieldId(alias: String): String = "ca." + alias.replace(':', '.')

    /**
     * Lists the signals that are present, in plain words. An empty list means none of the
     * checked signals was found. It does not prove the device is unmodified, because root
     * tools can hide all of these from an ordinary app.
     */
    fun rootSignals(
        suPaths: List<String>,
        magiskTraces: List<String>,
        buildTags: String?,
        props: Map<String, String>,
        selinuxEnforce: String?,
    ): List<String> = buildList {
        suPaths.forEach { add("su binary at $it") }
        magiskTraces.forEach { add("Magisk trace: $it") }
        if (buildTags?.contains("test-keys") == true) add("Build.TAGS contains test-keys")
        if (props["ro.debuggable"] == "1") add("ro.debuggable=1")
        if (props["ro.secure"] == "0") add("ro.secure=0")
        if (props["ro.boot.flash.locked"] == "0") add("ro.boot.flash.locked=0 (bootloader unlocked)")
        if (props["ro.boot.vbmeta.device_state"] == "unlocked") add("ro.boot.vbmeta.device_state=unlocked")
        // Yellow is not a fault: it is what GrapheneOS and other systems installed with the bootloader locked again report.
        when (val state = props["ro.boot.verifiedbootstate"]) {
            null, "green" -> {}
            "yellow" -> add("ro.boot.verifiedbootstate=yellow (not the maker's system: one signed with a key the owner installed, and still verified at start)")
            "orange" -> add("ro.boot.verifiedbootstate=orange (bootloader unlocked, so nothing is verified at start)")
            else -> add("ro.boot.verifiedbootstate=$state")
        }
        if (selinuxEnforce?.trim() == "0") add("SELinux is permissive")
    }

    /** Mount lines from /proc/self/mounts that mention Magisk or KernelSU. */
    fun rootMounts(mounts: String): List<String> =
        mounts.lineSequence().filter { it.contains("magisk", true) || it.contains("KSU") }.toList()

    /**
     * Lines of a hosts file that map a name other than localhost. The stock Android file
     * holds only the two localhost lines, so anything returned here was added later.
     */
    fun hostsCustomEntries(text: String): List<String> = text.lineSequence()
        .map { it.substringBefore('#').trim() }
        .filter { it.isNotEmpty() }
        .filter { line -> line.split(Regex("\\s+")).drop(1).any { it != "localhost" && it != "ip6-localhost" } }
        .toList()

    // One emoji per Emoji version, oldest first. Each was new in that version.
    val EMOJI_PROBES = listOf(
        "5.0" to "🤩", // U+1F929 star-struck
        "11.0" to "🥰", // U+1F970 smiling face with hearts
        "12.0" to "🥱", // U+1F971 yawning face
        "13.0" to "🥲", // U+1F972 smiling face with tear
        "13.1" to "❤️‍🔥", // heart on fire, a ZWJ sequence
        "14.0" to "🫠", // U+1FAE0 melting face
        "15.0" to "🫨", // U+1FAE8 shaking face
        "15.1" to "🐦‍🔥", // phoenix, a ZWJ sequence
        "16.0" to "🫩", // U+1FAE9 face with bags under eyes
        "17.0" to "🫪", // U+1FAEA distorted face
    )

    /** The newest Emoji version whose probe has a glyph, and the versions with no glyph. */
    fun emojiLevel(hasGlyph: (String) -> Boolean): String {
        val (present, missing) = EMOJI_PROBES.partition { hasGlyph(it.second) }
        val newest = present.lastOrNull()?.first ?: return "older than Emoji 5.0"
        val gaps = missing.map { it.first }
        return "Emoji $newest" + if (gaps.isEmpty()) "" else " (no glyph for the ${gaps.joinToString(", ")} sample)"
    }

    /** A PermissionInfo.protectionLevel as text, e.g. "signature|privileged". Unnamed flags stay in hex. */
    @Suppress("DEPRECATION") // The masks are the only way to split the field before API 28.
    fun protectionText(level: Int): String {
        val base = when (level and PermissionInfo.PROTECTION_MASK_BASE) {
            PermissionInfo.PROTECTION_NORMAL -> "normal"
            PermissionInfo.PROTECTION_DANGEROUS -> "dangerous"
            PermissionInfo.PROTECTION_SIGNATURE -> "signature"
            PermissionInfo.PROTECTION_SIGNATURE_OR_SYSTEM -> "signatureOrSystem"
            PermissionInfo.PROTECTION_INTERNAL -> "internal"
            else -> "base 0x" + Integer.toHexString(level and PermissionInfo.PROTECTION_MASK_BASE)
        }
        val names = listOf(
            PermissionInfo.PROTECTION_FLAG_PRIVILEGED to "privileged",
            PermissionInfo.PROTECTION_FLAG_DEVELOPMENT to "development",
            PermissionInfo.PROTECTION_FLAG_APPOP to "appop",
            PermissionInfo.PROTECTION_FLAG_PRE23 to "pre23",
            PermissionInfo.PROTECTION_FLAG_INSTALLER to "installer",
            PermissionInfo.PROTECTION_FLAG_VERIFIER to "verifier",
            PermissionInfo.PROTECTION_FLAG_PREINSTALLED to "preinstalled",
            PermissionInfo.PROTECTION_FLAG_SETUP to "setup",
            PermissionInfo.PROTECTION_FLAG_INSTANT to "instant",
            PermissionInfo.PROTECTION_FLAG_RUNTIME_ONLY to "runtimeOnly",
        )
        var rest = level and PermissionInfo.PROTECTION_MASK_BASE.inv()
        val parts = mutableListOf(base)
        for ((bit, name) in names) if (rest and bit != 0) {
            parts += name
            rest = rest and bit.inv()
        }
        if (rest != 0) parts += "0x" + Integer.toHexString(rest)
        return parts.joinToString("|")
    }

    /** Text longer than max is cut, and the cut is stated with the full length. */
    fun truncate(text: String, max: Int = 4000): String =
        // The cut steps back one if it would split an emoji or other two-part character in half.
        if (text.length <= max) text
        else text.take(if (text[max - 1].isHighSurrogate()) max - 1 else max) + "\n[first $max of ${text.length} characters]"

    /** 16384 becomes "16384 bytes (16 KiB)". */
    fun pageSizeText(bytes: Long): String = "$bytes bytes (${bytes / 1024} KiB)"

    /** "/proc/self/mounts" becomes "file.proc.self.mounts". */
    fun fileFieldId(path: String): String = "file." + path.trim('/').replace('/', '.')
}
