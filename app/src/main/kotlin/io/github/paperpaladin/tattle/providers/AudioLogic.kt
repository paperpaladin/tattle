// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.MediaRecorder
import android.media.MicrophoneInfo
import android.media.Spatializer
import android.media.midi.MidiDeviceInfo
import java.security.MessageDigest

// Pure decoding for the audio tab: number to name tables and small formatters. No Context, nothing is read here.
// The constants are inlined by the compiler, so every name below also works for a value an older Android
// would not know. An unknown number is shown with its raw value rather than dropped.

private fun audioUnknown(n: Int) = "unknown ($n)"

fun audioDeviceTypeName(type: Int): String = when (type) {
    AudioDeviceInfo.TYPE_UNKNOWN -> "unknown"
    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "built-in earpiece"
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "built-in speaker"
    AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired headset"
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired headphones"
    AudioDeviceInfo.TYPE_LINE_ANALOG -> "line, analogue"
    AudioDeviceInfo.TYPE_LINE_DIGITAL -> "line, digital"
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO (calls)"
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP (media)"
    AudioDeviceInfo.TYPE_HDMI -> "HDMI"
    AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"
    AudioDeviceInfo.TYPE_USB_DEVICE -> "USB device"
    AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB accessory"
    AudioDeviceInfo.TYPE_DOCK -> "dock"
    AudioDeviceInfo.TYPE_FM -> "FM"
    AudioDeviceInfo.TYPE_BUILTIN_MIC -> "built-in microphone"
    AudioDeviceInfo.TYPE_FM_TUNER -> "FM tuner"
    AudioDeviceInfo.TYPE_TV_TUNER -> "TV tuner"
    AudioDeviceInfo.TYPE_TELEPHONY -> "telephony"
    AudioDeviceInfo.TYPE_AUX_LINE -> "aux line"
    AudioDeviceInfo.TYPE_IP -> "IP"
    AudioDeviceInfo.TYPE_BUS -> "bus"
    AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
    AudioDeviceInfo.TYPE_HEARING_AID -> "hearing aid"
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "built-in speaker (safe)"
    AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "remote submix"
    AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE headset"
    AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE speaker"
    AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI eARC"
    AudioDeviceInfo.TYPE_BLE_BROADCAST -> "Bluetooth LE broadcast"
    AudioDeviceInfo.TYPE_DOCK_ANALOG -> "dock, analogue"
    AudioDeviceInfo.TYPE_MULTICHANNEL_GROUP -> "multichannel group"
    AudioDeviceInfo.TYPE_BLE_CENTRAL -> "Bluetooth LE central"
    AudioDeviceInfo.TYPE_BLE_CENTRAL_BROADCAST -> "Bluetooth LE central broadcast"
    AudioDeviceInfo.TYPE_BLE_HEARING_AID -> "Bluetooth LE hearing aid"
    else -> audioUnknown(type)
}

/** True for the Bluetooth types, whose product name is the name the user gave the headphones. */
fun audioIsBluetooth(type: Int): Boolean = type in setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID,
    AudioDeviceInfo.TYPE_BLE_CENTRAL, AudioDeviceInfo.TYPE_BLE_CENTRAL_BROADCAST, AudioDeviceInfo.TYPE_BLE_HEARING_AID,
)

