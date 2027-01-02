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

/**
 * The audio state any app can read with no permission. None of these reads needs MODIFY_AUDIO_SETTINGS,
 * which only the setters do. Volumes, ringer mode and the routing flags are changed by the user, so they
 * are marked user changeable. isMusicActive and the communication device show what the user is doing now,
 * so they are marked sensitive.
 */
@Suppress("DEPRECATION")
internal fun audioStateFields(context: Context, audio: AudioManager): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val rows = mutableListOf<Field>()
    val user = Stability.USER_CHANGEABLE

    for (stream in audioPublicStreams) {
        val name = audioStreamName(stream)
        val id = "audio.volume.${name.lowercase().replace(' ', '_')}"
        fun label(what: Int) = s(R.string.audio_row, s(what), name)
        rows += field("$id.current", label(R.string.audio_vol_current), "AudioManager.getStreamVolume($stream)", stability = user) {
            FieldValue.Ok(audio.getStreamVolume(stream).toString(), s(R.string.audio_unit_steps))
        }
        rows += field("$id.min", label(R.string.audio_vol_min), "AudioManager.getStreamMinVolume($stream)", minSdk = 28) {
            FieldValue.Ok(audio.getStreamMinVolume(stream).toString(), s(R.string.audio_unit_steps))
        }
        rows += field("$id.max", label(R.string.audio_vol_max), "AudioManager.getStreamMaxVolume($stream)") {
            FieldValue.Ok(audio.getStreamMaxVolume(stream).toString(), s(R.string.audio_unit_steps))
        }
        rows += field("$id.muted", label(R.string.audio_vol_muted), "AudioManager.isStreamMute($stream)", stability = user) {
            audio.isStreamMute(stream)
        }
        // The gain for the current step on the built-in speaker. The curve is set by the manufacturer.
        rows += field("$id.db", label(R.string.audio_vol_db), "AudioManager.getStreamVolumeDb($stream, index, TYPE_BUILTIN_SPEAKER)", stability = user, minSdk = 28) {
            FieldValue.Ok(audioNum(audio.getStreamVolumeDb(stream, audio.getStreamVolume(stream), AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)), "dB")
        }
    }

    rows += field("audio.state.ringer_mode", s(R.string.audio_st_ringer), "AudioManager.getRingerMode()", stability = user) {
        audio.ringerMode.let { "${audioRingerName(it)} ($it)" }
    }
    rows += field("audio.state.mode", s(R.string.audio_st_mode), "AudioManager.getMode()", stability = user) {
        audio.mode.let { "${audioModeName(it)} ($it)" }
    }
    rows += field("audio.state.music_active", s(R.string.audio_st_music_active), "AudioManager.isMusicActive()", sensitive = true) { audio.isMusicActive }
    rows += field("audio.state.speakerphone", s(R.string.audio_st_speakerphone), "AudioManager.isSpeakerphoneOn()", stability = user) { audio.isSpeakerphoneOn }
    rows += field("audio.state.communication_device", s(R.string.audio_st_comm_device), "AudioManager.getCommunicationDevice()", stability = user, sensitive = true, minSdk = 31) {
        audio.communicationDevice?.let { "${it.productName} (${audioDeviceTypeName(it.type)})" }
    }
    rows += field("audio.state.communication_devices", s(R.string.audio_st_comm_devices), "AudioManager.getAvailableCommunicationDevices()", stability = user, sensitive = true, minSdk = 31) {
        audio.availableCommunicationDevices.joinToString("; ") { "${it.productName} (${audioDeviceTypeName(it.type)})" }
    }
    rows += field("audio.state.sco_available_off_call", s(R.string.audio_st_sco_off_call), "AudioManager.isBluetoothScoAvailableOffCall()", stability = Stability.PERMANENT_HARDWARE) {
        audio.isBluetoothScoAvailableOffCall
    }
    rows += field("audio.state.sco_on", s(R.string.audio_st_sco_on), "AudioManager.isBluetoothScoOn()", stability = user) { audio.isBluetoothScoOn }
    rows += field("audio.state.microphone_mute", s(R.string.audio_st_mic_mute), "AudioManager.isMicrophoneMute()", stability = user) { audio.isMicrophoneMute }
    rows += field("audio.state.volume_fixed", s(R.string.audio_st_volume_fixed), "AudioManager.isVolumeFixed()", stability = Stability.PERMANENT_HARDWARE) { audio.isVolumeFixed }
    rows += field("audio.state.call_screening", s(R.string.audio_st_call_screening), "AudioManager.isCallScreeningModeSupported()", stability = Stability.PERMANENT_HARDWARE, minSdk = 30) {
        audio.isCallScreeningModeSupported
    }
    rows += field("audio.state.capture_policy", s(R.string.audio_st_capture_policy), "AudioManager.getAllowedCapturePolicy()", stability = user, minSdk = 29) {
        audio.allowedCapturePolicy.let { "${audioCapturePolicyName(it)} ($it)" }
    }
    rows += field("audio.state.surround_mode", s(R.string.audio_st_surround_mode), "AudioManager.getEncodedSurroundMode()", stability = user, minSdk = 31) {
        audio.encodedSurroundMode.let { "${audioSurroundModeName(it)} ($it)" }
    }
    rows += field("audio.state.ramping_ringer", s(R.string.audio_st_ramping), "AudioManager.isRampingRingerEnabled()", stability = user, minSdk = 33) {
        audio.isRampingRingerEnabled
    }
    rows += field("audio.state.haptic_playback", s(R.string.audio_st_haptic), "AudioManager.isHapticPlaybackSupported()", stability = Stability.PERMANENT_HARDWARE, minSdk = 29) {
        AudioManager.isHapticPlaybackSupported()
    }
    rows += field("audio.state.supported_output_types", s(R.string.audio_st_supported_types), "AudioManager.getSupportedDeviceTypes(GET_DEVICES_OUTPUTS)", stability = Stability.PERMANENT_HARDWARE, minSdk = 35) {
        audio.getSupportedDeviceTypes(AudioManager.GET_DEVICES_OUTPUTS).sorted().joinToString(", ") { audioDeviceTypeName(it) }
    }
    rows += field("audio.state.supported_input_types", s(R.string.audio_st_supported_in_types), "AudioManager.getSupportedDeviceTypes(GET_DEVICES_INPUTS)", stability = Stability.PERMANENT_HARDWARE, minSdk = 35) {
        audio.getSupportedDeviceTypes(AudioManager.GET_DEVICES_INPUTS).sorted().joinToString(", ") { audioDeviceTypeName(it) }
    }
    return rows
}
