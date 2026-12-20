// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the constants are plain ints and are safe to use on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraExtensionCharacteristics
import android.hardware.camera2.CameraManager
import android.media.CamcorderProfile
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field

private val extensionNames = listOf(
    "automatic" to CameraExtensionCharacteristics.EXTENSION_AUTOMATIC,
    "bokeh" to CameraExtensionCharacteristics.EXTENSION_BOKEH,
    "hdr" to CameraExtensionCharacteristics.EXTENSION_HDR,
    "night" to CameraExtensionCharacteristics.EXTENSION_NIGHT,
    // EXTENSION_FACE_RETOUCH is API 33 and replaces EXTENSION_BEAUTY, which has the same value.
    "face_retouch" to CameraExtensionCharacteristics.EXTENSION_FACE_RETOUCH,
)

private val extensionLabels = mapOf(
    "automatic" to R.string.cam_ext_automatic, "bokeh" to R.string.cam_ext_bokeh, "hdr" to R.string.cam_ext_hdr,
    "night" to R.string.cam_ext_night, "face_retouch" to R.string.cam_ext_face_retouch,
)

/**
 * Camera extensions (API 31): which vendor modes the camera supports through the extension API, with the
 * still-capture (JPEG) and preview sizes for each. Reading them asks the vendor's extension service and
 * does not open the camera. A device without an extension implementation answers with an empty list.
 * Extension support of physical cameras is not asked, because the API takes listed camera ids only.
 */
// NewApi: the lazy value and sizesOf run only from rows gated at API 31, which lint cannot see through the local lambdas.
@SuppressLint("NewApi")
internal fun CameraRows.extensionRows(manager: CameraManager, cameraId: String): List<Field> {
    val supported = lazy(LazyThreadSafetyMode.NONE) {
        manager.getCameraExtensionCharacteristics(cameraId).supportedExtensions
    }
    fun sizesOf(extension: Int): String {
        val ext = manager.getCameraExtensionCharacteristics(cameraId)
        val still = ext.getExtensionSupportedSizes(extension, ImageFormat.JPEG).map { it.width to it.height }
        val preview = ext.getExtensionSupportedSizes(extension, SurfaceTexture::class.java).map { it.width to it.height }
        return "supported. Still (JPEG): ${cameraSizeList(still) ?: "none"}. Preview: ${cameraSizeList(preview) ?: "none"}"
    }
    val summary = row("ext.supported", R.string.cam_ext_supported, "CameraManager.getCameraExtensionCharacteristics().getSupportedExtensions()", 31) {
        supported.value.map { id -> extensionNames.firstOrNull { it.second == id }?.first ?: "unknown ($id)" }.ifEmpty { null }
    }
    val each = extensionNames.map { (name, id) ->
        row(
            "ext.$name", extensionLabels.getValue(name),
            "CameraExtensionCharacteristics.getSupportedExtensions(), getExtensionSupportedSizes(EXTENSION_${name.uppercase()})", 31,
        ) { if (id in supported.value) sizesOf(id) else "not supported" }
    }
    return listOf(summary) + each
}

/**
 * Video profiles the media framework lists for this camera id (API 31, CamcorderProfile.getAll).
 * One line per quality that exists, with the first video profile's size, frame rate, codec and bit rate.
 */
internal fun CameraRows.profileRows(cameraId: String): List<Field> = listOf(
    row("profiles.camcorder", R.string.cam_camcorder_profiles, "CamcorderProfile.getAll(cameraId, quality) returning EncoderProfiles", 31) {
        cameraProfileQualities.mapNotNull { (quality, name) ->
            val video = CamcorderProfile.getAll(cameraId, quality)?.videoProfiles?.firstOrNull() ?: return@mapNotNull null
            "$name: ${video.width}x${video.height} at ${video.frameRate} fps, ${video.mediaType}, ${trimNumber(video.bitrate / 1_000_000.0, 1)} Mbit/s"
        }.ifEmpty { null }
    },
)
