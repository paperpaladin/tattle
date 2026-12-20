// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Build
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private val audioMediaAttributes: AudioAttributes = AudioAttributes.Builder()
    .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()

// Null when this Android release does not know the encoding: the builder throws "Invalid encoding"
// for one added later, as seen with Opus on Android 10 and E-AC3-JOC on Android 8.
private fun audioFormatOf(encoding: Int, rate: Int, mask: Int): AudioFormat? = try {
    AudioFormat.Builder().setEncoding(encoding).setSampleRate(rate).setChannelMask(mask).build()
} catch (e: IllegalArgumentException) {
    null
}

private fun audioFormatName(f: AudioFormat) = audioFormatText(f.sampleRate, f.channelMask, f.encoding, true)

private fun audioFormatId(f: AudioFormat) = audioEncodingName(f.encoding).lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_') + "_" + f.channelMask

/** Formats the spatializer is asked about: plain PCM at three layouts, then the Dolby formats. */
private val audioSpatialFormats: List<AudioFormat> by lazy {
    listOfNotNull(
        audioFormatOf(AudioFormat.ENCODING_PCM_16BIT, 48000, AudioFormat.CHANNEL_OUT_STEREO),
        audioFormatOf(AudioFormat.ENCODING_PCM_16BIT, 48000, AudioFormat.CHANNEL_OUT_5POINT1),
        audioFormatOf(AudioFormat.ENCODING_PCM_16BIT, 48000, AudioFormat.CHANNEL_OUT_7POINT1_SURROUND),
        audioFormatOf(AudioFormat.ENCODING_E_AC3, 48000, AudioFormat.CHANNEL_OUT_5POINT1),
        audioFormatOf(AudioFormat.ENCODING_E_AC3_JOC, 48000, AudioFormat.CHANNEL_OUT_5POINT1),
    )
}

/** Compressed formats a player might hand to a hardware decoder, for the offload and direct playback questions. */
private val audioOffloadFormats: List<AudioFormat> by lazy {
    listOfNotNull(
        audioFormatOf(AudioFormat.ENCODING_MP3, 44100, AudioFormat.CHANNEL_OUT_STEREO),
        audioFormatOf(AudioFormat.ENCODING_AAC_LC, 48000, AudioFormat.CHANNEL_OUT_STEREO),
        audioFormatOf(AudioFormat.ENCODING_OPUS, 48000, AudioFormat.CHANNEL_OUT_STEREO),
        audioFormatOf(AudioFormat.ENCODING_PCM_16BIT, 48000, AudioFormat.CHANNEL_OUT_STEREO),
        audioFormatOf(AudioFormat.ENCODING_PCM_FLOAT, 48000, AudioFormat.CHANNEL_OUT_STEREO),
    )
}

private val audioDirectFormats: List<AudioFormat> by lazy {
    listOfNotNull(
        audioFormatOf(AudioFormat.ENCODING_AC3, 48000, AudioFormat.CHANNEL_OUT_5POINT1),
        audioFormatOf(AudioFormat.ENCODING_E_AC3, 48000, AudioFormat.CHANNEL_OUT_5POINT1),
        audioFormatOf(AudioFormat.ENCODING_E_AC3_JOC, 48000, AudioFormat.CHANNEL_OUT_5POINT1),
        audioFormatOf(AudioFormat.ENCODING_DOLBY_TRUEHD, 48000, AudioFormat.CHANNEL_OUT_7POINT1_SURROUND),
        audioFormatOf(AudioFormat.ENCODING_DTS, 48000, AudioFormat.CHANNEL_OUT_5POINT1),
        audioFormatOf(AudioFormat.ENCODING_DTS_HD, 48000, AudioFormat.CHANNEL_OUT_7POINT1_SURROUND),
        audioFormatOf(AudioFormat.ENCODING_PCM_16BIT, 48000, AudioFormat.CHANNEL_OUT_5POINT1),
    )
}

/**
 * Spatializer (API 32), offload (29, 31), direct playback (33) and mixer attributes (34). All are queries
 * about what the hardware and policy would do; no track is created. The static AudioManager methods here
 * (isOffloadedPlaybackSupported, getPlaybackOffloadSupport, getDirectPlaybackSupport) need no instance.
 */
