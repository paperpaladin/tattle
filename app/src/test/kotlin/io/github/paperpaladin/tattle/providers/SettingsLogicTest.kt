// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLogicTest {
    private val dstWords = DstWords("clocks forward %s", "clocks back %s", "no change in offset", "%d h", "%d min")

    @Test fun thresholdIsParsedFromTheRefusal() {
        val text = "java.lang.SecurityException: Settings key: <adb_wifi_enabled> is only readable to apps with targetSdkVersion lower than or equal to: 30"
        assertEquals(30, settingsThreshold(text))
        assertNull(settingsThreshold("java.lang.SecurityException: denied"))
    }

    @Test fun keyFilterDropsActionsExtrasAndUris() {
        assertTrue(settingsIsKey("ADB_ENABLED", "adb_enabled"))
        assertFalse(settingsIsKey("ACTION_WIFI_SETTINGS", "android.settings.WIFI_SETTINGS"))
        assertFalse(settingsIsKey("EXTRA_AUTHORITIES", "authorities"))
        assertFalse(settingsIsKey("AUTHORITY", "settings"))
        assertFalse(settingsIsKey("SYS_PROP_SETTING_VERSION", "sys.settings_global_version"))
        assertFalse(settingsIsKey("SOME_URI", "content://settings/global"))
        assertFalse(settingsIsKey("Weird", "x"))
        assertFalse(settingsIsKey("NULLED", null))
    }

    @Test fun sensitiveKeys() {
        assertTrue(settingsIsSensitive("device_name"))
        assertTrue(settingsIsSensitive("default_input_method"))
        assertTrue(settingsIsSensitive("enabled_accessibility_services"))
        assertTrue(settingsIsSensitive("android_id"))
        assertTrue(settingsIsSensitive("location_mode"))
        assertFalse(settingsIsSensitive("window_animation_scale"))
    }

    @Test fun tallyGroupsRefusalsByThreshold() {
        val refusal = { n: Int -> "java.lang.SecurityException: x lower than or equal to: $n" }
        val t = settingsTally(
            listOf(
                SettingsKind.READABLE to null, SettingsKind.READABLE to null, SettingsKind.NULL to null,
                SettingsKind.REFUSED to refusal(31), SettingsKind.REFUSED to refusal(30), SettingsKind.REFUSED to refusal(31),
                SettingsKind.REFUSED to "java.lang.SecurityException: no number", SettingsKind.OTHER_ERROR to "x",
            ),
        )
        assertEquals(2, t.readable)
        assertEquals(1, t.nulls)
        assertEquals(4, t.refused)
        assertEquals(1, t.otherErrors)
        assertEquals("30: 1, 31: 2, none named: 1", settingsThresholdList(t))
    }

    @Test fun classify() {
        assertEquals(SettingsKind.NULL, settingsClassify(true, null))
        assertEquals(SettingsKind.READABLE, settingsClassify(false, null))
        assertEquals(SettingsKind.REFUSED, settingsClassify(false, "java.lang.SecurityException: a"))
        assertEquals(SettingsKind.OTHER_ERROR, settingsClassify(false, "java.lang.IllegalStateException"))
    }

    @Test fun notificationDecoding() {
        assertEquals("priority only", settingsInterruptionFilter(2))
        assertEquals("unrecognised (9)", settingsInterruptionFilter(9))
        assertEquals("calls, alarms", settingsPolicyCategories(8 or 32))
        assertEquals("none", settingsPolicyCategories(0))
        assertEquals("lights, badge", settingsSuppressedEffects(8 or 64))
        assertEquals("starred contacts", settingsPrioritySenders(2))
        assertEquals("high", settingsImportance(4))
    }

    @Test fun roleTable() {
        assertEquals(13, SETTINGS_ROLES.size)
        assertEquals(SETTINGS_ROLES.size, SETTINGS_ROLES.map { it.constant }.toSet().size)
        assertEquals(35, SETTINGS_ROLES.first { it.constant == "ROLE_WALLET" }.since)
        assertTrue(SETTINGS_ROLES.all { it.value == "android.app.role." + it.constant.removePrefix("ROLE_") })
    }

    @Test fun unicodeExtensions() {
        assertEquals(mapOf("fw" to "mon", "mu" to "celsius", "nu" to "latn"), settingsUnicodeExtensions("en-GB-u-fw-mon-mu-celsius-nu-latn"))
        assertEquals(mapOf("ca" to "gregory", "hc" to "h23"), settingsUnicodeExtensions("fr-FR-u-ca-gregory-hc-h23-x-private"))
        assertEquals(mapOf("kn" to "true"), settingsUnicodeExtensions("en-u-kn"))
        assertEquals(emptyMap<String, String>(), settingsUnicodeExtensions("en-US"))
    }

    @Test fun dstTransition() {
        val spring = LocalDateTime.of(2027, 3, 14, 2, 0).toEpochSecond(ZoneOffset.ofHours(-5))
        assertEquals("2027-03-14 02:00 (UTC-05:00), clocks forward 1 h to UTC-04:00", settingsDstTransition(spring, -5 * 3600, -4 * 3600, dstWords))
        val autumn = LocalDateTime.of(2027, 10, 31, 2, 0).toEpochSecond(ZoneOffset.ofHours(1))
        assertEquals("2027-10-31 02:00 (UTC+01:00), clocks back 1 h to UTC+00:00", settingsDstTransition(autumn, 3600, 0, dstWords))
        assertEquals("1970-01-01 05:30 (UTC+05:30), no change in offset to UTC+05:30", settingsDstTransition(0, 19800, 19800, dstWords))
        assertEquals("1970-01-01 00:00 (UTC+00:00), clocks forward 30 min to UTC+00:30", settingsDstTransition(0, 0, 1800, dstWords))
    }

    // Arabic (Egypt) formats %d with Arabic-Indic digits unless the locale is fixed.
    @Test fun dstTransitionKeepsAsciiDigitsInAnyLanguage() {
        val saved = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG"))
            assertEquals("1970-01-01 05:30 (UTC+05:30), no change in offset to UTC+05:30", settingsDstTransition(0, 19800, 19800, dstWords))
        } finally {
            java.util.Locale.setDefault(saved)
        }
    }
}
