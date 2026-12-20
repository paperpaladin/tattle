// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.media.AudioManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

/**
 * Tab 10, audio (the media codecs half of the spec's tab is a separate provider). Only reads state: nothing
 * here records, opens a microphone or plays a sound, and every call is a quick query to the audio service.
 *
 * API levels checked against the SDK 37.2 api-versions.xml in December 2026. Differences from the spec
 * inventory, where the reference is followed:
 * - Per-device haptic playback support does not exist. AudioManager.isHapticPlaybackSupported() is API 29
 *   and takes no device, so it is one row in the state group, not 31 and not per device.
 * - AudioDeviceInfo.getAddress() is API 28.
 * - AudioPlaybackConfiguration has no public player type, so none is shown. It exposes only the audio
 *   attributes and, from API 31, the device.
 * - getSurroundFormats() and getReportedSurroundFormats() are not public; surround support is read from the
 *   HDMI devices' encodings and AudioManager.isSurroundFormatEnabled() (API 31).
 * Additions from the reference and the docs audit: stream volume in dB (28), supported device types (35),
 * ramping ringer (33), audio descriptors and encapsulation modes of each device, the speaker layout (36),
 * the spatialised channel masks (36), clients' recording effects (29).
 */
fun audioFields(context: Context): List<Field> {
    val audio = context.getSystemService(AudioManager::class.java)
        ?: return listOf(
            field("audio.manager", context.getString(R.string.audio_manager), "Context.getSystemService(AudioManager.class)") {
                FieldValue.Unavailable(context.getString(R.string.audio_no_manager))
            },
        )
    return audioDeviceFields(context, audio) + audioMicFields(context, audio) +
        audioPropertyFields(context, audio) + audioStateFields(context, audio) + audioSessionFields(context, audio) +
        audioAdvancedFields(context, audio) + audioAuditRows(context)
}
