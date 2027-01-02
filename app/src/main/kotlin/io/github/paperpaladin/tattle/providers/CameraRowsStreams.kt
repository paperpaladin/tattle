// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the constants are plain ints and are safe to use on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics as CC
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.MediaRecorder
import android.util.Size
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field

private fun sizeText(sizes: Array<Size>?): String? = sizes?.map { it.width to it.height }?.let(::cameraSizeList)

/**
 * Output sizes and frame rates from SCALER_STREAM_CONFIGURATION_MAP. Nothing here opens the camera.
 * HEIC is API 28, JPEG_R 34, and the maximum-resolution and multi-resolution maps are 31.
 */
internal fun CameraRows.streamRows(): List<Field> {
    fun CameraReader.map(): StreamConfigurationMap? = get(CC.SCALER_STREAM_CONFIGURATION_MAP)

    fun formatRow(name: String, label: Int, format: Int, minSdk: Int = 0) = row(
        "streams.$name", label, "StreamConfigurationMap.getOutputSizes(ImageFormat.${cameraFormatName(format)})", minSdk,
    ) { sizeText(map()?.getOutputSizes(format)) }

    fun maxResRow(name: String, label: Int, format: Int) = row(
        "streams.max_resolution.$name", label,
        "StreamConfigurationMap.getOutputSizes(ImageFormat.${cameraFormatName(format)}) from SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION", 31,
    ) { sizeText(get(CC.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION)?.getOutputSizes(format)) }

    return listOf(
        row("streams.formats", R.string.cam_stream_formats, "StreamConfigurationMap.getOutputFormats()") {
            map()?.outputFormats?.map(::cameraFormatName)?.takeIf { it.isNotEmpty() }
        },
        formatRow("jpeg", R.string.cam_sizes_jpeg, ImageFormat.JPEG),
        formatRow("yuv", R.string.cam_sizes_yuv, ImageFormat.YUV_420_888),
        formatRow("raw", R.string.cam_sizes_raw, ImageFormat.RAW_SENSOR),
        formatRow("heic", R.string.cam_sizes_heic, ImageFormat.HEIC, 28),
        formatRow("private", R.string.cam_sizes_private, ImageFormat.PRIVATE),
        formatRow("jpeg_r", R.string.cam_sizes_jpeg_r, ImageFormat.JPEG_R, 34),
        row("streams.preview", R.string.cam_sizes_preview, "StreamConfigurationMap.getOutputSizes(SurfaceTexture.class)") {
            sizeText(map()?.getOutputSizes(SurfaceTexture::class.java))
        },
        row("streams.recorder", R.string.cam_sizes_recorder, "StreamConfigurationMap.getOutputSizes(MediaRecorder.class)") {
            sizeText(map()?.getOutputSizes(MediaRecorder::class.java))
        },
        row("streams.min_frame_duration", R.string.cam_min_frame_duration, "StreamConfigurationMap.getOutputMinFrameDuration(YUV_420_888, largest size)") {
            val sizes = map()?.getOutputSizes(ImageFormat.YUV_420_888)
            val largest = sizes?.maxByOrNull { it.width.toLong() * it.height }
            if (largest == null) {
                null
            } else {
                val nanos = map()!!.getOutputMinFrameDuration(ImageFormat.YUV_420_888, largest)
                if (nanos <= 0L) null else context.getString(
                    R.string.cam_min_frame_text, cameraDuration(nanos), "${largest.width}x${largest.height}", trimNumber(1e9 / nanos, 1),
                )
            }
        },
        maxResRow("jpeg", R.string.cam_sizes_max_jpeg, ImageFormat.JPEG),
        maxResRow("yuv", R.string.cam_sizes_max_yuv, ImageFormat.YUV_420_888),
        maxResRow("raw", R.string.cam_sizes_max_raw, ImageFormat.RAW_SENSOR),
        row(
            "streams.multi_resolution", R.string.cam_multi_resolution,
            "CameraCharacteristics.SCALER_MULTI_RESOLUTION_STREAM_CONFIGURATION_MAP", 31,
        ) {
            val multi = get(CC.SCALER_MULTI_RESOLUTION_STREAM_CONFIGURATION_MAP)
            multi?.outputFormats?.map { format ->
                val infos = multi.getOutputInfo(format)
                val cameras = infos.map { it.physicalCameraId }.distinct().sorted()
                "${cameraFormatName(format)}: ${infos.size} sizes from physical cameras ${cameras.joinToString("+")}"
            }?.takeIf { it.isNotEmpty() }
        },
        row("streams.high_speed_sizes", R.string.cam_high_speed_sizes, "StreamConfigurationMap.getHighSpeedVideoSizes() and getHighSpeedVideoFpsRangesFor()") {
            map()?.highSpeedVideoSizes?.sortedByDescending { it.width.toLong() * it.height }?.map { size ->
                val ranges = map()!!.getHighSpeedVideoFpsRangesFor(size).joinToString(", ") { cameraFpsRange(it.lower, it.upper) }
                "${size.width}x${size.height} at $ranges fps"
            }?.takeIf { it.isNotEmpty() }
        },
        row("streams.high_speed_fps", R.string.cam_high_speed_fps, "StreamConfigurationMap.getHighSpeedVideoFpsRanges()") {
            map()?.highSpeedVideoFpsRanges?.sortedWith(compareBy({ it.upper }, { it.lower }))
                ?.joinToString(", ") { cameraFpsRange(it.lower, it.upper) }?.takeIf { it.isNotEmpty() }?.let { cameraOk(it, "fps") }
        },
    )
}
