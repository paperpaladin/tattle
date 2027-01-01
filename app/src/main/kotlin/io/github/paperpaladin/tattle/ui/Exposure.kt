// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import android.content.res.Resources
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.LabLevel
import io.github.paperpaladin.tattle.model.Section
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.Tier
import io.github.paperpaladin.tattle.model.byTier
import io.github.paperpaladin.tattle.model.labHash
import io.github.paperpaladin.tattle.model.labInputs
import io.github.paperpaladin.tattle.providers.uniqueFieldIds

/**
 * The privacy exposure view: the fingerprint lab, then every value regrouped by what an app needs
 * in order to read it. Built from the same records as the sections, so it reads nothing itself.
 */
fun exposureSections(sections: List<Section>, res: Resources): List<Section> {
    val tiers = byTier(sections).map { (tier, fields) ->
        val readable = fields.count { it.value is FieldValue.Ok }
        val about = Field(
            "exposure.${tier.name.lowercase()}.about",
            res.getString(R.string.exposure_about),
            FieldValue.Ok(res.getQuantityString(tierAbout(tier), fields.size, fields.size, readable, fields.size - readable)),
            res.getString(R.string.exposure_source),
        )
        Section("exposure.${tier.name.lowercase()}", res.getString(tierTitle(tier)), uniqueFieldIds(listOf(about) + fields))
    }
    return listOf(labSection(sections, res)) + tiers
}

private fun labSection(sections: List<Section>, res: Resources): Section {
    fun row(level: LabLevel, label: Int, stability: Stability): Field {
        val inputs = labInputs(sections, level)
        return Field(
            "exposure.lab.${level.name.lowercase()}",
            res.getString(label),
            FieldValue.Ok(res.getQuantityString(R.plurals.lab_value, inputs.size, labHash(inputs), inputs.size)),
            res.getString(R.string.lab_source, level.keeps.joinToString(", ") { it.name }),
            stability = stability,
            sensitive = true,
        )
    }
    val reinstall = labInputs(sections, LabLevel.REINSTALL)
    // Which sections the fingerprint draws on most, by the first part of the field id.
    val makeup = reinstall.groupingBy { it.id.substringBefore('.') }.eachCount()
        .entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${it.value}" }
    return Section(
        "exposure.lab",
        res.getString(R.string.lab_title),
        listOf(
            Field("exposure.lab.how", res.getString(R.string.lab_how), FieldValue.Ok(res.getString(R.string.lab_how_text)), res.getString(R.string.exposure_source)),
            row(LabLevel.HARDWARE, R.string.lab_hardware, Stability.PERMANENT_HARDWARE),
            row(LabLevel.REINSTALL, R.string.lab_reinstall, Stability.UNTIL_FACTORY_RESET),
            row(LabLevel.WITH_SETTINGS, R.string.lab_settings, Stability.USER_CHANGEABLE),
            Field(
                "exposure.lab.makeup", res.getString(R.string.lab_makeup),
                if (makeup.isEmpty()) FieldValue.Unavailable(res.getString(R.string.lab_no_inputs)) else FieldValue.Ok(makeup),
                res.getString(R.string.exposure_source),
            ),
        ),
    )
}

private fun tierTitle(tier: Tier): Int = when (tier) {
    Tier.NONE -> R.string.tier_none
    Tier.NORMAL -> R.string.tier_normal
    Tier.RUNTIME -> R.string.tier_runtime
    Tier.SPECIAL -> R.string.tier_special
    Tier.ELEVATED -> R.string.tier_elevated
}

private fun tierAbout(tier: Tier): Int = when (tier) {
    Tier.NONE -> R.plurals.tier_none_about
    Tier.NORMAL -> R.plurals.tier_normal_about
    Tier.RUNTIME -> R.plurals.tier_runtime_about
    Tier.SPECIAL -> R.plurals.tier_special_about
    Tier.ELEVATED -> R.plurals.tier_elevated_about
}
