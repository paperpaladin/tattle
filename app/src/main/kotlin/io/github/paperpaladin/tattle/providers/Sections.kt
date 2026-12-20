// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section

/** Every tab, in display order. Each provider is one file that returns List<Field>. */
fun loadSections(context: Context): List<Section> = listOf(
    section(context, "device", R.string.section_device, ::deviceFields),
    section(context, "system", R.string.section_system, ::systemFields),
    section(context, "identifiers", R.string.section_identifiers, ::identifierFields),
)

// Each read already catches its own failure. This catches a provider that fails outside a read.
private fun section(context: Context, id: String, title: Int, provider: (Context) -> List<Field>): Section {
    val fields = try {
        provider(context)
    } catch (t: Throwable) {
        listOf(Field("$id.provider", context.getString(R.string.provider_failed), FieldValue.Blocked(t.toString()), id))
    }
    return Section(id, context.getString(title), fields)
}
