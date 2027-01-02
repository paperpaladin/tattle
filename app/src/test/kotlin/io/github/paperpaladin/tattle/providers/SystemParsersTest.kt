// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SystemParsersTest {
    @Test fun getpropLines() = assertEquals(
        mapOf("ro.treble.enabled" to "true", "ro.empty" to "", "ro.odd" to "a]: [b"),
        SystemParsers.parseGetprop("[ro.treble.enabled]: [true]\n[ro.empty]: []\nnot a property\n[ro.odd]: [a]: [b]\n"),
    )

    @Test fun procUptime() {
        assertEquals(12345.67 to 54321.0, SystemParsers.parseProcUptime("12345.67 54321.00\n"))
        assertNull(SystemParsers.parseProcUptime("garbage"))
    }

    @Test fun deepSleepIsElapsedMinusAwake() {
        assertEquals(4_000L, SystemParsers.deepSleepMillis(10_000, 6_000))
        assertEquals(0L, SystemParsers.deepSleepMillis(6_000, 6_001))
    }

    @Test fun bootTime() = assertEquals(1_700_000_000_000L, SystemParsers.bootTimeMillis(1_700_000_060_000L, 60_000))

    @Test fun durations() {
        assertEquals("00:00:59", SystemParsers.formatDuration(59_999))
        assertEquals("1 d 02:03:04", SystemParsers.formatDuration(93_784_000))
    }

    @Test fun caAliasesSplitByPrefix() {
        val (system, user) = SystemParsers.splitCaAliases(listOf("system:b.0", "user:x.0", "system:a.0"))
        assertEquals(listOf("system:a.0", "system:b.0"), system)
        assertEquals(listOf("user:x.0"), user)
        assertEquals("ca.user.x.0", SystemParsers.caFieldId("user:x.0"))
    }

    @Test fun stockDeviceHasNoRootSignals() = assertEquals(
        emptyList<String>(),
        SystemParsers.rootSignals(
            emptyList(), emptyList(), "release-keys",
            mapOf(
                "ro.debuggable" to "0", "ro.secure" to "1", "ro.boot.flash.locked" to "1",
                "ro.boot.vbmeta.device_state" to "locked", "ro.boot.verifiedbootstate" to "green",
            ),
            "1\n",
        ),
    )

    // GrapheneOS on a Pixel: locked bootloader, its own signing key.
    @Test fun ownerSignedSystemIsNamedAsSuchAndNothingElse() = assertEquals(
        listOf("ro.boot.verifiedbootstate=yellow (not the maker's system: one signed with a key the owner installed, and still verified at start)"),
        SystemParsers.rootSignals(
            emptyList(), emptyList(), "release-keys",
            mapOf(
                "ro.debuggable" to "0", "ro.secure" to "1", "ro.boot.flash.locked" to "1",
                "ro.boot.vbmeta.device_state" to "locked", "ro.boot.verifiedbootstate" to "yellow",
            ),
            "1",
        ),
    )

    @Test fun unreadableInputsAreNotSignals() =
        assertEquals(emptyList<String>(), SystemParsers.rootSignals(emptyList(), emptyList(), null, emptyMap(), null))

    @Test fun modifiedDeviceListsEachSignal() = assertEquals(
        listOf(
            "su binary at /system/xbin/su",
            "Magisk trace: /sbin/.magisk",
            "Build.TAGS contains test-keys",
            "ro.debuggable=1",
            "ro.secure=0",
            "ro.boot.flash.locked=0 (bootloader unlocked)",
            "ro.boot.vbmeta.device_state=unlocked",
            "ro.boot.verifiedbootstate=orange (bootloader unlocked, so nothing is verified at start)",
            "SELinux is permissive",
        ),
        SystemParsers.rootSignals(
            listOf("/system/xbin/su"), listOf("/sbin/.magisk"), "dev-keys,test-keys",
            mapOf(
                "ro.debuggable" to "1", "ro.secure" to "0", "ro.boot.flash.locked" to "0",
                "ro.boot.vbmeta.device_state" to "unlocked", "ro.boot.verifiedbootstate" to "orange",
            ),
            "0",
        ),
    )

    @Test fun rootMounts() = assertEquals(
        listOf("magisk /system/bin/su tmpfs ro 0 0"),
        SystemParsers.rootMounts("/dev/block/dm-0 / ext4 ro 0 0\nmagisk /system/bin/su tmpfs ro 0 0\n"),
    )

    @Test fun hostsEntries() {
        val stock = "127.0.0.1       localhost\n::1             ip6-localhost\n"
        assertEquals(emptyList<String>(), SystemParsers.hostsCustomEntries(stock))
        assertEquals(
            listOf("0.0.0.0 ads.example.com", "127.0.0.1 localhost tracker.example"),
            SystemParsers.hostsCustomEntries("$stock# comment\n0.0.0.0 ads.example.com # blocked\n\n127.0.0.1 localhost tracker.example\n"),
        )
    }

    @Test fun emojiLevel() {
        val upTo15 = SystemParsers.EMOJI_PROBES.take(7).map { it.second }.toSet()
        assertEquals("Emoji 15.0 (no glyph for the 15.1, 16.0, 17.0 sample)", SystemParsers.emojiLevel { it in upTo15 })
        assertEquals("Emoji 17.0", SystemParsers.emojiLevel { true })
        assertEquals("older than Emoji 5.0", SystemParsers.emojiLevel { false })
    }

    @Test fun protectionLevels() {
        assertEquals("normal", SystemParsers.protectionText(0))
        assertEquals("dangerous", SystemParsers.protectionText(1))
        assertEquals("signature|privileged", SystemParsers.protectionText(0x12))
        assertEquals("internal|0x4000000", SystemParsers.protectionText(0x4000004))
        assertEquals("signature|development|appop|pre23", SystemParsers.protectionText(0xe2))
    }

    @Test fun truncation() {
        assertEquals("short", SystemParsers.truncate("short", 10))
        assertEquals("abc\n[first 3 of 7 characters]", SystemParsers.truncate("abcdefg", 3))
    }

    @Test fun smallHelpers() {
        assertEquals("16384 bytes (16 KiB)", SystemParsers.pageSizeText(16384))
        assertEquals("file.proc.self.mounts", SystemParsers.fileFieldId("/proc/self/mounts"))
    }

    @Test fun aNegativeDurationCarriesOneSignInFront() {
        assertEquals("-00:00:05", SystemParsers.formatDuration(-5_000))
        assertEquals("-1 d 02:03:04", SystemParsers.formatDuration(-93_784_000))
    }

    @Test fun truncatingNeverSplitsAnEmoji() {
        val cut = SystemParsers.truncate("ab\uD83D\uDE00cd", max = 3)
        assertEquals("ab\n[first 3 of 6 characters]", cut)
    }

    @Test
    fun durationOfLongMinValueDoesNotOverflow() {
        assertEquals("-" + SystemParsers.formatDuration(Long.MAX_VALUE), SystemParsers.formatDuration(Long.MIN_VALUE))
    }
}
