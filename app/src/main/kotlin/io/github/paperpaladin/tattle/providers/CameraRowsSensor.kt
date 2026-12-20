// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the constants are plain ints and are safe to use on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.hardware.camera2.CameraCharacteristics as CC
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field

/**
 * Identity, sensor and timing rows. API levels checked against the SDK 37.2 api-versions.xml in December 2026.
 * INFO_VERSION and the SENSOR_INFO_*_MAXIMUM_RESOLUTION keys are not in the spec's list but are in the reference.
 * INFO_DEVICE_TYPE is listed as added in API 37.0 and is gated at 37.
 */
internal fun CameraRows.identityRows(): List<Field> = listOf(
    row("facing", R.string.cam_facing, "CameraCharacteristics.LENS_FACING") { get(CC.LENS_FACING)?.let(::cameraFacingName) },
    row("automotive.facing", R.string.cam_automotive_facing, "CameraCharacteristics.AUTOMOTIVE_LENS_FACING", 33) {
        cameraAnyText(get(CC.AUTOMOTIVE_LENS_FACING))
    },
    row("automotive.location", R.string.cam_automotive_location, "CameraCharacteristics.AUTOMOTIVE_LOCATION", 33) {
        get(CC.AUTOMOTIVE_LOCATION)
    },
    row("sensor.orientation", R.string.cam_sensor_orientation, "CameraCharacteristics.SENSOR_ORIENTATION") {
        get(CC.SENSOR_ORIENTATION)?.let { cameraOk(it.toString(), "degrees clockwise") }
    },
    row("hardware_level", R.string.cam_hardware_level, "CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL") {
        get(CC.INFO_SUPPORTED_HARDWARE_LEVEL)?.let(::cameraHardwareLevelName)
    },
    row("info_version", R.string.cam_info_version, "CameraCharacteristics.INFO_VERSION", 28) { get(CC.INFO_VERSION) },
    row("device_type", R.string.cam_device_type, "CameraCharacteristics.INFO_DEVICE_TYPE", 37) {
        get(CC.INFO_DEVICE_TYPE)?.let(::cameraDeviceTypeName)
    },
    row("capabilities", R.string.cam_capabilities, "CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES") {
        cameraCapabilityNames(get(CC.REQUEST_AVAILABLE_CAPABILITIES))
    },
    row("physical_ids", R.string.cam_physical_ids, "CameraCharacteristics.getPhysicalCameraIds()", 28) {
        // Reads the method, not a key, so it is never hidden.
        chars.physicalCameraIds.toList().let(::cameraIdOrder).ifEmpty { null }
    },
    row("sync_type", R.string.cam_sync_type, "CameraCharacteristics.LOGICAL_MULTI_CAMERA_SENSOR_SYNC_TYPE", 28) {
        get(CC.LOGICAL_MULTI_CAMERA_SENSOR_SYNC_TYPE)?.let(::cameraSyncTypeName)
    },
)