fun audioEncodingName(encoding: Int): String = when (encoding) {
    AudioFormat.ENCODING_INVALID -> "invalid"
    AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
    AudioFormat.ENCODING_PCM_8BIT -> "PCM 8-bit"
    AudioFormat.ENCODING_PCM_FLOAT -> "PCM float"
    AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit packed"
    AudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit"
    AudioFormat.ENCODING_AC3 -> "Dolby Digital (AC-3)"
    AudioFormat.ENCODING_E_AC3 -> "Dolby Digital Plus (E-AC-3)"
    AudioFormat.ENCODING_E_AC3_JOC -> "Dolby Atmos (E-AC-3 JOC)"
    AudioFormat.ENCODING_DOLBY_TRUEHD -> "Dolby TrueHD"
    AudioFormat.ENCODING_DOLBY_MAT -> "Dolby MAT"
    AudioFormat.ENCODING_AC4 -> "Dolby AC-4"
    AudioFormat.ENCODING_AC4_L4 -> "Dolby AC-4 level 4"
    AudioFormat.ENCODING_DTS -> "DTS"
    AudioFormat.ENCODING_DTS_HD -> "DTS-HD"
    AudioFormat.ENCODING_DTS_HD_MA -> "DTS-HD Master Audio"
    // ENCODING_DTS_UHD (API 31) and ENCODING_DTS_UHD_P1 (API 34) are both 27: one name, listed once.
    AudioFormat.ENCODING_DTS_UHD -> "DTS:X profile 1"
    AudioFormat.ENCODING_DTS_UHD_P2 -> "DTS:X profile 2"
    AudioFormat.ENCODING_MP3 -> "MP3"
    AudioFormat.ENCODING_AAC_LC -> "AAC-LC"
    AudioFormat.ENCODING_AAC_HE_V1 -> "HE-AAC v1"
    AudioFormat.ENCODING_AAC_HE_V2 -> "HE-AAC v2"
    AudioFormat.ENCODING_AAC_ELD -> "AAC-ELD"
    AudioFormat.ENCODING_AAC_XHE -> "xHE-AAC"
    AudioFormat.ENCODING_IEC61937 -> "IEC 61937 passthrough"
    AudioFormat.ENCODING_OPUS -> "Opus"
    AudioFormat.ENCODING_MPEGH_BL_L3 -> "MPEG-H BL L3"
    AudioFormat.ENCODING_MPEGH_BL_L4 -> "MPEG-H BL L4"
    AudioFormat.ENCODING_MPEGH_LC_L3 -> "MPEG-H LC L3"
    AudioFormat.ENCODING_MPEGH_LC_L4 -> "MPEG-H LC L4"
    AudioFormat.ENCODING_DRA -> "DRA"
    AudioFormat.ENCODING_DSD -> "DSD"
    AudioFormat.ENCODING_IAMF_SIMPLE_PROFILE_PCM -> "IAMF simple, PCM"
    AudioFormat.ENCODING_IAMF_SIMPLE_PROFILE_OPUS -> "IAMF simple, Opus"
    AudioFormat.ENCODING_IAMF_SIMPLE_PROFILE_AAC -> "IAMF simple, AAC"
    AudioFormat.ENCODING_IAMF_SIMPLE_PROFILE_FLAC -> "IAMF simple, FLAC"
    AudioFormat.ENCODING_IAMF_BASE_PROFILE_PCM -> "IAMF base, PCM"
    AudioFormat.ENCODING_IAMF_BASE_PROFILE_OPUS -> "IAMF base, Opus"
    AudioFormat.ENCODING_IAMF_BASE_PROFILE_AAC -> "IAMF base, AAC"
    AudioFormat.ENCODING_IAMF_BASE_PROFILE_FLAC -> "IAMF base, FLAC"
    AudioFormat.ENCODING_IAMF_BASE_ENHANCED_PROFILE_PCM -> "IAMF base enhanced, PCM"
    AudioFormat.ENCODING_IAMF_BASE_ENHANCED_PROFILE_OPUS -> "IAMF base enhanced, Opus"
    AudioFormat.ENCODING_IAMF_BASE_ENHANCED_PROFILE_AAC -> "IAMF base enhanced, AAC"
    AudioFormat.ENCODING_IAMF_BASE_ENHANCED_PROFILE_FLAC -> "IAMF base enhanced, FLAC"
    else -> audioUnknown(encoding)
}

/** Encodings whose presence on an HDMI sink means surround sound is possible. */
val audioSurroundEncodings: List<Int> = listOf(
    AudioFormat.ENCODING_AC3, AudioFormat.ENCODING_E_AC3, AudioFormat.ENCODING_E_AC3_JOC, AudioFormat.ENCODING_DOLBY_TRUEHD,
    AudioFormat.ENCODING_DOLBY_MAT, AudioFormat.ENCODING_AC4, AudioFormat.ENCODING_DTS, AudioFormat.ENCODING_DTS_HD,
    AudioFormat.ENCODING_DTS_HD_MA, AudioFormat.ENCODING_DTS_UHD, AudioFormat.ENCODING_DTS_UHD_P2,
    AudioFormat.ENCODING_IEC61937, AudioFormat.ENCODING_MPEGH_BL_L3, AudioFormat.ENCODING_MPEGH_BL_L4,
    AudioFormat.ENCODING_MPEGH_LC_L3, AudioFormat.ENCODING_MPEGH_LC_L4,
)

