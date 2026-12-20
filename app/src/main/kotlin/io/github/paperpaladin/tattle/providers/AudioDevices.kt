// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val DEVICES_SOURCE = "AudioManager.getDevices(GET_DEVICES_ALL)"

/** Built-in devices are part of the hardware; everything else comes and goes with what the user plugs in. */
private fun audioStability(type: Int): Stability = when (type) {
    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_MIC,
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE, AudioDeviceInfo.TYPE_TELEPHONY, AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
    AudioDeviceInfo.TYPE_FM_TUNER, AudioDeviceInfo.TYPE_TV_TUNER, AudioDeviceInfo.TYPE_BUS,
    -> Stability.PERMANENT_HARDWARE
    else -> Stability.USER_CHANGEABLE
}

private fun audioSlug(text: String) = text.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')

/**
 * Every audio input and output the system lists, with no permission. Differences from the spec: the address
 * getter is API 28 (the spec lists no level), and the spec's "haptic playback support per device" has no
 * per-device form in the reference; AudioManager.isHapticPlaybackSupported() is API 29 and in the state group.
 */
internal fun audioDeviceFields(context: Context, audio: AudioManager): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val devices = try {
        // GET_DEVICES_ALL is this same value; lint only accepts the two flags it is made of.
        audio.getDevices(AudioManager.GET_DEVICES_INPUTS or AudioManager.GET_DEVICES_OUTPUTS).toList()
    } catch (t: Throwable) {
        return listOf(field("audio.devices.count", s(R.string.audio_devices_count), DEVICES_SOURCE) { throw t })
    }
    val rows = mutableListOf<Field>()
    rows += field("audio.devices.count", s(R.string.audio_devices_count), DEVICES_SOURCE, stability = Stability.USER_CHANGEABLE) {
        FieldValue.Ok(devices.size.toString())
    }
    rows += field("audio.devices.outputs", s(R.string.audio_devices_outputs), "AudioManager.getDevices(GET_DEVICES_OUTPUTS)", stability = Stability.USER_CHANGEABLE) {
        FieldValue.Ok(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).size.toString())
    }
    rows += field("audio.devices.inputs", s(R.string.audio_devices_inputs), "AudioManager.getDevices(GET_DEVICES_INPUTS)", stability = Stability.USER_CHANGEABLE) {
        FieldValue.Ok(audio.getDevices(AudioManager.GET_DEVICES_INPUTS).size.toString())
    }
    rows += field("audio.devices.bluetooth", s(R.string.audio_devices_bluetooth), "AudioDeviceInfo.getType()", stability = Stability.USER_CHANGEABLE, sensitive = true) {
        FieldValue.Ok(devices.count { audioIsBluetooth(it.type) }.toString())
    }
    rows += field("audio.devices.explanation", s(R.string.audio_devices_explanation_label), "AudioDeviceInfo.getProductName()") {
        s(R.string.explain_audio_devices)
    }
    devices.forEachIndexed { index, d ->
        val type = d.type
        val typeName = audioDeviceTypeName(type)
        val stab = audioStability(type)
        val personal = stab != Stability.PERMANENT_HARDWARE
        val prefix = "audio.device.$index.${audioSlug(typeName)}"
        val tag = s(R.string.audio_device_tag, index, typeName, s(if (d.isSink) R.string.audio_output else R.string.audio_input))
        fun lab(label: Int) = s(R.string.audio_row, s(label), tag)
        // The minSdk must be a literal at each field() call, so the rows that need one are written out in full.
        fun row(key: String, label: Int, source: String, sensitive: Boolean = false, read: () -> Any?) =
            field("$prefix.$key", lab(label), source, stability = stab, sensitive = sensitive) { read() }

        rows += row("type", R.string.audio_dev_type, "AudioDeviceInfo.getType()") { FieldValue.Ok("$typeName ($type)") }
        rows += row("product", R.string.audio_dev_product, "AudioDeviceInfo.getProductName()", sensitive = personal) {
            d.productName.toString().ifEmpty { FieldValue.Unavailable(s(R.string.audio_empty_name)) }
        }
        // The address of a Bluetooth device is its MAC address. Whether an app with no Bluetooth permission
        // receives it, or an empty string, depends on the Android version and the device, so the result is shown as returned.
        rows += field("$prefix.address", lab(R.string.audio_dev_address), "AudioDeviceInfo.getAddress()", stability = stab, sensitive = true, minSdk = 28) {
            d.address.ifEmpty { FieldValue.Unavailable(s(R.string.audio_address_empty)) }
        }
        rows += row("id", R.string.audio_dev_id, "AudioDeviceInfo.getId()") { d.id }
        rows += row("direction", R.string.audio_dev_direction, "AudioDeviceInfo.isSink(), isSource()") {
            s(if (d.isSink) R.string.audio_output else R.string.audio_input)
        }
        rows += row("sample_rates", R.string.audio_dev_rates, "AudioDeviceInfo.getSampleRates()") {
            audioIntList(d.sampleRates)?.let { FieldValue.Ok(it, "Hz") } ?: s(R.string.audio_any)
        }
        rows += row("channel_counts", R.string.audio_dev_counts, "AudioDeviceInfo.getChannelCounts()") {
            audioIntList(d.channelCounts) ?: s(R.string.audio_any)
        }
        rows += row("channel_masks", R.string.audio_dev_masks, "AudioDeviceInfo.getChannelMasks()") {
            audioNames(d.channelMasks) { audioChannelMaskName(it, d.isSink) } ?: s(R.string.audio_any)
        }
        rows += row("channel_index_masks", R.string.audio_dev_index_masks, "AudioDeviceInfo.getChannelIndexMasks()") {
            audioNames(d.channelIndexMasks, ::audioIndexMaskName) ?: s(R.string.audio_none)
        }
        rows += row("encodings", R.string.audio_dev_encodings, "AudioDeviceInfo.getEncodings()") {
            audioNames(d.encodings, ::audioEncodingName) ?: s(R.string.audio_any)
        }
        rows += field("$prefix.profiles", lab(R.string.audio_dev_profiles), "AudioDeviceInfo.getAudioProfiles()", stability = stab, minSdk = 31) {
            d.audioProfiles.map { p ->
                buildString {
                    append(audioEncodingName(p.format))
                    audioIntList(p.sampleRates)?.let { append(", ").append(it).append(" Hz") }
                    audioNames(p.channelMasks) { audioChannelMaskName(it, d.isSink) }?.let { append(", ").append(it) }
                    audioNames(p.channelIndexMasks, ::audioIndexMaskName)?.let { append(", ").append(it) }
                }
            }.joinToString("; ")
        }
        rows += field("$prefix.descriptors", lab(R.string.audio_dev_descriptors), "AudioDeviceInfo.getAudioDescriptors()", stability = stab, minSdk = 31) {
            d.audioDescriptors.map { a ->
                s(R.string.audio_descriptor_value, a.standard, a.encapsulationType, a.descriptor.joinToString("") { "%02x".format(it) })
            }.joinToString("; ")
        }
        rows += field("$prefix.encapsulation_modes", lab(R.string.audio_dev_encap_modes), "AudioDeviceInfo.getEncapsulationModes()", stability = stab, minSdk = 30) {
            audioIntList(d.encapsulationModes)
        }
        rows += field("$prefix.encapsulation_metadata", lab(R.string.audio_dev_encap_meta), "AudioDeviceInfo.getEncapsulationMetadataTypes()", stability = stab, minSdk = 30) {
            audioIntList(d.encapsulationMetadataTypes)
        }
        rows += field("$prefix.speaker_layout", lab(R.string.audio_dev_layout), "AudioDeviceInfo.getSpeakerLayoutChannelMask()", stability = stab, minSdk = 36) {
            audioChannelMaskName(d.speakerLayoutChannelMask, true)
        }
    }
    return rows
}
