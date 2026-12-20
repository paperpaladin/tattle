// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

private const val PLAYBACK_SOURCE = "AudioManager.getActivePlaybackConfigurations()"
private const val RECORDING_SOURCE = "AudioManager.getActiveRecordingConfigurations()"

private fun audioDeviceText(d: AudioDeviceInfo?): String? =
    d?.let { "${it.productName.toString().ifEmpty { "no name" }} (${audioDeviceTypeName(it.type)})" }

/**
 * What is playing and recording right now, in any app. The reference states no permission for either list.
 * This is a snapshot taken once: an app can call AudioManager.registerAudioPlaybackCallback() and
 * registerAudioRecordingCallback() and be told whenever another app starts or stops, which is the live part
 * and is not built here. The reference documents no field that names the other app, and the system may reduce
 * what it returns for another app's session, so every value is shown as returned. The public
 * AudioPlaybackConfiguration has no player type getter, so none is shown.
 */
internal fun audioSessionFields(context: Context, audio: AudioManager): List<Field> {
    val rows = mutableListOf<Field>()
    rows += field("audio.sessions.explanation", context.getString(R.string.audio_sessions_explanation_label), "AudioManager.registerAudioPlaybackCallback(), registerAudioRecordingCallback()") {
        context.getString(R.string.explain_audio_sessions)
    }
    rows += if (Build.VERSION.SDK_INT >= 26) {
        audioPlaybackRows(context, audio)
    } else {
        listOf(field("audio.playback.count", context.getString(R.string.audio_playback_count), PLAYBACK_SOURCE, minSdk = 26) { null })
    }
    rows += audioRecordingRows(context, audio)
    return rows
}

@RequiresApi(26)
private fun audioPlaybackRows(context: Context, audio: AudioManager): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val configs = try {
        audio.activePlaybackConfigurations
    } catch (t: Throwable) {
        return listOf(field("audio.playback.count", s(R.string.audio_playback_count), PLAYBACK_SOURCE, sensitive = true) { throw t })
    }
    val rows = mutableListOf<Field>()
    rows += field("audio.playback.count", s(R.string.audio_playback_count), PLAYBACK_SOURCE, sensitive = true) { configs.size.toString() }
    configs.forEachIndexed { index, c ->
        val tag = s(R.string.audio_playback_tag, index)
        val prefix = "audio.playback.$index"
        fun lab(what: Int) = s(R.string.audio_row, s(what), tag)
        val attrs = c.audioAttributes
        rows += field("$prefix.usage", lab(R.string.audio_cfg_usage), "AudioPlaybackConfiguration.getAudioAttributes().getUsage()", sensitive = true) {
            "${audioUsageName(attrs.usage)} (${attrs.usage})"
        }
        rows += field("$prefix.content_type", lab(R.string.audio_cfg_content), "AudioPlaybackConfiguration.getAudioAttributes().getContentType()", sensitive = true) {
            "${audioContentTypeName(attrs.contentType)} (${attrs.contentType})"
        }
        rows += field("$prefix.flags", lab(R.string.audio_cfg_flags), "AudioAttributes.getFlags()", sensitive = true) { "0x" + Integer.toHexString(attrs.flags) }
        rows += field("$prefix.capture_policy", lab(R.string.audio_cfg_capture), "AudioAttributes.getAllowedCapturePolicy()", sensitive = true, minSdk = 29) {
            audioCapturePolicyName(attrs.allowedCapturePolicy)
        }
        rows += field("$prefix.device", lab(R.string.audio_cfg_device), "AudioPlaybackConfiguration.getAudioDeviceInfo()", sensitive = true, minSdk = 31) {
            audioDeviceText(c.audioDeviceInfo)
        }
    }
    return rows
}

private fun audioRecordingRows(context: Context, audio: AudioManager): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val configs = try {
        audio.activeRecordingConfigurations
    } catch (t: Throwable) {
        return listOf(field("audio.recording.count", s(R.string.audio_recording_count), RECORDING_SOURCE, sensitive = true) { throw t })
    }
    val rows = mutableListOf<Field>()
    rows += field("audio.recording.count", s(R.string.audio_recording_count), RECORDING_SOURCE, sensitive = true) { configs.size.toString() }
    configs.forEachIndexed { index, c ->
        val tag = s(R.string.audio_recording_tag, index)
        val prefix = "audio.recording.$index"
        fun lab(what: Int) = s(R.string.audio_row, s(what), tag)
        rows += field("$prefix.client_source", lab(R.string.audio_cfg_client_source), "AudioRecordingConfiguration.getClientAudioSource()", sensitive = true) {
            "${audioSourceName(c.clientAudioSource)} (${c.clientAudioSource})"
        }
        rows += field("$prefix.source", lab(R.string.audio_cfg_source), "AudioRecordingConfiguration.getAudioSource()", sensitive = true, minSdk = 29) {
            "${audioSourceName(c.audioSource)} (${c.audioSource})"
        }
        rows += field("$prefix.session_id", lab(R.string.audio_cfg_session), "AudioRecordingConfiguration.getClientAudioSessionId()", sensitive = true) {
            c.clientAudioSessionId
        }
        rows += field("$prefix.client_format", lab(R.string.audio_cfg_client_format), "AudioRecordingConfiguration.getClientFormat()", sensitive = true) {
            c.clientFormat.let { audioFormatText(it.sampleRate, it.channelMask, it.encoding, false) }
        }
        rows += field("$prefix.format", lab(R.string.audio_cfg_format), "AudioRecordingConfiguration.getFormat()", sensitive = true) {
            c.format.let { audioFormatText(it.sampleRate, it.channelMask, it.encoding, false) }
        }
        rows += field("$prefix.device", lab(R.string.audio_cfg_device), "AudioRecordingConfiguration.getAudioDevice()", sensitive = true) {
            audioDeviceText(c.audioDevice)
        }
        rows += field("$prefix.silenced", lab(R.string.audio_cfg_silenced), "AudioRecordingConfiguration.isClientSilenced()", sensitive = true, minSdk = 29) {
            c.isClientSilenced
        }
        rows += field("$prefix.effects", lab(R.string.audio_cfg_effects), "AudioRecordingConfiguration.getEffects()", sensitive = true, minSdk = 29) {
            c.effects.joinToString("; ") { "${it.name} (${audioEffectTypeName(it.type.toString()) ?: it.type})" }
        }
        rows += field("$prefix.client_effects", lab(R.string.audio_cfg_client_effects), "AudioRecordingConfiguration.getClientEffects()", sensitive = true, minSdk = 29) {
            c.clientEffects.joinToString("; ") { "${it.name} (${audioEffectTypeName(it.type.toString()) ?: it.type})" }
        }
    }
    return rows
}