internal fun audioAdvancedFields(context: Context, audio: AudioManager): List<Field> {
    val rows = mutableListOf<Field>()
    rows += if (Build.VERSION.SDK_INT >= 32) {
        audioSpatializerRows(context, audio)
    } else {
        listOf(field("audio.spatializer.available", context.getString(R.string.audio_sp_available), "AudioManager.getSpatializer().isAvailable()", minSdk = 32) { null })
    }
    rows += audioOffloadRows(context)
    rows += audioDirectRows(context, audio)
    return rows
}

@RequiresApi(32)
private fun audioSpatializerRows(context: Context, audio: AudioManager): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val sp = audio.spatializer
    val user = Stability.USER_CHANGEABLE
    val rows = mutableListOf<Field>()
    rows += field("audio.spatializer.available", s(R.string.audio_sp_available), "Spatializer.isAvailable()", stability = Stability.PERMANENT_HARDWARE) { sp.isAvailable }
    rows += field("audio.spatializer.enabled", s(R.string.audio_sp_enabled), "Spatializer.isEnabled()", stability = user) { sp.isEnabled }
    rows += field("audio.spatializer.immersive_level", s(R.string.audio_sp_level), "Spatializer.getImmersiveAudioLevel()", stability = Stability.PERMANENT_HARDWARE) {
        sp.immersiveAudioLevel.let { "${audioImmersiveLevelName(it)} ($it)" }
    }
    rows += field("audio.spatializer.head_tracker", s(R.string.audio_sp_head_tracker), "Spatializer.isHeadTrackerAvailable()", stability = user, minSdk = 33) { sp.isHeadTrackerAvailable }
    rows += field("audio.spatializer.channel_masks", s(R.string.audio_sp_masks), "Spatializer.getSpatializedChannelMasks()", stability = Stability.PERMANENT_HARDWARE, minSdk = 36) {
        sp.spatializedChannelMasks.joinToString(", ") { audioChannelMaskName(it, true) }
    }
    for (f in audioSpatialFormats) {
        rows += field(
            "audio.spatializer.can_spatialize.${audioFormatId(f)}", s(R.string.audio_row, s(R.string.audio_sp_can), audioFormatName(f)),
            "Spatializer.canBeSpatialized(AudioAttributes, AudioFormat)", stability = user,
        ) { sp.canBeSpatialized(audioMediaAttributes, f) }
    }
    return rows
}

private fun audioOffloadRows(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val rows = mutableListOf<Field>()
    for (f in audioOffloadFormats) {
        val name = audioFormatName(f)
        val id = audioFormatId(f)
        rows += field(
            "audio.offload.$id.supported", s(R.string.audio_row, s(R.string.audio_off_supported), name),
            "AudioManager.isOffloadedPlaybackSupported(AudioFormat, AudioAttributes)", stability = Stability.PERMANENT_HARDWARE, minSdk = 29,
        ) { AudioManager.isOffloadedPlaybackSupported(f, audioMediaAttributes) }
        rows += field(
            "audio.offload.$id.level", s(R.string.audio_row, s(R.string.audio_off_level), name),
            "AudioManager.getPlaybackOffloadSupport(AudioFormat, AudioAttributes)", stability = Stability.PERMANENT_HARDWARE, minSdk = 31,
        ) { AudioManager.getPlaybackOffloadSupport(f, audioMediaAttributes).let { "${audioOffloadSupportName(it)} ($it)" } }
    }
    return rows
}

