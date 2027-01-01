// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldTest {
    private fun value(minSdk: Int = 0, sdkInt: Int = 37, read: () -> Any?) =
        field("t.id", "Label", "source()", minSdk = minSdk, sdkInt = sdkInt, read = read).value

    @Test fun okValue() = assertEquals(FieldValue.Ok("Pixel"), value { "Pixel" })

    @Test fun nullIsUnavailable() = assertEquals(FieldValue.Unavailable("null"), value { null })

    @Test fun emptyIsUnavailable() {
        assertEquals(FieldValue.Unavailable("empty"), value { "" })
        assertEquals(FieldValue.Unavailable("empty"), value { emptyArray<String>() })
    }

    @Test fun arrayIsJoined() = assertEquals(FieldValue.Ok("arm64-v8a, x86_64"), value { arrayOf("arm64-v8a", "x86_64") })

    @Test fun exceptionIsBlockedWithExactText() = assertEquals(
        FieldValue.Blocked("java.lang.SecurityException: getSerial: no access"),
        value { throw SecurityException("getSerial: no access") },
    )

    @Test fun errorIsBlockedToo() = assertEquals(
        FieldValue.Blocked("java.lang.NoSuchMethodError: gone"),
        value { throw NoSuchMethodError("gone") },
    )

    @Test fun olderSdkIsUnsupportedAndReadIsNotRun() = assertEquals(
        FieldValue.Unsupported(31),
        value(minSdk = 31, sdkInt = 26) { error("must not run") },
    )

    @Test fun readMayReturnFieldValue() =
        assertEquals(FieldValue.NeedsPermission("p"), value { FieldValue.NeedsPermission("p") })

    @Test fun groupsByFirstSegmentOrBySecondWhenAllShareTheFirst() {
        fun f(id: String) = Field(id, id, FieldValue.Ok("v"), "s")
        val mixed = listOf(f("prop.a"), f("build.x"), f("prop.b"))
        assertEquals(listOf("prop", "build"), groupFields(mixed).map { it.first })
        assertEquals(2, groupFields(mixed).first().second.size)
        val shared = listOf(f("id.mac.wifi"), f("id.mac.bt"), f("id.android_id"))
        assertEquals(listOf("id.mac", "id.android_id"), groupFields(shared).map { it.first })
        // A group over the limit is split one level deeper; a small one is left whole.
        val big = listOf(
            f("settings.global.a"), f("settings.global.b"), f("settings.secure.c"), f("settings.secure.d"), f("locale.x"),
        )
        assertEquals(listOf("settings.global", "settings.secure", "locale"), groupFields(big, splitAbove = 2).map { it.first })
        assertEquals(listOf("settings", "locale"), groupFields(big, splitAbove = 4).map { it.first })
        // Single rows are not each given a group of their own.
        val flat = listOf(f("permissions.a"), f("permissions.b"), f("permissions.c"), f("other.x"))
        assertEquals(listOf("permissions", "other"), groupFields(flat, splitAbove = 2).map { it.first })
    }

    @Test fun eachInstalledAppIsItsOwnGroup() {
        fun f(id: String) = Field(id, id, FieldValue.Ok("v"), "s")
        val apps = listOf("apps.summary.count", "app.list") +
            listOf("com.example.mail", "com.example.maps", "org.fdroid.fdroid").flatMap { p -> listOf("app.$p.version", "app.$p.installer") }
        assertEquals(
            listOf("apps", "app", "app.com.example.mail", "app.com.example.maps", "app.org.fdroid.fdroid"),
            groupFields(apps.map(::f), splitAbove = 2).map { it.first },
        )
    }

    @Test fun searchMatchesLabelValueIdAndSource() {
        val a = Field("build.model", "Model", FieldValue.Ok("Pixel 9"), "Build.MODEL")
        val b = Field("build.serial", "Serial", FieldValue.Blocked("x"), "Build.getSerial()")
        val sections = listOf(Section("device", "Device", listOf(a, b)), Section("other", "Other", listOf(b)))
        assertEquals(listOf(a), search(sections, "pixel").single().fields)
        assertEquals(2, search(sections, "getserial").size)
        assertEquals(emptyList<Section>(), search(sections, "nothing"))
        assertEquals(sections, search(sections, "  "))
    }

    @Test fun absentIsUnavailableNotBlocked() {
        assertEquals(FieldValue.Unavailable("no such service"), field("x", "X", "src") { throw Absent("no such service") }.value)
        assertTrue(field("x", "X", "src") { throw IllegalStateException("refused") }.value is FieldValue.Blocked)
    }

    @Test fun searchIgnoresCaseButNeverMatchesAcrossTwoTexts() {
        val s = listOf(Section("s", "S", listOf(Field("a.b", "Thermal", FieldValue.Ok("Cool"), "src"))))
        assertEquals(1, search(s, "THERM").single().fields.size)
        assertEquals(1, search(s, "cool").single().fields.size)
        // "thermal" then "a.b": no field holds "mala".
        assertTrue(search(s, "mala").isEmpty())
        assertTrue(search(s, "ala.b").isEmpty())
    }

    @Test fun aLongerQueryNarrowsAndAShorterOneWidensAgain() {
        val idx = SearchIndex(listOf(Section("s", "S", listOf(
            Field("a", "thermal zone", FieldValue.Ok("1"), "x"),
            Field("b", "battery", FieldValue.Ok("2"), "x"),
            Field("c", "theme", FieldValue.Ok("3"), "x"),
        ))))
        assertEquals(listOf("a", "c"), idx.search("the").single().fields.map { it.id })
        assertEquals(listOf("a"), idx.search("therm").single().fields.map { it.id })
        assertEquals(listOf("a", "c"), idx.search("the").single().fields.map { it.id })
        assertEquals(listOf("a", "b", "c"), idx.search("t").single().fields.map { it.id })
    }
}
