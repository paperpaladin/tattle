// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.media.audiofx.AudioEffect
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val EFFECTS_SOURCE = "AudioEffect.queryEffects()"

/**
 * The audio effects installed on the device, from AudioEffect.queryEffects() (API 9, no permission). The list
 * comes from the vendor's audio configuration, so it differs between devices and builds and only changes with
 * a system update: a fingerprint input. Creating an effect, a Visualizer or an Equalizer is out of scope,
 * because that needs an audio session and, for the Visualizer, RECORD_AUDIO.
 */
internal fun audioEffectFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val hw = Stability.PERMANENT_HARDWARE
    val effects = try {
        AudioEffect.queryEffects()?.toList() ?: emptyList()
    } catch (t: Throwable) {
        return listOf(field("audio.effects.count", s(R.string.audio_fx_count), EFFECTS_SOURCE, stability = hw) { throw t })
    }
    // One line per effect, including the type name, so the hash covers every field the system returns.
    val lines = effects.map { "${it.type}|${it.uuid}|${it.name}|${it.implementor}|${it.connectMode}" }
    val rows = mutableListOf<Field>()
    rows += field("audio.effects.count", s(R.string.audio_fx_count), EFFECTS_SOURCE, stability = hw) { effects.size.toString() }
    rows += field("audio.effects.sha256", s(R.string.audio_fx_hash), "AudioEffect.queryEffects(): SHA-256 of the sorted type, uuid, name, implementor and connect mode", stability = hw) {
        audioSha256(lines)
    }
    effects.forEachIndexed { index, e ->
        val typeName = audioEffectTypeName(e.type.toString())
        val slug = e.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        rows += field("audio.effect.$index.$slug", s(R.string.audio_row, s(R.string.audio_fx_effect), e.name), "AudioEffect.Descriptor", stability = hw) {
            s(
                R.string.audio_fx_value, typeName ?: s(R.string.audio_fx_unnamed_type), e.type.toString(), e.uuid.toString(),
                e.implementor, e.connectMode,
            )
        }
    }
    return rows
}