private fun audioDirectRows(context: Context, audio: AudioManager): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val hw = Stability.PERMANENT_HARDWARE
    val rows = mutableListOf<Field>()
    for (f in audioDirectFormats) {
        rows += field(
            "audio.direct.${audioFormatId(f)}.support", s(R.string.audio_row, s(R.string.audio_dir_support), audioFormatName(f)),
            "AudioManager.getDirectPlaybackSupport(AudioFormat, AudioAttributes)", stability = hw, minSdk = 33,
        ) { AudioManager.getDirectPlaybackSupport(f, audioMediaAttributes).let { "${audioDirectSupportName(it)} ($it)" } }
    }
    rows += field("audio.direct.profiles", s(R.string.audio_dir_profiles), "AudioManager.getDirectProfilesForAttributes(AudioAttributes)", stability = hw, minSdk = 33) {
        audio.getDirectProfilesForAttributes(audioMediaAttributes).joinToString("; ") { p ->
            buildString {
                append(audioEncodingName(p.format))
                audioIntList(p.sampleRates)?.let { append(", ").append(it).append(" Hz") }
                audioNames(p.channelMasks) { audioChannelMaskName(it, true) }?.let { append(", ").append(it) }
            }
        }
    }
    // Mixer attributes are per output device, and only a device that lists some produces a row.
    val outputs = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
    outputs.forEachIndexed { index, d ->
        rows += field(
            "audio.mixer.$index", s(R.string.audio_row, s(R.string.audio_mixer), "${audioDeviceTypeName(d.type)}, device $index"),
            "AudioManager.getSupportedMixerAttributes(AudioDeviceInfo)", stability = hw, minSdk = 34,
        ) {
            audio.getSupportedMixerAttributes(d).joinToString("; ") {
                "${audioFormatName(it.format)}, ${audioMixerBehaviorName(it.mixerBehavior)}"
            }
        }
    }
    rows += audioSurroundRows(context, audio, outputs)
    return rows
}

/**
 * Surround support as the HDMI sink reports it. getSurroundFormats() is not public API, so the encodings of
 * the HDMI output devices are the source. The result depends on the TV or receiver attached, so it is a
 * fingerprint of the screen the phone is connected to when one is.
 */
private fun audioSurroundRows(context: Context, audio: AudioManager, outputs: List<AudioDeviceInfo>): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val rows = mutableListOf<Field>()
    val hdmi = outputs.filter {
        it.type == AudioDeviceInfo.TYPE_HDMI || it.type == AudioDeviceInfo.TYPE_HDMI_ARC || it.type == AudioDeviceInfo.TYPE_HDMI_EARC
    }
    val encodings = hdmi.flatMap { it.encodings.toList() }.toSet()
    rows += field("audio.surround.hdmi_count", s(R.string.audio_sur_hdmi), "AudioManager.getDevices(GET_DEVICES_OUTPUTS): TYPE_HDMI, TYPE_HDMI_ARC, TYPE_HDMI_EARC", stability = Stability.USER_CHANGEABLE) {
        hdmi.size.toString()
    }
    rows += field("audio.surround.hdmi_encodings", s(R.string.audio_sur_encodings), "AudioDeviceInfo.getEncodings() of the HDMI devices", stability = Stability.USER_CHANGEABLE) {
        if (hdmi.isEmpty()) FieldValue.Unavailable(s(R.string.audio_sur_no_hdmi)) else encodings.sorted().joinToString(", ") { audioEncodingName(it) }
    }
    val named = listOf(
        "atmos" to (R.string.audio_sur_atmos to listOf(AudioFormat.ENCODING_E_AC3_JOC)),
        "truehd" to (R.string.audio_sur_truehd to listOf(AudioFormat.ENCODING_DOLBY_TRUEHD)),
        "dts" to (R.string.audio_sur_dts to listOf(AudioFormat.ENCODING_DTS, AudioFormat.ENCODING_DTS_HD, AudioFormat.ENCODING_DTS_HD_MA, AudioFormat.ENCODING_DTS_UHD, AudioFormat.ENCODING_DTS_UHD_P1, AudioFormat.ENCODING_DTS_UHD_P2)),
    )
    for ((key, pair) in named) {
        rows += field("audio.surround.$key", s(pair.first), "AudioDeviceInfo.getEncodings() of the HDMI devices", stability = Stability.USER_CHANGEABLE) {
            if (hdmi.isEmpty()) {
                FieldValue.Unavailable(s(R.string.audio_sur_no_hdmi))
            } else {
                pair.second.filter { it in encodings }.joinToString(", ") { audioEncodingName(it) }.ifEmpty { s(R.string.audio_sur_not_listed) }
            }
        }
    }
    rows += field("audio.surround.enabled_formats", s(R.string.audio_sur_enabled), "AudioManager.isSurroundFormatEnabled(int)", stability = Stability.USER_CHANGEABLE, minSdk = 31) {
        audioSurroundEncodings.joinToString("; ") { e ->
            val state = try {
                if (audio.isSurroundFormatEnabled(e)) "on" else "off"
            } catch (t: Throwable) {
                t.javaClass.simpleName
            }
            "${audioEncodingName(e)}: $state"
        }
    }
    return rows
}
