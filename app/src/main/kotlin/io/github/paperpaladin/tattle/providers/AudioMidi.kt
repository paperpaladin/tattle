// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val MIDI_SOURCE = "MidiManager.getDevices()"

/**
 * MIDI devices (API 23) and the sticky headset plug broadcast. MidiManager is null on a device without
 * FEATURE_MIDI. Nothing is opened. The serial number of a USB device is an identifier, so it is marked
 * sensitive; the Bluetooth device property is not printed, because it carries the address.
 */
internal fun audioMidiFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val rows = mutableListOf<Field>()
    val user = Stability.USER_CHANGEABLE
    val midi = context.getSystemService(Context.MIDI_SERVICE) as? MidiManager
    if (midi == null) {
        rows += field("audio.midi.count", s(R.string.audio_midi_count), MIDI_SOURCE) { FieldValue.Unavailable(s(R.string.audio_midi_no_service)) }
    } else {
        val devices = try {
            midi.devices.toList()
        } catch (t: Throwable) {
            null.also { rows += field("audio.midi.count", s(R.string.audio_midi_count), MIDI_SOURCE) { throw t } }
        }
        if (devices != null) {
            rows += field("audio.midi.count", s(R.string.audio_midi_count), MIDI_SOURCE, stability = user) { devices.size.toString() }
            rows += field("audio.midi.count_ump", s(R.string.audio_midi_count_ump), "MidiManager.getDevicesForTransport(TRANSPORT_UNIVERSAL_MIDI_PACKETS)", stability = user, minSdk = 33) {
                midi.getDevicesForTransport(MidiManager.TRANSPORT_UNIVERSAL_MIDI_PACKETS).size.toString()
            }
            rows += field("audio.midi.count_byte_stream", s(R.string.audio_midi_count_bytes), "MidiManager.getDevicesForTransport(TRANSPORT_MIDI_BYTE_STREAM)", stability = user, minSdk = 33) {
                midi.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).size.toString()
            }
            devices.forEachIndexed { index, d ->
                val props = d.properties
                val prefix = "audio.midi.device.$index"
                val tag = s(R.string.audio_midi_tag, index, audioMidiTypeName(d.type))
                fun lab(what: Int) = s(R.string.audio_row, s(what), tag)
                fun prop(key: String, what: Int, name: String, sensitive: Boolean = false) =
                    field("$prefix.$key", lab(what), "MidiDeviceInfo.getProperties().getString($name)", stability = user, sensitive = sensitive) {
                        props.getString(name)
                    }
                rows += field("$prefix.type", lab(R.string.audio_midi_type), "MidiDeviceInfo.getType()", stability = user) { "${audioMidiTypeName(d.type)} (${d.type})" }
                rows += prop("manufacturer", R.string.audio_midi_manufacturer, MidiDeviceInfo.PROPERTY_MANUFACTURER)
                rows += prop("product", R.string.audio_midi_product, MidiDeviceInfo.PROPERTY_PRODUCT, sensitive = true)
                rows += prop("name", R.string.audio_midi_name, MidiDeviceInfo.PROPERTY_NAME, sensitive = true)
                rows += prop("version", R.string.audio_midi_version, MidiDeviceInfo.PROPERTY_VERSION)
                rows += prop("serial", R.string.audio_midi_serial, MidiDeviceInfo.PROPERTY_SERIAL_NUMBER, sensitive = true)
                rows += field("$prefix.id", lab(R.string.audio_midi_id), "MidiDeviceInfo.getId()", stability = user) { d.id }
                rows += field("$prefix.inputs", lab(R.string.audio_midi_inputs), "MidiDeviceInfo.getInputPortCount()", stability = user) { d.inputPortCount }
                rows += field("$prefix.outputs", lab(R.string.audio_midi_outputs), "MidiDeviceInfo.getOutputPortCount()", stability = user) { d.outputPortCount }
                rows += field("$prefix.private", lab(R.string.audio_midi_private), "MidiDeviceInfo.isPrivate()", stability = user) { d.isPrivate }
                rows += field("$prefix.protocol", lab(R.string.audio_midi_protocol), "MidiDeviceInfo.getDefaultProtocol()", stability = user, minSdk = 33) {
                    audioMidiProtocolName(d.defaultProtocol)
                }
            }
        }
    }

    // The last ACTION_HEADSET_PLUG broadcast. Passing no receiver reads it and registers nothing.
    val plug = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_HEADSET_PLUG)) }
    val plugSource = "registerReceiver(null, ACTION_HEADSET_PLUG)"
    fun plugRow(key: String, what: Int, read: (Intent) -> Any?) = field("audio.headset.$key", s(what), plugSource, stability = user) {
        val intent = plug.getOrThrow() ?: return@field FieldValue.Unavailable(s(R.string.audio_headset_none))
        read(intent)
    }
    rows += plugRow("state", R.string.audio_headset_state) { if (it.getIntExtra("state", 0) == 1) s(R.string.audio_headset_plugged) else s(R.string.audio_headset_unplugged) }
    rows += plugRow("name", R.string.audio_headset_name) { it.getStringExtra("name") }
    rows += plugRow("microphone", R.string.audio_headset_mic) { it.getIntExtra("microphone", 0) == 1 }
    return rows
}
