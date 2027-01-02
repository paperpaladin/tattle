// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import io.github.paperpaladin.tattle.model.Stability
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactionTest {
    private val m = "[redacted]"

    private fun f(id: String, text: String, sensitive: Boolean = false, stability: Stability? = null) =
        Field(id, id, FieldValue.Ok(text), "src", sensitive = sensitive, stability = stability)

    private fun sec(id: String, vararg fields: Field) = Section(id, id, fields.toList())

    private fun text(sections: List<Section>, id: String) =
        (sections.flatMap { it.fields }.first { it.id == id }.value as FieldValue.Ok).text

    @Test
    fun sensitiveFieldIsMaskedByDefault() {
        val out = redact(listOf(sec("identifiers", f("x.android_id", "9774d56d682e549c", sensitive = true))), RedactionLevel.IDENTIFIERS_REDACTED, false)
        val field = out.single().fields.single()
        assertEquals(m, (field.value as FieldValue.Ok).text)
        assertEquals("x.android_id", field.id)
        assertTrue(field.sensitive)
        assertTrue(isRedacted(field, m))
    }

    @Test
    fun cpuinfoSerialLineIsMasked() {
        val out = redact(listOf(sec("system", f("file.proc.cpuinfo", "Hardware\t: X\nSerial\t\t: 0123456789abcdef\nRevision\t: 0001"))), RedactionLevel.SPEC_SHEET, false)
        assertEquals("Hardware\t: X\nSerial\t\t: $m\nRevision\t: 0001", text(out, "file.proc.cpuinfo"))
    }

    @Test
    fun sensitiveFieldIsDroppedFromSpecSheet() {
        val out = redact(listOf(sec("device", f("device.a", "ok"), f("device.serial", "R58M123", sensitive = true))), RedactionLevel.SPEC_SHEET, false)
        assertEquals(listOf("device.a"), out.single().fields.map { it.id })
    }

    @Test
    fun addressesInsidePlainValuesAreMasked() {
        val v = "mac aa:bb:cc:dd:ee:ff ip 192.168.1.20 v6 fe80::1ff:fe23:4567:890a%wlan0 and 2001:db8::1 mail me@example.org end"
        val out = redact(listOf(sec("device", f("device.note", v))), RedactionLevel.IDENTIFIERS_REDACTED, false)
        assertEquals("mac $m ip $m v6 $m and $m mail $m end", text(out, "device.note"))
    }

    @Test
    fun ordinaryValuesSurvive() {
        val values = listOf("12:30:45", "Android 16", "1.2.3", "5.10.43-android12", "1920x1080", "arm64-v8a, armeabi-v7a")
        for (v in values) assertEquals(v, text(redact(listOf(sec("device", f("device.v", v))), RedactionLevel.IDENTIFIERS_REDACTED, false), "device.v"))
    }

    @Test
    fun longDigitRunsAreMaskedOnlyInTelephonyRows() {
        val out = redact(
            listOf(sec("cell", f("cell.basic.imei_sv", "IMEI 356938035643809"), f("cell.basic.n", "ts 1700000000000"))),
            RedactionLevel.IDENTIFIERS_REDACTED,
            false,
        )
        assertEquals("IMEI $m", text(out, "cell.basic.imei_sv"))
        assertEquals("ts 1700000000000", text(out, "cell.basic.n"))
    }

    @Test
    fun personalPrefixesAreMaskedEvenWhenNotTagged() {
        val rows = listOf("id.other.x", "fp.hash.hardware", "exposure.lab.1", "account.type.a", "clipboard.label", "wifi.connection.ssid", "net.if.wlan0.addr", "net.0.wifi.x", "bt.bonded.count", "elevated.ps.top.1")
        val out = redact(listOf(sec("w", *rows.map { f(it, "value") }.toTypedArray())), RedactionLevel.IDENTIFIERS_REDACTED, false)
        for (id in rows) assertEquals(id, m, text(out, id))
    }

    @Test
    fun fullChangesNothing() {
        val sections = listOf(sec("identifiers", f("id.a", "aa:bb:cc:dd:ee:ff", sensitive = true)), sec("apps", f("app.x.y", "1", sensitive = true)))
        assertSame(sections, redact(sections, RedactionLevel.FULL, false))
    }

    @Test
    fun appListIsDroppedByDefaultAndKeptWhenAsked() {
        val sections = listOf(sec("apps", f("app.org.x.version", "1.0", sensitive = true), f("apps.summary.hash_names", "abc"), f("apps.summary.target_sdk", "34")))
        val dropped = redact(sections, RedactionLevel.IDENTIFIERS_REDACTED, false)
        assertEquals(listOf("apps.summary.target_sdk"), dropped.single().fields.map { it.id })
        val kept = redact(sections, RedactionLevel.IDENTIFIERS_REDACTED, true)
        assertEquals(listOf("app.org.x.version", "apps.summary.hash_names", "apps.summary.target_sdk"), kept.single().fields.map { it.id })
        assertEquals("1.0", text(kept, "app.org.x.version"))
    }

    @Test
    fun specSheetDropsSettingsAndIdentifiersSections() {
        val sections = listOf(
            sec("device", f("device.model", "Pixel")),
            sec("settings", f("settings.a", "1")),
            sec("identifiers", f("id.a", "1")),
            sec("network", f("net.a", "1")),
        )
        assertEquals(listOf("device"), redact(sections, RedactionLevel.SPEC_SHEET, true).map { it.id })
    }

    @Test
    fun specSheetDropsUserStateRows() {
        val sections = listOf(sec("battery", f("battery.level", "80", stability = Stability.PER_BOOT), f("display.brightness", "5", stability = Stability.USER_CHANGEABLE), f("battery.design", "4000", stability = Stability.PERMANENT_HARDWARE)))
        assertEquals(listOf("battery.design"), redact(sections, RedactionLevel.SPEC_SHEET, false).single().fields.map { it.id })
    }

    @Test
    fun refusalsKeepTheirStateButLoseAddresses() {
        val blocked = Field("id.a", "a", FieldValue.Blocked("SecurityException at 10.0.0.2"), "src", sensitive = true)
        val needs = Field("id.b", "b", FieldValue.NeedsPermission("p"), "src", sensitive = true)
        val out = redact(listOf(sec("identifiers", blocked, needs)), RedactionLevel.IDENTIFIERS_REDACTED, false).single().fields
        assertEquals(FieldValue.Blocked("SecurityException at $m"), out[0].value)
        assertEquals(FieldValue.NeedsPermission("p"), out[1].value)
    }

    @Test
    fun inputIsNotMutatedAndCountsAdd() {
        val original = listOf(sec("identifiers", f("id.a", "x", sensitive = true), f("app.p.q", "1")))
        val out = redact(original, RedactionLevel.IDENTIFIERS_REDACTED, false)
        assertEquals("x", text(original, "id.a"))
        val c = countFields(original, out, m)
        assertEquals(RedactionCounts(exported = 1, masked = 1, omitted = 1), c)
        assertNull(out.flatMap { it.fields }.firstOrNull { it.id.startsWith("app.") })
    }
}
