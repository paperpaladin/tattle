// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.Manifest
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.audioDeviceTypeName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TONE_MS = 1500
private const val RECORD_MS = 3000
private const val RECORD_GRACE_MS = 3000

/** Owns the one AudioTrack a test is playing. Playing again, or leaving, stops and releases the last one. */
private class TrackHolder {
    @Volatile
    private var track: AudioTrack? = null

    fun play(samples: ShortArray, stereo: Boolean, usage: Int, contentType: Int, rate: Int = TONE_SAMPLE_RATE) {
        stop()
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(usage).setContentType(contentType).build())
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(if (stereo) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(samples.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track = t
        t.write(samples, 0, samples.size)
        t.play()
    }

    fun stop() {
        val t = track ?: return
        track = null
        runCatching { t.stop() }
        runCatching { t.release() }
    }
}

/** Left only, right only, then both, from a generated 440 Hz tone. Pass is what the user hears. */
@Composable
internal fun SpeakersTest(finish: Finish) {
    val holder = remember { TrackHolder() }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { holder.stop() } }
    fun tone(left: Float, right: Float) {
        error = try {
            holder.play(sineTone(TONE_SAMPLE_RATE, TONE_MS, TONE_HZ, 2, left, right), true, AudioAttributes.USAGE_MEDIA, AudioAttributes.CONTENT_TYPE_MUSIC)
            null
        } catch (t: Throwable) {
            t.toString()
        }
    }
    TestFrame(stringResource(R.string.hwtest_audio_speakers_help), finish) {
        TextButton(onClick = { tone(1f, 0f) }) { Text(stringResource(R.string.hwtest_audio_left)) }
        TextButton(onClick = { tone(0f, 1f) }) { Text(stringResource(R.string.hwtest_audio_right)) }
        TextButton(onClick = { tone(1f, 1f) }) { Text(stringResource(R.string.hwtest_audio_both)) }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

/**
 * A mono tone on the voice-call stream. On Android 12 and later the communication device is set to the
 * built-in earpiece and cleared afterwards; the audio mode is put back to what it was. A phone that lists
 * no earpiece skips.
 */
@Composable
internal fun EarpieceTest(finish: Finish) {
    val audio = LocalContext.current.getSystemService(AudioManager::class.java)
    val hasEarpiece = audio?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.any { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE } == true
    if (audio == null || !hasEarpiece) {
        UnavailableFrame(stringResource(R.string.hwtest_audio_no_earpiece), finish)
        return
    }
    val holder = remember { TrackHolder() }
    var routed by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val originalMode = remember { audio.mode }
    var changed by remember { mutableStateOf(false) }
    val resources = LocalResources.current
    DisposableEffect(Unit) {
        onDispose {
            holder.stop()
            if (changed) {
                runCatching { if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice() }
                runCatching { audio.mode = originalMode }
            }
        }
    }
    // The route goes in the report: a refused route usually means the tone came from the loudspeaker.
    TestFrame(stringResource(R.string.hwtest_audio_earpiece_help), finish, note = { routed }) {
        TextButton(onClick = {
            error = null
            try {
                changed = true
                routed = if (Build.VERSION.SDK_INT >= 31) {
                    val earpiece = audio.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                    when {
                        earpiece == null -> resources.getString(R.string.hwtest_audio_route_none)
                        audio.setCommunicationDevice(earpiece) -> resources.getString(R.string.hwtest_audio_route_set)
                        else -> resources.getString(R.string.hwtest_audio_route_refused)
                    }
                } else {
                    resources.getString(R.string.hwtest_audio_route_old)
                }
                // Without this mode some phones send the voice-call stream to the loudspeaker.
                runCatching { audio.mode = AudioManager.MODE_IN_COMMUNICATION }
                holder.play(
                    sineTone(TONE_SAMPLE_RATE, TONE_MS, TONE_HZ, 1, 1f, 1f), false,
                    AudioAttributes.USAGE_VOICE_COMMUNICATION, AudioAttributes.CONTENT_TYPE_SPEECH,
                )
            } catch (t: Throwable) {
                error = t.toString()
            }
        }) { Text(stringResource(R.string.hwtest_audio_play_earpiece)) }
        routed?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

/** Each input device, recorded for three seconds in memory and played back. The recording is dropped on leaving. */
@Composable
internal fun MicrophonesTest(finish: Finish) {
    WithPermission(Manifest.permission.RECORD_AUDIO, finish) { MicrophonesBody(finish) }
}

/** The live recorder and the recording, so leaving can stop one and drop the other. */
private class MicHolder {
    @Volatile
    var recorder: AudioRecord? = null

    @Volatile
    var closed = false
    val tracks = TrackHolder()
    fun releaseRecorder() {
        recorder?.let { r ->
            recorder = null
            runCatching { r.stop() }
            runCatching { r.release() }
        }
    }

    fun release() {
        closed = true
        releaseRecorder()
        tracks.stop()
    }
}

@Composable
private fun MicrophonesBody(finish: Finish) {
    val audio = LocalContext.current.getSystemService(AudioManager::class.java)
    val inputs = remember { runCatching { audio?.getDevices(AudioManager.GET_DEVICES_INPUTS)?.toList().orEmpty() }.getOrDefault(emptyList()) }
    if (inputs.isEmpty()) {
        UnavailableFrame(stringResource(R.string.hwtest_audio_no_inputs), finish)
        return
    }
    val hold = remember { MicHolder() }
    val scope = rememberCoroutineScope()
    val status = remember { mutableStateMapOf<Int, String>() }
    val recordedIds = remember { mutableStateListOf<Int>() }
    var busy by remember { mutableStateOf(false) }
    val resources = LocalResources.current
    DisposableEffect(Unit) { onDispose { hold.release() } }

    fun run(device: AudioDeviceInfo) {
        busy = true
        status[device.id] = resources.getString(R.string.hwtest_audio_recording)
        scope.launch {
            val text = try {
                val peak = withContext(Dispatchers.IO) { recordAndPlay(hold, device) }
                if (peak < 0) {
                    resources.getString(R.string.hwtest_audio_silent)
                } else {
                    recordedIds += device.id
                    resources.getString(R.string.hwtest_audio_recorded, peak)
                }
            } catch (t: Throwable) {
                t.toString()
            }
            status[device.id] = text
            busy = false
        }
    }

    TestFrame(
        stringResource(R.string.hwtest_audio_mics_help),
        finish,
        note = { resources.getQuantityString(R.plurals.hwtest_audio_mics_note, inputs.size, recordedIds.distinct().size, inputs.size) },
    ) {
        inputs.forEach { device ->
            Row(Modifier.fillMaxWidth()) {
                TextButton(onClick = { run(device) }, enabled = !busy) {
                    Text(stringResource(R.string.hwtest_audio_record_device, audioDeviceTypeName(device.type), device.productName?.toString().orEmpty()))
                }
            }
            status[device.id]?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** Records [RECORD_MS] from [device], plays it back and returns the loudest sample as a percentage, or -1 when the recording was silence. Blocks. */
private suspend fun recordAndPlay(hold: MicHolder, device: AudioDeviceInfo): Int {
    val rate = TONE_SAMPLE_RATE
    val minimum = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    check(minimum > 0) { "getMinBufferSize returned $minimum" }
    val recorder = AudioRecord.Builder()
        .setAudioSource(MediaRecorder.AudioSource.MIC)
        .setAudioFormat(
            AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build(),
        )
        .setBufferSizeInBytes(minimum * 2)
        .build()
    hold.recorder = recorder
    val samples = ShortArray(rate * RECORD_MS / 1000)
    var read = 0
    // Everything after the recorder exists is inside the try, so a refused route also releases it.
    // Outside, the microphone stayed open, and the next device's recording dropped the only reference to it.
    try {
        // setPreferredDevice is a request: it returns false when the route cannot be made.
        check(recorder.setPreferredDevice(device)) { "setPreferredDevice returned false for ${audioDeviceTypeName(device.type)}" }
        recorder.startRecording()
        // Another app may hold the microphone: the recorder then never starts, and read would return nothing for ever.
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "the microphone did not start recording" }
        val deadline = SystemClock.elapsedRealtime() + RECORD_MS + RECORD_GRACE_MS
        while (read < samples.size && !hold.closed) {
            check(SystemClock.elapsedRealtime() < deadline) { "the recording stalled after $read samples" }
            val n = recorder.read(samples, read, samples.size - read)
            check(n >= 0) { "AudioRecord.read returned $n" }
            read += n
        }
    } finally {
        hold.releaseRecorder()
    }
    // Silence is not played back, and is not reported as a recording.
    if (recordingIsSilent(samples, read)) return -1
    val peak = peakPercent(samples, read)
    // Left mid-recording: do not play the room back out loud after the screen has gone, nor make a track nothing frees.
    if (hold.closed) return peak
    hold.tracks.play(samples.copyOf(read), false, AudioAttributes.USAGE_MEDIA, AudioAttributes.CONTENT_TYPE_SPEECH, rate)
    delay(RECORD_MS.toLong())
    return peak
}