private val audioOutMasks: List<Pair<Int, String>> = listOf(
    AudioFormat.CHANNEL_OUT_MONO to "mono",
    AudioFormat.CHANNEL_OUT_STEREO to "stereo",
    AudioFormat.CHANNEL_OUT_QUAD to "quad",
    AudioFormat.CHANNEL_OUT_SURROUND to "surround 4.0",
    AudioFormat.CHANNEL_OUT_5POINT1 to "5.1",
    AudioFormat.CHANNEL_OUT_6POINT1 to "6.1",
    AudioFormat.CHANNEL_OUT_7POINT1 to "7.1 (wide)",
    AudioFormat.CHANNEL_OUT_7POINT1_SURROUND to "7.1",
    AudioFormat.CHANNEL_OUT_5POINT1POINT2 to "5.1.2",
    AudioFormat.CHANNEL_OUT_5POINT1POINT4 to "5.1.4",
    AudioFormat.CHANNEL_OUT_7POINT1POINT2 to "7.1.2",
    AudioFormat.CHANNEL_OUT_7POINT1POINT4 to "7.1.4",
    AudioFormat.CHANNEL_OUT_9POINT1POINT4 to "9.1.4",
    AudioFormat.CHANNEL_OUT_9POINT1POINT6 to "9.1.6",
)

private val audioInMasks: List<Pair<Int, String>> = listOf(
    AudioFormat.CHANNEL_IN_MONO to "mono",
    AudioFormat.CHANNEL_IN_STEREO to "stereo",
)

/**
 * A channel position mask. Input and output masks share bit positions with different meanings, so the
 * direction matters. A layout with no common name is shown as its channel count and hex value.
 */
fun audioChannelMaskName(mask: Int, sink: Boolean): String =
    (if (sink) audioOutMasks else audioInMasks).firstOrNull { it.first == mask }?.second
        ?: "${Integer.bitCount(mask)} ch (0x${Integer.toHexString(mask)})"

/** A channel index mask lists channels by index, not position, so only the count is meaningful. */
fun audioIndexMaskName(mask: Int): String = "${Integer.bitCount(mask)} indexed channels (0x${Integer.toHexString(mask)})"

fun audioStreamName(stream: Int): String = when (stream) {
    AudioManager.STREAM_VOICE_CALL -> "voice call"
    AudioManager.STREAM_SYSTEM -> "system"
    AudioManager.STREAM_RING -> "ring"
    AudioManager.STREAM_MUSIC -> "music"
    AudioManager.STREAM_ALARM -> "alarm"
    AudioManager.STREAM_NOTIFICATION -> "notification"
    AudioManager.STREAM_DTMF -> "DTMF"
    AudioManager.STREAM_ACCESSIBILITY -> "accessibility"
    AudioManager.STREAM_ASSISTANT -> "assistant"
    else -> audioUnknown(stream)
}

/** Every stream type the SDK documents. STREAM_ASSISTANT is not in the public list on the reference, so it is left out. */
val audioPublicStreams: List<Int> = listOf(
    AudioManager.STREAM_VOICE_CALL, AudioManager.STREAM_SYSTEM, AudioManager.STREAM_RING, AudioManager.STREAM_MUSIC,
    AudioManager.STREAM_ALARM, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_DTMF, AudioManager.STREAM_ACCESSIBILITY,
)

fun audioModeName(mode: Int): String = when (mode) {
    AudioManager.MODE_NORMAL -> "normal"
    AudioManager.MODE_RINGTONE -> "ringtone"
    AudioManager.MODE_IN_CALL -> "in call"
    AudioManager.MODE_IN_COMMUNICATION -> "in communication"
    AudioManager.MODE_CALL_SCREENING -> "call screening"
    AudioManager.MODE_CALL_REDIRECT -> "call redirect"
    AudioManager.MODE_COMMUNICATION_REDIRECT -> "communication redirect"
    AudioManager.MODE_ASSISTANT_CONVERSATION -> "assistant conversation"
    AudioManager.MODE_INVALID -> "invalid"
    else -> audioUnknown(mode)
}

