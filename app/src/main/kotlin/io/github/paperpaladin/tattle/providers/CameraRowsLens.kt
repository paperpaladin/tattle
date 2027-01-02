// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the constants are plain ints and are safe to use on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.hardware.camera2.CameraCharacteristics as CC
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field

/**
 * Size of the sensor area that is read out, in mm, or null when the keys are missing.
 * Read by the 35mm-equivalent and field-of-view rows.
 */
private fun CameraReader.activeSizeMm(): Pair<Double, Double>? {
    val physical = get(CC.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
    val pixels = get(CC.SENSOR_INFO_PIXEL_ARRAY_SIZE) ?: return null
    val active = get(CC.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return null
    return cameraActiveSizeMm(physical.width, physical.height, pixels.width, pixels.height, active.width(), active.height())
}

internal fun CameraRows.lensRows(): List<Field> = listOf(
    row("lens.focal_lengths", R.string.cam_focal_lengths, "CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS") {
        cameraFloats(get(CC.LENS_INFO_AVAILABLE_FOCAL_LENGTHS))?.let { cameraOk(it, "mm") }
    },
    row("lens.focal_35mm", R.string.cam_focal_35mm, "LENS_INFO_AVAILABLE_FOCAL_LENGTHS scaled by the SENSOR_INFO_PHYSICAL_SIZE diagonal") {
        val size = activeSizeMm()
        val focal = get(CC.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
        if (size == null || focal == null) {
            null
        } else {
            focal.toList().mapNotNull { cameraEquivalentFocal35(it, size.first, size.second) }.takeIf { it.isNotEmpty() }
                ?.joinToString(", ") { trimNumber(it, 1) }?.let { cameraOk(it, "mm") }
        }
    },
    row("lens.field_of_view", R.string.cam_field_of_view, "LENS_INFO_AVAILABLE_FOCAL_LENGTHS with SENSOR_INFO_PHYSICAL_SIZE and ACTIVE_ARRAY_SIZE") {
        val size = activeSizeMm()
        val focal = get(CC.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
        if (size == null || focal == null) {
            null
        } else {
            focal.toList().mapNotNull { f -> cameraFieldOfViewText(f, size.first, size.second)?.let { "${trimNumber(f, 2)} mm: $it" } }
                .takeIf { it.isNotEmpty() }?.joinToString("; ")?.let { cameraOk(it, "degrees, horizontal x vertical") }
        }
    },
    row("lens.apertures", R.string.cam_apertures, "CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES") {
        cameraFloats(get(CC.LENS_INFO_AVAILABLE_APERTURES))?.split(", ")?.joinToString(", ") { "f/$it" }
    },
    row("lens.filter_densities", R.string.cam_filter_densities, "CameraCharacteristics.LENS_INFO_AVAILABLE_FILTER_DENSITIES") {
        cameraFloats(get(CC.LENS_INFO_AVAILABLE_FILTER_DENSITIES))?.let { cameraOk(it, "EV") }
    },
    row("lens.min_focus", R.string.cam_min_focus, "CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE") {
        get(CC.LENS_INFO_MINIMUM_FOCUS_DISTANCE)?.let {
            // The key is in dioptres (1/m). Zero means a fixed-focus lens that cannot focus closer than infinity.
            val dioptres = context.getString(R.string.cam_unit_dioptres)
            if (it <= 0f) cameraOk(context.getString(R.string.cam_fixed_focus), dioptres) else cameraOk("${trimNumber(it, 2)} (${trimNumber(100f / it, 1)} cm)", dioptres)
        }
    },
    row("lens.hyperfocal", R.string.cam_hyperfocal, "CameraCharacteristics.LENS_INFO_HYPERFOCAL_DISTANCE") {
        get(CC.LENS_INFO_HYPERFOCAL_DISTANCE)?.let { cameraOk(trimNumber(it, 2), context.getString(R.string.cam_unit_dioptres)) }
    },
    row("lens.focus_calibration", R.string.cam_focus_calibration, "CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION") {
        get(CC.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)?.let(::cameraFocusCalibrationName)
    },
    row("lens.ois", R.string.cam_ois, "CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION") {
        cameraOisNames(get(CC.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION))
    },
    row("lens.ois_data_modes", R.string.cam_ois_data_modes, "CameraCharacteristics.STATISTICS_INFO_AVAILABLE_OIS_DATA_MODES", 28) {
        // Reported as 0 (off) and 1 (on). A device that lists 1 can return the OIS shift of every frame.
        cameraAnyText(get(CC.STATISTICS_INFO_AVAILABLE_OIS_DATA_MODES))
    },
    row("lens.video_stabilization", R.string.cam_video_stabilization, "CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES") {
        cameraVideoStabilizationNames(get(CC.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES))
    },
)

// Pose, intrinsic calibration and distortion are measured on the unit on devices that report them, so a
// value can identify one phone and not just one model. They are marked sensitive for that reason.
internal fun CameraRows.calibrationRows(): List<Field> = listOf(
    row("lens.pose_rotation", R.string.cam_pose_rotation, "CameraCharacteristics.LENS_POSE_ROTATION", sensitive = true) {
        cameraFloats(get(CC.LENS_POSE_ROTATION), 5)?.let { cameraOk(it, "quaternion x, y, z, w") }
    },
    row("lens.pose_translation", R.string.cam_pose_translation, "CameraCharacteristics.LENS_POSE_TRANSLATION", sensitive = true) {
        cameraFloats(get(CC.LENS_POSE_TRANSLATION), 5)?.let { cameraOk(it, "m") }
    },
    row("lens.pose_reference", R.string.cam_pose_reference, "CameraCharacteristics.LENS_POSE_REFERENCE", 28) {
        get(CC.LENS_POSE_REFERENCE)?.let(::cameraPoseReferenceName)
    },
    row("lens.intrinsic_calibration", R.string.cam_intrinsic, "CameraCharacteristics.LENS_INTRINSIC_CALIBRATION", sensitive = true) {
        cameraFloats(get(CC.LENS_INTRINSIC_CALIBRATION), 4)?.let { cameraOk(it, "f_x, f_y, c_x, c_y, s in pixels") }
    },
    row(
        "lens.intrinsic_calibration_max", R.string.cam_intrinsic_max,
        "CameraCharacteristics.LENS_INTRINSIC_CALIBRATION_MAXIMUM_RESOLUTION", 31, sensitive = true,
    ) {
        cameraFloats(get(CC.LENS_INTRINSIC_CALIBRATION_MAXIMUM_RESOLUTION), 4)?.let { cameraOk(it, "f_x, f_y, c_x, c_y, s in pixels") }
    },
    row("lens.distortion", R.string.cam_distortion, "CameraCharacteristics.LENS_DISTORTION", 28, sensitive = true) {
        cameraFloats(get(CC.LENS_DISTORTION), 6)?.let { cameraOk(it, "kappa_0 to kappa_2, kappa_3, kappa_4") }
    },
    row("lens.distortion_max", R.string.cam_distortion_max, "CameraCharacteristics.LENS_DISTORTION_MAXIMUM_RESOLUTION", 31, sensitive = true) {
        cameraFloats(get(CC.LENS_DISTORTION_MAXIMUM_RESOLUTION), 6)
    },
    row("lens.distortion_modes", R.string.cam_distortion_modes, "CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES", 28) {
        cameraDistortionModeNames(get(CC.DISTORTION_CORRECTION_AVAILABLE_MODES))
    },
)

// Flash. The spec puts flash strength levels at API 35. The reference puts the torch levels
// (FLASH_INFO_STRENGTH_*, used with CameraManager.turnOnTorchWithStrengthLevel) at 33 and the
// single-flash and in-session torch levels (FLASH_SINGLE_STRENGTH_*, FLASH_TORCH_STRENGTH_*) at 35.
// Both groups are shown with their own gate.
internal fun CameraRows.flashRows(): List<Field> = listOf(
    row("flash.available", R.string.cam_flash_available, "CameraCharacteristics.FLASH_INFO_AVAILABLE") { get(CC.FLASH_INFO_AVAILABLE) },
    row("flash.torch_default", R.string.cam_torch_default, "CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL", 33) {
        get(CC.FLASH_INFO_STRENGTH_DEFAULT_LEVEL)?.let { cameraOk(it.toString(), "level") }
    },
    row("flash.torch_max", R.string.cam_torch_max, "CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL", 33) {
        get(CC.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL)?.let { cameraOk(it.toString(), "level") }
    },
    row("flash.single_default", R.string.cam_single_default, "CameraCharacteristics.FLASH_SINGLE_STRENGTH_DEFAULT_LEVEL", 35) {
        get(CC.FLASH_SINGLE_STRENGTH_DEFAULT_LEVEL)?.let { cameraOk(it.toString(), "level") }
    },
    row("flash.single_max", R.string.cam_single_max, "CameraCharacteristics.FLASH_SINGLE_STRENGTH_MAX_LEVEL", 35) {
        get(CC.FLASH_SINGLE_STRENGTH_MAX_LEVEL)?.let { cameraOk(it.toString(), "level") }
    },
    row("flash.session_torch_default", R.string.cam_session_torch_default, "CameraCharacteristics.FLASH_TORCH_STRENGTH_DEFAULT_LEVEL", 35) {
        get(CC.FLASH_TORCH_STRENGTH_DEFAULT_LEVEL)?.let { cameraOk(it.toString(), "level") }
    },
    row("flash.session_torch_max", R.string.cam_session_torch_max, "CameraCharacteristics.FLASH_TORCH_STRENGTH_MAX_LEVEL", 35) {
        get(CC.FLASH_TORCH_STRENGTH_MAX_LEVEL)?.let { cameraOk(it.toString(), "level") }
    },
)
