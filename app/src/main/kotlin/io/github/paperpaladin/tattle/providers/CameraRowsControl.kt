// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the constants are plain ints and are safe to use on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.graphics.ColorSpace
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics as CC
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field

/**
 * Focus, exposure, white balance, scene, zoom and face rows, then the newer keys the spec does not list:
 * autoframing (34), settings override (34), low-light boost (35), AE priority (36), colour correction
 * (36), rotate-and-crop (31) and extended scene modes (30). The levels come from api-versions.xml of SDK 37.2.
 */
internal fun CameraRows.controlRows(): List<Field> = listOf(
    row("control.af_modes", R.string.cam_af_modes, "CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES") {
        cameraAfModeNames(get(CC.CONTROL_AF_AVAILABLE_MODES))
    },
    row("control.ae_modes", R.string.cam_ae_modes, "CameraCharacteristics.CONTROL_AE_AVAILABLE_MODES") {
        cameraAeModeNames(get(CC.CONTROL_AE_AVAILABLE_MODES))
    },
    row("control.awb_modes", R.string.cam_awb_modes, "CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES") {
        cameraAwbModeNames(get(CC.CONTROL_AWB_AVAILABLE_MODES))
    },
    row("control.antibanding", R.string.cam_antibanding, "CameraCharacteristics.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES") {
        cameraAntibandingNames(get(CC.CONTROL_AE_AVAILABLE_ANTIBANDING_MODES))
    },
    row("control.ae_compensation", R.string.cam_ae_compensation, "CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE and CONTROL_AE_COMPENSATION_STEP") {
        val range = get(CC.CONTROL_AE_COMPENSATION_RANGE)
        val step = get(CC.CONTROL_AE_COMPENSATION_STEP)
        if (range == null) null else cameraOk(
            if (step == null) context.getString(R.string.cam_ae_comp_steps, cameraRange(range.lower, range.upper))
            else context.getString(R.string.cam_ae_comp_steps_of, cameraRange(range.lower, range.upper), trimNumber(step.toDouble(), 3)),
        )
    },
    row("control.ae_lock", R.string.cam_ae_lock, "CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE") { get(CC.CONTROL_AE_LOCK_AVAILABLE) },
    row("control.awb_lock", R.string.cam_awb_lock, "CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE") { get(CC.CONTROL_AWB_LOCK_AVAILABLE) },
    row("control.max_regions", R.string.cam_max_regions, "CameraCharacteristics.CONTROL_MAX_REGIONS_AE, _AWB, _AF") {
        val ae = get(CC.CONTROL_MAX_REGIONS_AE)
        val awb = get(CC.CONTROL_MAX_REGIONS_AWB)
        val af = get(CC.CONTROL_MAX_REGIONS_AF)
        if (ae == null && awb == null && af == null) null else "AE ${ae ?: "?"}, AWB ${awb ?: "?"}, AF ${af ?: "?"}"
    },
    row("control.scene_modes", R.string.cam_scene_modes, "CameraCharacteristics.CONTROL_AVAILABLE_SCENE_MODES") {
        cameraSceneModeNames(get(CC.CONTROL_AVAILABLE_SCENE_MODES))
    },
    row("control.extended_scene_modes", R.string.cam_extended_scene_modes, "CameraCharacteristics.CONTROL_AVAILABLE_EXTENDED_SCENE_MODE_CAPABILITIES", 30) {
        cameraAnyText(get(CC.CONTROL_AVAILABLE_EXTENDED_SCENE_MODE_CAPABILITIES))
    },
    row("control.effects", R.string.cam_effects, "CameraCharacteristics.CONTROL_AVAILABLE_EFFECTS") {
        cameraEffectNames(get(CC.CONTROL_AVAILABLE_EFFECTS))
    },
    row("control.ae_fps_ranges", R.string.cam_ae_fps_ranges, "CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES") {
        get(CC.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.sortedWith(compareBy({ it.upper }, { it.lower }))
            ?.joinToString(", ") { cameraFpsRange(it.lower, it.upper) }?.takeIf { it.isNotEmpty() }?.let { cameraOk(it, "fps") }
    },
    row("control.zoom_ratio", R.string.cam_zoom_ratio, "CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE", 30) {
        get(CC.CONTROL_ZOOM_RATIO_RANGE)?.let { cameraOk(cameraRange(it.lower, it.upper), "x") }
    },
    row("control.max_digital_zoom", R.string.cam_max_digital_zoom, "CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM") {
        get(CC.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)?.let { cameraOk(trimNumber(it, 2), "x") }
    },
    row("control.rotate_and_crop", R.string.cam_rotate_and_crop, "CameraCharacteristics.SCALER_AVAILABLE_ROTATE_AND_CROP_MODES", 31) {
        cameraRotateAndCropNames(get(CC.SCALER_AVAILABLE_ROTATE_AND_CROP_MODES))
    },
    row("control.autoframing", R.string.cam_autoframing, "CameraCharacteristics.CONTROL_AUTOFRAMING_AVAILABLE", 34) {
        get(CC.CONTROL_AUTOFRAMING_AVAILABLE)
    },
    row("control.settings_override", R.string.cam_settings_override, "CameraCharacteristics.CONTROL_AVAILABLE_SETTINGS_OVERRIDES", 34) {
        cameraSettingsOverrideNames(get(CC.CONTROL_AVAILABLE_SETTINGS_OVERRIDES))
    },
    row("control.low_light_boost", R.string.cam_low_light_boost, "CameraCharacteristics.CONTROL_LOW_LIGHT_BOOST_INFO_LUMINANCE_RANGE", 35) {
        get(CC.CONTROL_LOW_LIGHT_BOOST_INFO_LUMINANCE_RANGE)?.let { cameraOk(cameraRange(it.lower, it.upper), "lux") }
    },
    row("control.ae_priority", R.string.cam_ae_priority, "CameraCharacteristics.CONTROL_AE_AVAILABLE_PRIORITY_MODES", 36) {
        cameraAePriorityNames(get(CC.CONTROL_AE_AVAILABLE_PRIORITY_MODES))
    },
    row("control.color_correction_modes", R.string.cam_color_correction_modes, "CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_MODES", 36) {
        // Raw numbers: the named constants for the newest modes are not in a release this app targets everywhere.
        cameraAnyText(get(CC.COLOR_CORRECTION_AVAILABLE_MODES))
    },
    row("control.color_temperature_range", R.string.cam_color_temperature_range, "CameraCharacteristics.COLOR_CORRECTION_COLOR_TEMPERATURE_RANGE", 36) {
        get(CC.COLOR_CORRECTION_COLOR_TEMPERATURE_RANGE)?.let { cameraOk(cameraRange(it.lower, it.upper), "K") }
    },
    row("face.modes", R.string.cam_face_modes, "CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES") {
        cameraFaceDetectNames(get(CC.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES))
    },
    row("face.max_count", R.string.cam_face_max_count, "CameraCharacteristics.STATISTICS_INFO_MAX_FACE_COUNT") {
        get(CC.STATISTICS_INFO_MAX_FACE_COUNT)
    },
)

/** Pipeline limits, 10-bit video, colour spaces, stream use cases and the mandatory stream combinations. */
internal fun CameraRows.requestRows(): List<Field> = listOf(
    row("request.max_outputs", R.string.cam_max_outputs, "CameraCharacteristics.REQUEST_MAX_NUM_OUTPUT_RAW, _PROC, _PROC_STALLING") {
        val raw = get(CC.REQUEST_MAX_NUM_OUTPUT_RAW)
        val proc = get(CC.REQUEST_MAX_NUM_OUTPUT_PROC)
        val stalling = get(CC.REQUEST_MAX_NUM_OUTPUT_PROC_STALLING)
        if (raw == null && proc == null && stalling == null) null else "RAW ${raw ?: "?"}, processed ${proc ?: "?"}, processed and stalling ${stalling ?: "?"}"
    },
    row("request.pipeline_depth", R.string.cam_pipeline_depth, "CameraCharacteristics.REQUEST_PIPELINE_MAX_DEPTH") {
        get(CC.REQUEST_PIPELINE_MAX_DEPTH)
    },
    row("request.partial_results", R.string.cam_partial_results, "CameraCharacteristics.REQUEST_PARTIAL_RESULT_COUNT") {
        get(CC.REQUEST_PARTIAL_RESULT_COUNT)
    },
    row("request.dynamic_range_profiles", R.string.cam_dynamic_range, "CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES", 33) {
        get(CC.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES)?.supportedProfiles?.sorted()?.joinToString(", ") { cameraDynamicRangeName(it) }
    },
    row("request.ten_bit_recommended", R.string.cam_ten_bit_recommended, "CameraCharacteristics.REQUEST_RECOMMENDED_TEN_BIT_DYNAMIC_RANGE_PROFILE", 33) {
        get(CC.REQUEST_RECOMMENDED_TEN_BIT_DYNAMIC_RANGE_PROFILE)?.let { cameraDynamicRangeName(it) }
    },
    row("request.color_spaces", R.string.cam_color_spaces, "CameraCharacteristics.REQUEST_AVAILABLE_COLOR_SPACE_PROFILES", 34) {
        get(CC.REQUEST_AVAILABLE_COLOR_SPACE_PROFILES)?.getSupportedColorSpaces(ImageFormat.UNKNOWN)
            ?.map(ColorSpace.Named::name)?.sorted()
    },
    row("request.stream_use_cases", R.string.cam_stream_use_cases, "CameraCharacteristics.SCALER_AVAILABLE_STREAM_USE_CASES", 33) {
        cameraStreamUseCaseNames(get(CC.SCALER_AVAILABLE_STREAM_USE_CASES))
    },
    row("request.default_secure_size", R.string.cam_secure_size, "CameraCharacteristics.SCALER_DEFAULT_SECURE_IMAGE_SIZE", 31) {
        get(CC.SCALER_DEFAULT_SECURE_IMAGE_SIZE)?.let { "${it.width}x${it.height}" }
    },
    row("request.mandatory_combinations", R.string.cam_mandatory_combinations, "CameraCharacteristics.SCALER_MANDATORY_*_STREAM_COMBINATIONS", 29) {
        // Counts only. Each combination is a list of stream sizes and formats the device must support.
        // The use-case, 10-bit and preview-stabilisation lists were added in 33, the maximum-resolution one in 31,
        // and the concurrent one in 30. A list that is absent on this device or release is left out.
        val counts = buildList {
            get(CC.SCALER_MANDATORY_STREAM_COMBINATIONS)?.let { add("guaranteed ${it.size}") }
            if (android.os.Build.VERSION.SDK_INT >= 30) get(CC.SCALER_MANDATORY_CONCURRENT_STREAM_COMBINATIONS)?.let { add("concurrent ${it.size}") }
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                get(CC.SCALER_MANDATORY_MAXIMUM_RESOLUTION_STREAM_COMBINATIONS)?.let { add("maximum resolution ${it.size}") }
            }
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                get(CC.SCALER_MANDATORY_USE_CASE_STREAM_COMBINATIONS)?.let { add("stream use case ${it.size}") }
                get(CC.SCALER_MANDATORY_TEN_BIT_OUTPUT_STREAM_COMBINATIONS)?.let { add("10-bit ${it.size}") }
                get(CC.SCALER_MANDATORY_PREVIEW_STABILIZATION_OUTPUT_STREAM_COMBINATIONS)?.let { add("preview stabilisation ${it.size}") }
            }
        }
        counts.joinToString(", ").ifEmpty { null }
    },
)