fun audioRingerName(mode: Int): String = when (mode) {
    AudioManager.RINGER_MODE_SILENT -> "silent"
    AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
    AudioManager.RINGER_MODE_NORMAL -> "normal"
    else -> audioUnknown(mode)
}

fun audioUsageName(usage: Int): String = when (usage) {
    AudioAttributes.USAGE_UNKNOWN -> "unknown"
    AudioAttributes.USAGE_MEDIA -> "media"
    AudioAttributes.USAGE_VOICE_COMMUNICATION -> "voice communication"
    AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING -> "voice communication signalling"
    AudioAttributes.USAGE_ALARM -> "alarm"
    AudioAttributes.USAGE_NOTIFICATION -> "notification"
    AudioAttributes.USAGE_NOTIFICATION_RINGTONE -> "ringtone"
    AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_REQUEST -> "communication request"
    AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT -> "instant message"
    AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_DELAYED -> "delayed message"
    AudioAttributes.USAGE_NOTIFICATION_EVENT -> "notification event"
    AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY -> "accessibility"
    AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE -> "navigation guidance"
    AudioAttributes.USAGE_ASSISTANCE_SONIFICATION -> "sonification"
    AudioAttributes.USAGE_GAME -> "game"
    AudioAttributes.USAGE_ASSISTANT -> "assistant"
    else -> audioUnknown(usage)
}

fun audioContentTypeName(type: Int): String = when (type) {
    AudioAttributes.CONTENT_TYPE_UNKNOWN -> "unknown"
    AudioAttributes.CONTENT_TYPE_SPEECH -> "speech"
    AudioAttributes.CONTENT_TYPE_MUSIC -> "music"
    AudioAttributes.CONTENT_TYPE_MOVIE -> "movie"
    AudioAttributes.CONTENT_TYPE_SONIFICATION -> "sonification"
    else -> audioUnknown(type)
}

fun audioSourceName(source: Int): String = when (source) {
    MediaRecorder.AudioSource.DEFAULT -> "default"
    MediaRecorder.AudioSource.MIC -> "microphone"
    MediaRecorder.AudioSource.VOICE_UPLINK -> "voice call uplink"
    MediaRecorder.AudioSource.VOICE_DOWNLINK -> "voice call downlink"
    MediaRecorder.AudioSource.VOICE_CALL -> "voice call"
    MediaRecorder.AudioSource.CAMCORDER -> "camcorder"
    MediaRecorder.AudioSource.VOICE_RECOGNITION -> "voice recognition"
    MediaRecorder.AudioSource.VOICE_COMMUNICATION -> "voice communication"
    MediaRecorder.AudioSource.REMOTE_SUBMIX -> "remote submix"
    MediaRecorder.AudioSource.UNPROCESSED -> "unprocessed"
    MediaRecorder.AudioSource.VOICE_PERFORMANCE -> "voice performance"
    else -> audioUnknown(source)
}

fun audioCapturePolicyName(policy: Int): String = when (policy) {
    AudioAttributes.ALLOW_CAPTURE_BY_ALL -> "any app may capture"
    AudioAttributes.ALLOW_CAPTURE_BY_SYSTEM -> "system only"
    AudioAttributes.ALLOW_CAPTURE_BY_NONE -> "nobody"
    else -> audioUnknown(policy)
}

fun audioSurroundModeName(mode: Int): String = when (mode) {
    AudioManager.ENCODED_SURROUND_OUTPUT_UNKNOWN -> "unknown"
    AudioManager.ENCODED_SURROUND_OUTPUT_AUTO -> "automatic"
    AudioManager.ENCODED_SURROUND_OUTPUT_NEVER -> "never"
    AudioManager.ENCODED_SURROUND_OUTPUT_ALWAYS -> "always"
    AudioManager.ENCODED_SURROUND_OUTPUT_MANUAL -> "manual"
    else -> audioUnknown(mode)
}

