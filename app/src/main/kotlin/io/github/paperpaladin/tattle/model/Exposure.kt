// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.model

import java.security.MessageDigest

/** What an app needs before it can read a value, from nothing at all to elevated access. */
enum class Tier { NONE, NORMAL, RUNTIME, SPECIAL, ELEVATED }

fun Access.tier(): Tier = when (this) {
    Access.None -> Tier.NONE
    is Access.NormalPermission -> Tier.NORMAL
    is Access.RuntimePermission -> Tier.RUNTIME
    is Access.SpecialAccess -> Tier.SPECIAL
    Access.Shizuku, Access.Root -> Tier.ELEVATED
}

/** Every field of every section, grouped by tier. Each tier is present, possibly empty. */
fun byTier(sections: List<Section>): Map<Tier, List<Field>> {
    val all = sections.flatMap { it.fields }.groupBy { it.access.tier() }
    return Tier.entries.associateWith { all[it].orEmpty() }
}

/** Which stabilities go into each fingerprint. Each level contains the one before it. */
enum class LabLevel(val keeps: Set<Stability>) {
    HARDWARE(setOf(Stability.PERMANENT_HARDWARE)),
    REINSTALL(HARDWARE.keeps + Stability.UNTIL_FACTORY_RESET + Stability.PER_APP_SIGNING_KEY),
    WITH_SETTINGS(REINSTALL.keeps + Stability.USER_CHANGEABLE),
}

// Rows that are themselves hashes over other rows would count the same data twice.
private fun isDerived(id: String) =
    id.startsWith("fp.hash.") || id.startsWith("web.fingerprint.") || id.startsWith("exposure.")

/**
 * The values a tracker could combine with no permission at all: readable now, needing nothing,
 * and marked as lasting at least as long as the level asks. Sorted by id so the order is fixed.
 */
fun labInputs(sections: List<Section>, level: LabLevel): List<Field> =
    sections.flatMap { it.fields }
        .filter { it.access == Access.None && it.value is FieldValue.Ok && it.stability in level.keeps && !isDerived(it.id) }
        .distinctBy { it.id }
        .sortedBy { it.id }

/** SHA-256 over "id=value" lines. Nothing is stored: the same phone gives the same hash again. */
fun labHash(inputs: List<Field>): String {
    val text = inputs.joinToString("\n") { "${it.id}=${(it.value as FieldValue.Ok).text}" }
    return MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
