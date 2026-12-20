// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private val audioBufferRates = listOf(44100, 48000)

private val audioRecordRates = listOf(8000, 16000, 44100, 48000)

/**
 * Hardware properties, system features and buffer sizes. The output sample rate and frames per buffer are
 * hardware fingerprint inputs: a tracker can read them with no permission. The minimum buffer sizes come from
 * static getMinBufferSize() calls, which query the audio service and open neither a track nor a microphone,
 * and AudioRecord.getMinBufferSize() needs no RECORD_AUDIO.
 *
 * The spec's "telephony audio" feature has no counterpart in the reference: the only telephony features are
 * FEATURE_TELEPHONY and FEATURE_TELEPHONY_CALLING (33), which are shown instead. FEATURE_AUDIO_SPATIAL_HEADTRACKING_LOW_LATENCY (36)
 * is added.
 */
internal fun audioPropertyFields(context: Context, audio: AudioManager): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val pm = context.packageManager
    val rows = mutableListOf<Field>()

    fun property(id: String, label: Int, key: String, unit: String? = null) = field(
        "audio.property.$id", s(label), "AudioManager.getProperty($key)", stability = Stability.PERMANENT_HARDWARE,
    ) {
        // A missing property is null, which shows as unavailable. The two ultrasound and unprocessed ones are "true" or absent.
        audio.getProperty(key)?.let { FieldValue.Ok(it, unit) }
    }
    rows += property("output_sample_rate", R.string.audio_prop_rate, AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE, "Hz")
    rows += property("output_frames_per_buffer", R.string.audio_prop_frames, AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER, "frames")
    rows += property("mic_near_ultrasound", R.string.audio_prop_mic_ultrasound, AudioManager.PROPERTY_SUPPORT_MIC_NEAR_ULTRASOUND)
    rows += property("speaker_near_ultrasound", R.string.audio_prop_speaker_ultrasound, AudioManager.PROPERTY_SUPPORT_SPEAKER_NEAR_ULTRASOUND)
    rows += property("unprocessed_source", R.string.audio_prop_unprocessed, AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED)

    fun feature(id: String, label: Int, name: String) = field(
        "audio.feature.$id", s(label), "PackageManager.hasSystemFeature($name)", stability = Stability.PERMANENT_HARDWARE,
    ) { pm.hasSystemFeature(name) }
    rows += feature("low_latency", R.string.audio_feat_low_latency, PackageManager.FEATURE_AUDIO_LOW_LATENCY)
    rows += feature("pro", R.string.audio_feat_pro, PackageManager.FEATURE_AUDIO_PRO)
    rows += feature("midi", R.string.audio_feat_midi, PackageManager.FEATURE_MIDI)
    rows += feature("output", R.string.audio_feat_output, PackageManager.FEATURE_AUDIO_OUTPUT)
    rows += feature("microphone", R.string.audio_feat_microphone, PackageManager.FEATURE_MICROPHONE)
    rows += feature("telephony", R.string.audio_feat_telephony, PackageManager.FEATURE_TELEPHONY)
    rows += field("audio.feature.telephony_calling", s(R.string.audio_feat_calling), "PackageManager.hasSystemFeature(FEATURE_TELEPHONY_CALLING)", stability = Stability.PERMANENT_HARDWARE, minSdk = 33) {
        pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_CALLING)
    }
    rows += field("audio.feature.spatial_headtracking", s(R.string.audio_feat_headtracking), "PackageManager.hasSystemFeature(FEATURE_AUDIO_SPATIAL_HEADTRACKING_LOW_LATENCY)", stability = Stability.PERMANENT_HARDWARE, minSdk = 36) {
        pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_SPATIAL_HEADTRACKING_LOW_LATENCY)
    }

    for (stream in audioPublicStreams) {
        rows += field(
            "audio.native_rate.${audioStreamName(stream).lowercase().replace(' ', '_')}", s(R.string.audio_row, s(R.string.audio_native_rate), audioStreamName(stream)),
            "AudioTrack.getNativeOutputSampleRate($stream)", stability = Stability.PERMANENT_HARDWARE,
        ) { FieldValue.Ok(AudioTrack.getNativeOutputSampleRate(stream).toString(), "Hz") }
    }

    fun bufferText(size: Int): FieldValue = when {
        size > 0 -> FieldValue.Ok(size.toString(), "bytes")
        size == AudioTrack.ERROR_BAD_VALUE -> FieldValue.Unavailable(s(R.string.audio_buffer_bad))
        else -> FieldValue.Unavailable(s(R.string.audio_buffer_error, size))
    }
    for (rate in audioBufferRates) {
        for (mask in listOf(AudioFormat.CHANNEL_OUT_MONO, AudioFormat.CHANNEL_OUT_STEREO)) {
            for (enc in listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_FLOAT)) {
                val name = "${audioChannelMaskName(mask, true)}, ${audioEncodingName(enc)}, $rate Hz"
                rows += field(
                    "audio.track_buffer.$rate.${audioChannelMaskName(mask, true)}.${if (enc == AudioFormat.ENCODING_PCM_FLOAT) "float" else "pcm16"}",
                    s(R.string.audio_row, s(R.string.audio_track_buffer), name), "AudioTrack.getMinBufferSize($rate, $mask, $enc)",
                    stability = Stability.PERMANENT_HARDWARE,
                ) { bufferText(AudioTrack.getMinBufferSize(rate, mask, enc)) }
            }
        }
    }
    for (rate in audioRecordRates) {
        val name = "${audioChannelMaskName(AudioFormat.CHANNEL_IN_MONO, false)}, ${audioEncodingName(AudioFormat.ENCODING_PCM_16BIT)}, $rate Hz"
        rows += field(
            "audio.record_buffer.$rate.mono.pcm16", s(R.string.audio_row, s(R.string.audio_record_buffer), name),
            "AudioRecord.getMinBufferSize($rate, CHANNEL_IN_MONO, ENCODING_PCM_16BIT)", stability = Stability.PERMANENT_HARDWARE,
        ) { bufferText(AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)) }
    }
    return rows
}