fun audioImmersiveLevelName(level: Int): String = when (level) {
    Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE -> "none"
    Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_MULTICHANNEL -> "multichannel"
    Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_OTHER -> "other"
    else -> audioUnknown(level)
}

/**
 * The AudioManager.DIRECT_PLAYBACK_* result is a bit set, and the gapless value contains the offload bit,
 * so each flag is tested as a whole value.
 */
fun audioDirectSupportName(flags: Int): String {
    if (flags == AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED) return "not supported"
    fun has(flag: Int) = flags and flag == flag
    val parts = buildList {
        if (has(AudioManager.DIRECT_PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED)) {
            add("offload with gapless")
        } else if (has(AudioManager.DIRECT_PLAYBACK_OFFLOAD_SUPPORTED)) {
            add("offload")
        }
        if (has(AudioManager.DIRECT_PLAYBACK_BITSTREAM_SUPPORTED)) add("bitstream")
    }
    return parts.joinToString(", ").ifEmpty { audioUnknown(flags) }
}

/** The AudioManager.PLAYBACK_OFFLOAD_* result (API 31). The gapless value contains the supported bit. */
fun audioOffloadSupportName(flags: Int): String = when {
    flags == AudioManager.PLAYBACK_OFFLOAD_NOT_SUPPORTED -> "not supported"
    flags and AudioManager.PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED == AudioManager.PLAYBACK_OFFLOAD_GAPLESS_SUPPORTED -> "supported with gapless"
    flags and AudioManager.PLAYBACK_OFFLOAD_SUPPORTED != 0 -> "supported"
    else -> audioUnknown(flags)
}

fun audioMixerBehaviorName(behavior: Int): String = when (behavior) {
    AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT -> "default"
    AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT -> "bit perfect"
    else -> audioUnknown(behavior)
}

fun audioMicLocationName(location: Int): String = when (location) {
    MicrophoneInfo.LOCATION_UNKNOWN -> "unknown"
    MicrophoneInfo.LOCATION_MAINBODY -> "main body"
    MicrophoneInfo.LOCATION_MAINBODY_MOVABLE -> "main body, movable"
    MicrophoneInfo.LOCATION_PERIPHERAL -> "peripheral"
    else -> audioUnknown(location)
}

fun audioMicDirectionalityName(value: Int): String = when (value) {
    MicrophoneInfo.DIRECTIONALITY_UNKNOWN -> "unknown"
    MicrophoneInfo.DIRECTIONALITY_OMNI -> "omnidirectional"
    MicrophoneInfo.DIRECTIONALITY_BI_DIRECTIONAL -> "bi-directional"
    MicrophoneInfo.DIRECTIONALITY_CARDIOID -> "cardioid"
    MicrophoneInfo.DIRECTIONALITY_HYPER_CARDIOID -> "hyper-cardioid"
    MicrophoneInfo.DIRECTIONALITY_SUPER_CARDIOID -> "super-cardioid"
    else -> audioUnknown(value)
}

/** MicrophoneInfo.getChannelMapping() gives one of these per channel. */
fun audioMicChannelMappingName(value: Int): String = when (value) {
    MicrophoneInfo.CHANNEL_MAPPING_DIRECT -> "direct"
    MicrophoneInfo.CHANNEL_MAPPING_PROCESSED -> "processed"
    else -> audioUnknown(value)
}

fun audioMidiTypeName(type: Int): String = when (type) {
    MidiDeviceInfo.TYPE_USB -> "USB"
    MidiDeviceInfo.TYPE_VIRTUAL -> "virtual"
    MidiDeviceInfo.TYPE_BLUETOOTH -> "Bluetooth"
    else -> audioUnknown(type)
}

