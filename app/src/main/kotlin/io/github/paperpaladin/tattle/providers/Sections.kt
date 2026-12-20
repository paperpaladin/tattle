// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section

/** Every tab, in display order. Each provider is one file that returns List<Field>. */
private val providers: List<Triple<String, Int, (Context) -> List<Field>>> = listOf(
    Triple("device", R.string.section_device, ::deviceFields),
    Triple("system", R.string.section_system, ::systemFields),
    Triple("cpu", R.string.section_cpu, ::cpuFields),
    Triple("gpu", R.string.section_gpu, ::gpuFields),
    Triple("memory", R.string.section_memory, ::memoryFields),
    Triple("battery", R.string.section_battery, ::batteryFields),
    Triple("display", R.string.section_display, ::displayFields),
    Triple("camera", R.string.section_camera, ::cameraFields),
    Triple("audio", R.string.section_audio, ::audioFields),
    Triple("codec", R.string.section_codec, ::codecFields),
    Triple("sensor", R.string.section_sensor, ::sensorFields),
    Triple("network", R.string.section_network, ::networkFields),
    Triple("cellular", R.string.section_cellular, ::cellularFields),
    Triple("identifiers", R.string.section_identifiers, ::identifierFields),
    Triple("fingerprint", R.string.section_fingerprint, ::fingerprintFields),
    Triple("web", R.string.section_web, ::webFingerprintFields),
)

/** Runs every provider in order. onSection is called as each one finishes, so the UI can show it early. */
fun loadSections(context: Context, onSection: (Section) -> Unit = {}): List<Section> =
    providers.map { (id, title, provider) -> section(context, id, title, provider).also(onSection) }

// Each read already catches its own failure. This catches a provider that fails outside a read.
private fun section(context: Context, id: String, title: Int, provider: (Context) -> List<Field>): Section {
    val fields = try {
        provider(context)
    } catch (t: Throwable) {
        listOf(Field("$id.provider", context.getString(R.string.provider_failed), FieldValue.Blocked(t.toString()), id))
    }
    return Section(id, context.getString(title), fields)
}