internal fun CameraRows.sensorRows(): List<Field> {
    fun sizeText(w: Int, h: Int) = cameraOk("${w}x$h", "px")
    return listOf(
        row("sensor.pixel_array", R.string.cam_pixel_array, "CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE") {
            get(CC.SENSOR_INFO_PIXEL_ARRAY_SIZE)?.let { sizeText(it.width, it.height) }
        },
        row("sensor.megapixels", R.string.cam_megapixels, "CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE (width x height)") {
            get(CC.SENSOR_INFO_PIXEL_ARRAY_SIZE)?.let { cameraMegapixels(it.width, it.height) }?.let { cameraOk(trimNumber(it, 2), "MP") }
        },
        row("sensor.active_array", R.string.cam_active_array, "CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE") {
            get(CC.SENSOR_INFO_ACTIVE_ARRAY_SIZE)?.let { "${it.width()}x${it.height()} at ${it.left},${it.top}" }
        },
        row(
            "sensor.precorrection_array", R.string.cam_precorrection_array,
            "CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE",
        ) {
            get(CC.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE)?.let { "${it.width()}x${it.height()} at ${it.left},${it.top}" }
        },
        row("sensor.pixel_array_max", R.string.cam_pixel_array_max, "CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION", 31) {
            get(CC.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION)?.let { sizeText(it.width, it.height) }
        },
        row("sensor.megapixels_max", R.string.cam_megapixels_max, "CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION", 31) {
            get(CC.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION)?.let { cameraMegapixels(it.width, it.height) }
                ?.let { cameraOk(trimNumber(it, 2), "MP") }
        },
        row("sensor.active_array_max", R.string.cam_active_array_max, "CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE_MAXIMUM_RESOLUTION", 31) {
            get(CC.SENSOR_INFO_ACTIVE_ARRAY_SIZE_MAXIMUM_RESOLUTION)?.let { "${it.width()}x${it.height()} at ${it.left},${it.top}" }
        },
        row("sensor.binning_factor", R.string.cam_binning_factor, "CameraCharacteristics.SENSOR_INFO_BINNING_FACTOR", 31) {
            get(CC.SENSOR_INFO_BINNING_FACTOR)?.let { "${it.width} x ${it.height}" }
        },
        row("sensor.physical_size", R.string.cam_physical_size, "CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE") {
            get(CC.SENSOR_INFO_PHYSICAL_SIZE)?.let { cameraOk("${trimNumber(it.width, 3)} x ${trimNumber(it.height, 3)}", "mm") }
        },
        row("sensor.pixel_pitch", R.string.cam_pixel_pitch, "SENSOR_INFO_PHYSICAL_SIZE width / SENSOR_INFO_PIXEL_ARRAY_SIZE width") {
            val size = get(CC.SENSOR_INFO_PHYSICAL_SIZE)
            val pixels = get(CC.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            if (size == null || pixels == null) null else cameraPixelPitchUm(size.width, pixels.width)?.let { cameraOk(trimNumber(it, 3), "µm") }
        },
        row("sensor.iso_range", R.string.cam_iso_range, "CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE") {
            get(CC.SENSOR_INFO_SENSITIVITY_RANGE)?.let { cameraOk(cameraRange(it.lower, it.upper), "ISO") }
        },
        row("sensor.max_analog_iso", R.string.cam_max_analog_iso, "CameraCharacteristics.SENSOR_MAX_ANALOG_SENSITIVITY") {
            get(CC.SENSOR_MAX_ANALOG_SENSITIVITY)?.let { cameraOk(it.toString(), "ISO") }
        },
        row("sensor.exposure_range", R.string.cam_exposure_range, "CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE") {
            get(CC.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let { "${cameraDuration(it.lower)} to ${cameraDuration(it.upper)}" }
        },
        row("sensor.max_frame_duration", R.string.cam_max_frame_duration, "CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION") {
            get(CC.SENSOR_INFO_MAX_FRAME_DURATION)?.let(::cameraDuration)
        },
        row("sensor.color_filter", R.string.cam_color_filter, "CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT") {
            get(CC.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT)?.let(::cameraColorFilterName)
        },
        row("sensor.white_level", R.string.cam_white_level, "CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL") {
            get(CC.SENSOR_INFO_WHITE_LEVEL)
        },
        row("sensor.black_level", R.string.cam_black_level, "CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN") {
            get(CC.SENSOR_BLACK_LEVEL_PATTERN)?.let { p -> listOf(0, 1).flatMap { y -> listOf(0, 1).map { x -> p.getOffsetForIndex(x, y) } } }
        },
        row("sensor.timestamp_source", R.string.cam_timestamp_source, "CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE") {
            get(CC.SENSOR_INFO_TIMESTAMP_SOURCE)?.let(::cameraTimestampSourceName)
        },
        row("sensor.readout_timestamp", R.string.cam_readout_timestamp, "CameraCharacteristics.SENSOR_READOUT_TIMESTAMP", 34) {
            get(CC.SENSOR_READOUT_TIMESTAMP)?.let(::cameraReadoutTimestampName)
        },
    )
}

// Factory calibration of the colour pipeline. The reference says these exist for DNG output. Each is
// measured per unit on cameras that report them, so they are sensitive and the same for a given unit.
internal fun CameraRows.colorCalibrationRows(): List<Field> = listOf(
    row("sensor.calibration_transform1", R.string.cam_calibration_transform1, "CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM1", sensitive = true) {
        get(CC.SENSOR_CALIBRATION_TRANSFORM1)?.toString()
    },
    row("sensor.calibration_transform2", R.string.cam_calibration_transform2, "CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM2", sensitive = true) {
        get(CC.SENSOR_CALIBRATION_TRANSFORM2)?.toString()
    },
    row("sensor.color_transform1", R.string.cam_color_transform1, "CameraCharacteristics.SENSOR_COLOR_TRANSFORM1", sensitive = true) {
        get(CC.SENSOR_COLOR_TRANSFORM1)?.toString()
    },
    row("sensor.color_transform2", R.string.cam_color_transform2, "CameraCharacteristics.SENSOR_COLOR_TRANSFORM2", sensitive = true) {
        get(CC.SENSOR_COLOR_TRANSFORM2)?.toString()
    },
    row("sensor.forward_matrix1", R.string.cam_forward_matrix1, "CameraCharacteristics.SENSOR_FORWARD_MATRIX1", sensitive = true) {
        get(CC.SENSOR_FORWARD_MATRIX1)?.toString()
    },
    row("sensor.forward_matrix2", R.string.cam_forward_matrix2, "CameraCharacteristics.SENSOR_FORWARD_MATRIX2", sensitive = true) {
        get(CC.SENSOR_FORWARD_MATRIX2)?.toString()
    },
)