fun audioMidiProtocolName(protocol: Int): String = when (protocol) {
    MidiDeviceInfo.PROTOCOL_UNKNOWN -> "unknown"
    MidiDeviceInfo.PROTOCOL_UMP_USE_MIDI_CI -> "UMP, negotiated with MIDI-CI"
    MidiDeviceInfo.PROTOCOL_UMP_MIDI_1_0_UP_TO_64_BITS -> "UMP MIDI 1.0, up to 64 bits"
    MidiDeviceInfo.PROTOCOL_UMP_MIDI_1_0_UP_TO_64_BITS_AND_JRTS -> "UMP MIDI 1.0, up to 64 bits, with JR timestamps"
    MidiDeviceInfo.PROTOCOL_UMP_MIDI_1_0_UP_TO_128_BITS -> "UMP MIDI 1.0, up to 128 bits"
    MidiDeviceInfo.PROTOCOL_UMP_MIDI_1_0_UP_TO_128_BITS_AND_JRTS -> "UMP MIDI 1.0, up to 128 bits, with JR timestamps"
    MidiDeviceInfo.PROTOCOL_UMP_MIDI_2_0 -> "UMP MIDI 2.0"
    MidiDeviceInfo.PROTOCOL_UMP_MIDI_2_0_AND_JRTS -> "UMP MIDI 2.0, with JR timestamps"
    else -> audioUnknown(protocol)
}

// The standard effect type UUIDs, from the AudioEffect.EFFECT_TYPE_* constants, which are objects and so
// cannot be read in a plain unit test. An effect whose type is not here is shown by its UUID alone.
private val audioEffectTypes: Map<String, String> = mapOf(
    "7b491460-8d4d-11e0-bd61-0002a5d5c51b" to "acoustic echo canceler",
    "0a8abfe0-654c-11e0-ba26-0002a5d5c51b" to "automatic gain control",
    "58b4b260-8e06-11e0-aa8e-0002a5d5c51b" to "noise suppressor",
    "0634f220-ddd4-11db-a0fc-0002a5d5c51b" to "bass boost",
    "37cc2c00-dddd-11db-8577-0002a5d5c51b" to "virtualizer",
    "0bed4300-ddd6-11db-8f34-0002a5d5c51b" to "equalizer",
    "c2e5d5f0-94bd-4763-9cac-4e234d06839e" to "environmental reverb",
    "47382d60-ddd8-11db-bf3a-0002a5d5c51b" to "preset reverb",
    "fe3199be-aed0-413f-87bb-11260eb63cf1" to "loudness enhancer",
    "7261676f-6d75-7369-6364-28e2fd3ac39e" to "dynamics processing",
    "e46b26a0-dddd-11db-8afd-0002a5d5c51b" to "visualizer",
)

fun audioEffectTypeName(uuid: String): String? = audioEffectTypes[uuid.lowercase()]

/** Comma separated names for an int array, or null when it is empty (an empty array means "any"). */
fun audioNames(values: IntArray, name: (Int) -> String): String? =
    values.takeIf { it.isNotEmpty() }?.joinToString(", ") { name(it) }

fun audioIntList(values: IntArray): String? = values.takeIf { it.isNotEmpty() }?.joinToString(", ")

fun audioCoordinate(x: Float, y: Float, z: Float): String = "x ${audioNum(x)}, y ${audioNum(y)}, z ${audioNum(z)}"

/** A float with at most two decimals and no trailing zeros. */
fun audioNum(v: Float): String = "%.2f".format(java.util.Locale.ROOT, v).trimEnd('0').trimEnd('.')

/**
 * An AudioFormat as text. A part the format leaves unset (rate 0, mask 0, invalid encoding) is left out.
 * [sink] picks which channel mask table applies: playback is output, a recording is input.
 */
fun audioFormatText(sampleRate: Int, channelMask: Int, encoding: Int, sink: Boolean): String =
    listOfNotNull(
        encoding.takeIf { it != AudioFormat.ENCODING_INVALID }?.let(::audioEncodingName),
        sampleRate.takeIf { it > 0 }?.let { "$it Hz" },
        channelMask.takeIf { it != 0 }?.let { audioChannelMaskName(it, sink) },
    ).joinToString(", ")

/** SHA-256 over the strings, sorted, one per line. The order of a list the system returns is not stable. */
fun audioSha256(items: List<String>): String =
    MessageDigest.getInstance("SHA-256").digest(items.sorted().joinToString("\n").toByteArray())
        .joinToString("") { "%02x".format(it) }
