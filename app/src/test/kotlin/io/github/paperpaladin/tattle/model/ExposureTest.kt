// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ExposureTest {
    private fun f(
        id: String,
        value: FieldValue = FieldValue.Ok("v"),
        access: Access = Access.None,
        stability: Stability? = Stability.PERMANENT_HARDWARE,
    ) = Field(id, id, value, "s", access, stability)

    private fun sections(vararg fields: Field) = listOf(Section("s", "S", fields.toList()))

    @Test fun everyAccessHasATier() {
        assertEquals(Tier.NONE, Access.None.tier())
        assertEquals(Tier.NORMAL, Access.NormalPermission("p").tier())
        assertEquals(Tier.RUNTIME, Access.RuntimePermission("p").tier())
        assertEquals(Tier.SPECIAL, Access.SpecialAccess("p").tier())
        assertEquals(Tier.ELEVATED, Access.Shizuku.tier())
        assertEquals(Tier.ELEVATED, Access.Root.tier())
    }

    @Test fun byTierKeepsEmptyTiers() {
        val tiers = byTier(sections(f("a"), f("b", access = Access.Root)))
        assertEquals(Tier.entries.toList(), tiers.keys.toList())
        assertEquals(listOf("a"), tiers.getValue(Tier.NONE).map { it.id })
        assertEquals(emptyList<Field>(), tiers.getValue(Tier.RUNTIME))
    }

    @Test fun labKeepsOnlyReadableNoPermissionStableValues() {
        val s = sections(
            f("hw"),
            f("reset", stability = Stability.UNTIL_FACTORY_RESET),
            f("setting", stability = Stability.USER_CHANGEABLE),
            f("boot", stability = Stability.PER_BOOT),
            f("install", stability = Stability.PER_INSTALL),
            f("untagged", stability = null),
            f("permission", access = Access.RuntimePermission("p")),
            f("refused", value = FieldValue.Blocked("x")),
            f("fp.hash.hardware"),
        )
        assertEquals(listOf("hw"), labInputs(s, LabLevel.HARDWARE).map { it.id })
        assertEquals(listOf("hw", "reset"), labInputs(s, LabLevel.REINSTALL).map { it.id })
        assertEquals(listOf("hw", "reset", "setting"), labInputs(s, LabLevel.WITH_SETTINGS).map { it.id })
    }

    @Test fun hashIgnoresOrderAndFollowsValues() {
        val a = labHash(labInputs(sections(f("x"), f("y")), LabLevel.HARDWARE))
        val b = labHash(labInputs(sections(f("y"), f("x")), LabLevel.HARDWARE))
        val c = labHash(labInputs(sections(f("x"), f("y", FieldValue.Ok("other"))), LabLevel.HARDWARE))
        assertEquals(a, b)
        assertNotEquals(a, c)
        assertEquals(64, a.length)
    }
}
