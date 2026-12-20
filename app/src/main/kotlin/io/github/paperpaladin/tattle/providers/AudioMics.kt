// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.media.AudioManager
import android.media.MicrophoneInfo
import android.os.Build
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val MICS_SOURCE = "AudioManager.getMicrophones()"

/**
 * The microphones the hardware has (API 28). The reference states no permission, and nothing is opened or
 * recorded: this is a description of the capsules. It can throw IOException, which shows as Blocked.
 */
internal fun audioMicFields(context: Context, audio: AudioManager): List<Field> {
    if (Build.VERSION.SDK_INT < 28) {
        return listOf(field("audio.microphones.count", context.getString(R.string.audio_mics_count), MICS_SOURCE, minSdk = 28) { null })
    }
    return audioMicRows(context, audio)
}

@RequiresApi(28)
private fun audioMicRows(context: Context, audio: AudioManager): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val mics = try {
        audio.microphones
    } catch (t: Throwable) {
        return listOf(field("audio.microphones.count", s(R.string.audio_mics_count), MICS_SOURCE) { throw t })
    }
    val rows = mutableListOf<Field>()
    rows += field("audio.microphones.count", s(R.string.audio_mics_count), MICS_SOURCE, stability = Stability.PERMANENT_HARDWARE) {
        FieldValue.Ok(mics.size.toString())
    }
    mics.forEachIndexed { index, m ->
        val prefix = "audio.mic.$index.${m.description.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')}"
        val tag = s(R.string.audio_mic_tag, index, m.description)
        fun row(key: String, label: Int, source: String, read: () -> Any?) =
            field("$prefix.$key", s(R.string.audio_row, s(label), tag), source, stability = Stability.PERMANENT_HARDWARE) { read() }

        rows += row("description", R.string.audio_mic_description, "MicrophoneInfo.getDescription()") { m.description }
        rows += row("id", R.string.audio_mic_id, "MicrophoneInfo.getId()") { m.id }
        rows += row("type", R.string.audio_mic_type, "MicrophoneInfo.getType()") { "${audioDeviceTypeName(m.type)} (${m.type})" }
        rows += row("address", R.string.audio_mic_address, "MicrophoneInfo.getAddress()") { m.address.ifEmpty { null } }
        rows += row("location", R.string.audio_mic_location, "MicrophoneInfo.getLocation()") { audioMicLocationName(m.location) }
        rows += row("group", R.string.audio_mic_group, "MicrophoneInfo.getGroup()") {
            if (m.group == MicrophoneInfo.GROUP_UNKNOWN) FieldValue.Unavailable(s(R.string.audio_not_reported)) else m.group
        }
        rows += row("index_in_group", R.string.audio_mic_index, "MicrophoneInfo.getIndexInTheGroup()") {
            if (m.indexInTheGroup == MicrophoneInfo.INDEX_IN_THE_GROUP_UNKNOWN) FieldValue.Unavailable(s(R.string.audio_not_reported)) else m.indexInTheGroup
        }
        // The docs give the position in metres relative to the device; this is not checked on a device.
        rows += row("position", R.string.audio_mic_position, "MicrophoneInfo.getPosition()") {
            val p = m.position
            if (p.x == MicrophoneInfo.POSITION_UNKNOWN.x) FieldValue.Unavailable(s(R.string.audio_not_reported)) else FieldValue.Ok(audioCoordinate(p.x, p.y, p.z), "m")
        }
        rows += row("orientation", R.string.audio_mic_orientation, "MicrophoneInfo.getOrientation()") {
            val o = m.orientation
            if (o.x == MicrophoneInfo.ORIENTATION_UNKNOWN.x) FieldValue.Unavailable(s(R.string.audio_not_reported)) else audioCoordinate(o.x, o.y, o.z)
        }
        rows += row("frequency_response", R.string.audio_mic_response, "MicrophoneInfo.getFrequencyResponse()") {
            m.frequencyResponse.joinToString("; ") { "${audioNum(it.first)} Hz: ${audioNum(it.second)} dB" }
        }
        rows += row("channel_mapping", R.string.audio_mic_channels, "MicrophoneInfo.getChannelMapping()") {
            m.channelMapping.joinToString("; ") { s(R.string.audio_mic_channel_value, it.first, audioMicChannelMappingName(it.second)) }
        }
        rows += row("sensitivity", R.string.audio_mic_sensitivity, "MicrophoneInfo.getSensitivity()") {
            if (m.sensitivity == MicrophoneInfo.SENSITIVITY_UNKNOWN) FieldValue.Unavailable(s(R.string.audio_not_reported)) else FieldValue.Ok(audioNum(m.sensitivity), "dBFS/Pa")
        }
        rows += row("max_spl", R.string.audio_mic_max_spl, "MicrophoneInfo.getMaxSpl()") {
            if (m.maxSpl == MicrophoneInfo.SPL_UNKNOWN) FieldValue.Unavailable(s(R.string.audio_not_reported)) else FieldValue.Ok(audioNum(m.maxSpl), "dB SPL")
        }
        rows += row("min_spl", R.string.audio_mic_min_spl, "MicrophoneInfo.getMinSpl()") {
            if (m.minSpl == MicrophoneInfo.SPL_UNKNOWN) FieldValue.Unavailable(s(R.string.audio_not_reported)) else FieldValue.Ok(audioNum(m.minSpl), "dB SPL")
        }
        rows += row("directionality", R.string.audio_mic_directionality, "MicrophoneInfo.getDirectionality()") {
            audioMicDirectionalityName(m.directionality)
        }
    }
    return rows
}
