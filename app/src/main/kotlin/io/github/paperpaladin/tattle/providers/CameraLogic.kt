// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the constants are plain ints and are safe to use on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.params.DynamicRangeProfiles
import android.media.CamcorderProfile
import kotlin.math.atan
import kotlin.math.hypot

// Pure decoding and arithmetic for the camera tab. Nothing here touches a device, so it is unit tested.
// Decoded names are values, not labels, and stay in English next to the constant they name.

/** The diagonal of a 36 x 24 mm frame, the reference for 35mm-equivalent focal lengths. */
const val CAMERA_FULL_FRAME_DIAGONAL_MM = 43.2666

fun cameraMegapixels(widthPx: Int, heightPx: Int): Double? =
    if (widthPx <= 0 || heightPx <= 0) null else widthPx.toLong() * heightPx / 1_000_000.0

/** Pixel pitch in micrometres, from the physical sensor width in mm and its width in pixels. */
fun cameraPixelPitchUm(sensorWidthMm: Float, widthPx: Int): Double? =
    if (sensorWidthMm <= 0f || widthPx <= 0) null else sensorWidthMm * 1000.0 / widthPx

/**
 * Physical size of the area that is actually read out. SENSOR_INFO_PHYSICAL_SIZE covers the whole pixel
 * array, and the active array can be smaller, so the size is scaled by the active/pixel ratio.
 * Returns width and height in mm, or null when any input is not positive.
 */
fun cameraActiveSizeMm(
    physicalWmm: Float, physicalHmm: Float, pixelW: Int, pixelH: Int, activeW: Int, activeH: Int,
): Pair<Double, Double>? {
    if (physicalWmm <= 0f || physicalHmm <= 0f || pixelW <= 0 || pixelH <= 0 || activeW <= 0 || activeH <= 0) return null
    return physicalWmm.toDouble() * activeW / pixelW to physicalHmm.toDouble() * activeH / pixelH
}

/** 35mm-equivalent focal length: the focal length times the ratio of the full-frame diagonal to the sensor diagonal. */
fun cameraEquivalentFocal35(focalMm: Float, sensorWmm: Double, sensorHmm: Double): Double? {
    val diagonal = hypot(sensorWmm, sensorHmm)
    return if (focalMm <= 0f || diagonal <= 0.0) null else focalMm * CAMERA_FULL_FRAME_DIAGONAL_MM / diagonal
}

/** Field of view in degrees across one sensor dimension, for a rectilinear lens focused at infinity. */
fun cameraFieldOfView(focalMm: Float, dimensionMm: Double): Double? =
    if (focalMm <= 0f || dimensionMm <= 0.0) null else Math.toDegrees(2 * atan(dimensionMm / (2 * focalMm)))

/** Horizontal, vertical and diagonal field of view as one text, or null when the inputs are unusable. */
fun cameraFieldOfViewText(focalMm: Float, sensorWmm: Double, sensorHmm: Double): String? {
    val h = cameraFieldOfView(focalMm, sensorWmm) ?: return null
    val v = cameraFieldOfView(focalMm, sensorHmm) ?: return null
    val d = cameraFieldOfView(focalMm, hypot(sensorWmm, sensorHmm)) ?: return null
    return "${trimNumber(h, 1)} x ${trimNumber(v, 1)} (diagonal ${trimNumber(d, 1)})"
}

/** "100 to 3200", with a unit if given. */
fun cameraRange(low: Number, high: Number, unit: String? = null): String =
    "${trimNumber(low.toDouble())} to ${trimNumber(high.toDouble())}" + (unit?.let { " $it" } ?: "")

/** A frame-rate range, "15-30". */
fun cameraFpsRange(low: Int, high: Int): String = if (low == high) "$low" else "$low-$high"

/** A duration given in nanoseconds, in the unit that keeps it readable. */
fun cameraDuration(nanos: Long): String = when {
    nanos < 1_000L -> "$nanos ns"
    nanos < 1_000_000L -> "${trimNumber(nanos / 1_000.0)} µs"
    nanos < 1_000_000_000L -> "${trimNumber(nanos / 1_000_000.0)} ms"
    else -> "${trimNumber(nanos / 1_000_000_000.0)} s"
}

/**
 * Sizes as "N sizes, largest 4000x3000 (12 MP): 4000x3000, 3264x2448 ...". Duplicates are dropped and
 * the list is ordered by pixel count, largest first. Empty input gives null.
 */
fun cameraSizeList(sizes: List<Pair<Int, Int>>): String? {
    val unique = sizes.distinct()
        .sortedWith(compareByDescending<Pair<Int, Int>> { it.first.toLong() * it.second }.thenByDescending { it.first })
    if (unique.isEmpty()) return null
    val largest = unique.first()
    val mp = cameraMegapixels(largest.first, largest.second)?.let { " (${trimNumber(it, 1)} MP)" } ?: ""
    val head = "${unique.size} ${if (unique.size == 1) "size" else "sizes"}, largest ${largest.first}x${largest.second}$mp"
    return head + ": " + unique.joinToString(", ") { "${it.first}x${it.second}" }
}

private fun named(value: Int, vararg names: Pair<Int, String>): String =
    names.firstOrNull { it.first == value }?.second ?: "unknown ($value)"

private fun namedList(values: IntArray?, vararg names: Pair<Int, String>): String? =
    values?.takeIf { it.isNotEmpty() }?.joinToString(", ") { named(it, *names) }

fun cameraFacingName(facing: Int): String = named(
    facing,
    CameraCharacteristics.LENS_FACING_FRONT to "front",
    CameraCharacteristics.LENS_FACING_BACK to "back",
    CameraCharacteristics.LENS_FACING_EXTERNAL to "external",
)

fun cameraHardwareLevelName(level: Int): String = named(
    level,
    CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY to "LEGACY",
    CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED to "LIMITED",
    CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL to "FULL",
    CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3 to "LEVEL_3",
    CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL to "EXTERNAL",
)

fun cameraDeviceTypeName(type: Int): String = named(
    type,
    CameraMetadata.INFO_DEVICE_TYPE_BUILT_IN to "built in",
    CameraMetadata.INFO_DEVICE_TYPE_EXTERNAL to "external",
    CameraMetadata.INFO_DEVICE_TYPE_UNKNOWN to "unknown",
    CameraMetadata.INFO_DEVICE_TYPE_VIRTUAL to "virtual",
)

fun cameraCapabilityNames(values: IntArray?): String? = namedList(
    values,
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BACKWARD_COMPATIBLE to "BACKWARD_COMPATIBLE",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR to "MANUAL_SENSOR",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING to "MANUAL_POST_PROCESSING",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW to "RAW",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_PRIVATE_REPROCESSING to "PRIVATE_REPROCESSING",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_READ_SENSOR_SETTINGS to "READ_SENSOR_SETTINGS",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE to "BURST_CAPTURE",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_YUV_REPROCESSING to "YUV_REPROCESSING",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT to "DEPTH_OUTPUT",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_CONSTRAINED_HIGH_SPEED_VIDEO to "CONSTRAINED_HIGH_SPEED_VIDEO",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MOTION_TRACKING to "MOTION_TRACKING",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA to "LOGICAL_MULTI_CAMERA",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MONOCHROME to "MONOCHROME",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_SECURE_IMAGE_DATA to "SECURE_IMAGE_DATA",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_SYSTEM_CAMERA to "SYSTEM_CAMERA",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_OFFLINE_PROCESSING to "OFFLINE_PROCESSING",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR to "ULTRA_HIGH_RESOLUTION_SENSOR",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_REMOSAIC_REPROCESSING to "REMOSAIC_REPROCESSING",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_DYNAMIC_RANGE_TEN_BIT to "DYNAMIC_RANGE_TEN_BIT",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_STREAM_USE_CASE to "STREAM_USE_CASE",
    CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_COLOR_SPACE_PROFILES to "COLOR_SPACE_PROFILES",
)

fun cameraAfModeNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.CONTROL_AF_MODE_OFF to "OFF", CameraMetadata.CONTROL_AF_MODE_AUTO to "AUTO",
    CameraMetadata.CONTROL_AF_MODE_MACRO to "MACRO", CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_VIDEO to "CONTINUOUS_VIDEO",
    CameraMetadata.CONTROL_AF_MODE_CONTINUOUS_PICTURE to "CONTINUOUS_PICTURE", CameraMetadata.CONTROL_AF_MODE_EDOF to "EDOF",
)

fun cameraAeModeNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.CONTROL_AE_MODE_OFF to "OFF", CameraMetadata.CONTROL_AE_MODE_ON to "ON",
    CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH to "ON_AUTO_FLASH",
    CameraMetadata.CONTROL_AE_MODE_ON_ALWAYS_FLASH to "ON_ALWAYS_FLASH",
    CameraMetadata.CONTROL_AE_MODE_ON_AUTO_FLASH_REDEYE to "ON_AUTO_FLASH_REDEYE",
    CameraMetadata.CONTROL_AE_MODE_ON_EXTERNAL_FLASH to "ON_EXTERNAL_FLASH",
    CameraMetadata.CONTROL_AE_MODE_ON_LOW_LIGHT_BOOST_BRIGHTNESS_PRIORITY to "ON_LOW_LIGHT_BOOST_BRIGHTNESS_PRIORITY",
)

fun cameraAwbModeNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.CONTROL_AWB_MODE_OFF to "OFF", CameraMetadata.CONTROL_AWB_MODE_AUTO to "AUTO",
    CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT to "INCANDESCENT", CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT to "FLUORESCENT",
    CameraMetadata.CONTROL_AWB_MODE_WARM_FLUORESCENT to "WARM_FLUORESCENT", CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT to "DAYLIGHT",
    CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT to "CLOUDY_DAYLIGHT", CameraMetadata.CONTROL_AWB_MODE_TWILIGHT to "TWILIGHT",
    CameraMetadata.CONTROL_AWB_MODE_SHADE to "SHADE",
)

fun cameraAntibandingNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_OFF to "OFF", CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_50HZ to "50HZ",
    CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_60HZ to "60HZ", CameraMetadata.CONTROL_AE_ANTIBANDING_MODE_AUTO to "AUTO",
)

@Suppress("DEPRECATION")
fun cameraSceneModeNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.CONTROL_SCENE_MODE_DISABLED to "DISABLED", CameraMetadata.CONTROL_SCENE_MODE_FACE_PRIORITY to "FACE_PRIORITY",
    CameraMetadata.CONTROL_SCENE_MODE_ACTION to "ACTION", CameraMetadata.CONTROL_SCENE_MODE_PORTRAIT to "PORTRAIT",
    CameraMetadata.CONTROL_SCENE_MODE_LANDSCAPE to "LANDSCAPE", CameraMetadata.CONTROL_SCENE_MODE_NIGHT to "NIGHT",
    CameraMetadata.CONTROL_SCENE_MODE_NIGHT_PORTRAIT to "NIGHT_PORTRAIT", CameraMetadata.CONTROL_SCENE_MODE_THEATRE to "THEATRE",
    CameraMetadata.CONTROL_SCENE_MODE_BEACH to "BEACH", CameraMetadata.CONTROL_SCENE_MODE_SNOW to "SNOW",
    CameraMetadata.CONTROL_SCENE_MODE_SUNSET to "SUNSET", CameraMetadata.CONTROL_SCENE_MODE_STEADYPHOTO to "STEADYPHOTO",
    CameraMetadata.CONTROL_SCENE_MODE_FIREWORKS to "FIREWORKS", CameraMetadata.CONTROL_SCENE_MODE_SPORTS to "SPORTS",
    CameraMetadata.CONTROL_SCENE_MODE_PARTY to "PARTY", CameraMetadata.CONTROL_SCENE_MODE_CANDLELIGHT to "CANDLELIGHT",
    CameraMetadata.CONTROL_SCENE_MODE_BARCODE to "BARCODE", CameraMetadata.CONTROL_SCENE_MODE_HIGH_SPEED_VIDEO to "HIGH_SPEED_VIDEO",
    CameraMetadata.CONTROL_SCENE_MODE_HDR to "HDR",
)

fun cameraEffectNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.CONTROL_EFFECT_MODE_OFF to "OFF", CameraMetadata.CONTROL_EFFECT_MODE_MONO to "MONO",
    CameraMetadata.CONTROL_EFFECT_MODE_NEGATIVE to "NEGATIVE", CameraMetadata.CONTROL_EFFECT_MODE_SOLARIZE to "SOLARIZE",
    CameraMetadata.CONTROL_EFFECT_MODE_SEPIA to "SEPIA", CameraMetadata.CONTROL_EFFECT_MODE_POSTERIZE to "POSTERIZE",
    CameraMetadata.CONTROL_EFFECT_MODE_WHITEBOARD to "WHITEBOARD", CameraMetadata.CONTROL_EFFECT_MODE_BLACKBOARD to "BLACKBOARD",
    CameraMetadata.CONTROL_EFFECT_MODE_AQUA to "AQUA",
)

fun cameraFaceDetectNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.STATISTICS_FACE_DETECT_MODE_OFF to "OFF", CameraMetadata.STATISTICS_FACE_DETECT_MODE_SIMPLE to "SIMPLE",
    CameraMetadata.STATISTICS_FACE_DETECT_MODE_FULL to "FULL",
)

fun cameraOisNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF to "OFF", CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON to "ON",
)

fun cameraVideoStabilizationNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_OFF to "OFF", CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_ON to "ON",
    CameraMetadata.CONTROL_VIDEO_STABILIZATION_MODE_PREVIEW_STABILIZATION to "PREVIEW_STABILIZATION",
)

fun cameraRotateAndCropNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.SCALER_ROTATE_AND_CROP_NONE to "NONE", CameraMetadata.SCALER_ROTATE_AND_CROP_90 to "90",
    CameraMetadata.SCALER_ROTATE_AND_CROP_180 to "180", CameraMetadata.SCALER_ROTATE_AND_CROP_270 to "270",
    CameraMetadata.SCALER_ROTATE_AND_CROP_AUTO to "AUTO",
)

fun cameraSettingsOverrideNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.CONTROL_SETTINGS_OVERRIDE_OFF to "OFF", CameraMetadata.CONTROL_SETTINGS_OVERRIDE_ZOOM to "ZOOM",
)

fun cameraDistortionModeNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.DISTORTION_CORRECTION_MODE_OFF to "OFF", CameraMetadata.DISTORTION_CORRECTION_MODE_FAST to "FAST",
    CameraMetadata.DISTORTION_CORRECTION_MODE_HIGH_QUALITY to "HIGH_QUALITY",
)

fun cameraColorFilterName(v: Int): String = named(
    v,
    CameraMetadata.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_RGGB to "RGGB", CameraMetadata.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_GRBG to "GRBG",
    CameraMetadata.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_GBRG to "GBRG", CameraMetadata.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_BGGR to "BGGR",
    CameraMetadata.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_RGB to "RGB (no mosaic)",
    CameraMetadata.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_MONO to "MONO", CameraMetadata.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_NIR to "NIR",
)

fun cameraTimestampSourceName(v: Int): String = named(
    v,
    CameraMetadata.SENSOR_INFO_TIMESTAMP_SOURCE_UNKNOWN to "UNKNOWN (arbitrary start)",
    CameraMetadata.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME to "REALTIME (same clock as SystemClock.elapsedRealtimeNanos)",
)

fun cameraReadoutTimestampName(v: Int): String = named(
    v,
    CameraMetadata.SENSOR_READOUT_TIMESTAMP_NOT_SUPPORTED to "NOT_SUPPORTED",
    CameraMetadata.SENSOR_READOUT_TIMESTAMP_HARDWARE to "HARDWARE",
)

fun cameraPoseReferenceName(v: Int): String = named(
    v,
    CameraMetadata.LENS_POSE_REFERENCE_PRIMARY_CAMERA to "PRIMARY_CAMERA", CameraMetadata.LENS_POSE_REFERENCE_GYROSCOPE to "GYROSCOPE",
    CameraMetadata.LENS_POSE_REFERENCE_UNDEFINED to "UNDEFINED", CameraMetadata.LENS_POSE_REFERENCE_AUTOMOTIVE to "AUTOMOTIVE",
)

fun cameraSyncTypeName(v: Int): String = named(
    v,
    CameraMetadata.LOGICAL_MULTI_CAMERA_SENSOR_SYNC_TYPE_APPROXIMATE to "APPROXIMATE",
    CameraMetadata.LOGICAL_MULTI_CAMERA_SENSOR_SYNC_TYPE_CALIBRATED to "CALIBRATED",
)

fun cameraFocusCalibrationName(v: Int): String = named(
    v,
    CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED to "UNCALIBRATED",
    CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_APPROXIMATE to "APPROXIMATE",
    CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_CALIBRATED to "CALIBRATED",
)

/** Stream use case constants are longs. Values outside the known set are kept, as numbers. */
fun cameraStreamUseCaseNames(values: LongArray?): String? = values?.takeIf { it.isNotEmpty() }?.joinToString(", ") {
    when (it) {
        CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_DEFAULT.toLong() -> "DEFAULT"
        CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_PREVIEW.toLong() -> "PREVIEW"
        CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_STILL_CAPTURE.toLong() -> "STILL_CAPTURE"
        CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_VIDEO_RECORD.toLong() -> "VIDEO_RECORD"
        CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_PREVIEW_VIDEO_STILL.toLong() -> "PREVIEW_VIDEO_STILL"
        CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_VIDEO_CALL.toLong() -> "VIDEO_CALL"
        CameraMetadata.SCALER_AVAILABLE_STREAM_USE_CASES_CROPPED_RAW.toLong() -> "CROPPED_RAW"
        else -> "unknown ($it)"
    }
}

fun cameraDynamicRangeName(profile: Long): String = when (profile) {
    DynamicRangeProfiles.STANDARD -> "STANDARD (8-bit SDR)"
    DynamicRangeProfiles.HLG10 -> "HLG10"
    DynamicRangeProfiles.HDR10 -> "HDR10"
    DynamicRangeProfiles.HDR10_PLUS -> "HDR10_PLUS"
    DynamicRangeProfiles.DOLBY_VISION_10B_HDR_REF -> "DOLBY_VISION_10B_HDR_REF"
    DynamicRangeProfiles.DOLBY_VISION_10B_HDR_REF_PO -> "DOLBY_VISION_10B_HDR_REF_PO"
    DynamicRangeProfiles.DOLBY_VISION_10B_HDR_OEM -> "DOLBY_VISION_10B_HDR_OEM"
    DynamicRangeProfiles.DOLBY_VISION_10B_HDR_OEM_PO -> "DOLBY_VISION_10B_HDR_OEM_PO"
    DynamicRangeProfiles.DOLBY_VISION_8B_HDR_REF -> "DOLBY_VISION_8B_HDR_REF"
    DynamicRangeProfiles.DOLBY_VISION_8B_HDR_REF_PO -> "DOLBY_VISION_8B_HDR_REF_PO"
    DynamicRangeProfiles.DOLBY_VISION_8B_HDR_OEM -> "DOLBY_VISION_8B_HDR_OEM"
    DynamicRangeProfiles.DOLBY_VISION_8B_HDR_OEM_PO -> "DOLBY_VISION_8B_HDR_OEM_PO"
    else -> "unknown ($profile)"
}

fun cameraAePriorityNames(v: IntArray?) = namedList(
    v,
    CameraMetadata.CONTROL_AE_PRIORITY_MODE_OFF to "OFF",
    CameraMetadata.CONTROL_AE_PRIORITY_MODE_SENSOR_EXPOSURE_TIME_PRIORITY to "SENSOR_EXPOSURE_TIME_PRIORITY",
    CameraMetadata.CONTROL_AE_PRIORITY_MODE_SENSOR_SENSITIVITY_PRIORITY to "SENSOR_SENSITIVITY_PRIORITY",
)

/** Name of an ImageFormat or PixelFormat constant as it appears in a stream configuration map. */
fun cameraFormatName(format: Int): String = named(
    format,
    ImageFormat.JPEG to "JPEG", ImageFormat.YUV_420_888 to "YUV_420_888", ImageFormat.RAW_SENSOR to "RAW_SENSOR",
    ImageFormat.RAW10 to "RAW10", ImageFormat.RAW12 to "RAW12", ImageFormat.PRIVATE to "PRIVATE",
    ImageFormat.HEIC to "HEIC", ImageFormat.JPEG_R to "JPEG_R", ImageFormat.YCBCR_P010 to "YCBCR_P010",
    ImageFormat.DEPTH16 to "DEPTH16", ImageFormat.DEPTH_POINT_CLOUD to "DEPTH_POINT_CLOUD", ImageFormat.DEPTH_JPEG to "DEPTH_JPEG",
    ImageFormat.NV21 to "NV21", ImageFormat.YV12 to "YV12", ImageFormat.Y8 to "Y8", ImageFormat.RAW_PRIVATE to "RAW_PRIVATE",
)

/** CamcorderProfile qualities worth asking about, with their names. Time-lapse and high-speed ones follow the plain ones. */
val cameraProfileQualities: List<Pair<Int, String>> = listOf(
    CamcorderProfile.QUALITY_LOW to "low", CamcorderProfile.QUALITY_HIGH to "high", CamcorderProfile.QUALITY_QCIF to "QCIF",
    CamcorderProfile.QUALITY_CIF to "CIF", CamcorderProfile.QUALITY_QVGA to "QVGA", CamcorderProfile.QUALITY_VGA to "VGA",
    CamcorderProfile.QUALITY_480P to "480p", CamcorderProfile.QUALITY_720P to "720p", CamcorderProfile.QUALITY_1080P to "1080p",
    CamcorderProfile.QUALITY_2K to "2K", CamcorderProfile.QUALITY_QHD to "QHD", CamcorderProfile.QUALITY_2160P to "2160p",
    CamcorderProfile.QUALITY_4KDCI to "4K DCI", CamcorderProfile.QUALITY_8KUHD to "8K UHD",
).let { plain ->
    plain + plain.map { (q, n) -> CamcorderProfile.QUALITY_TIME_LAPSE_LOW - CamcorderProfile.QUALITY_LOW + q to "time lapse $n" } + listOf(
        CamcorderProfile.QUALITY_HIGH_SPEED_LOW to "high speed low", CamcorderProfile.QUALITY_HIGH_SPEED_HIGH to "high speed high",
        CamcorderProfile.QUALITY_HIGH_SPEED_480P to "high speed 480p", CamcorderProfile.QUALITY_HIGH_SPEED_720P to "high speed 720p",
        CamcorderProfile.QUALITY_HIGH_SPEED_1080P to "high speed 1080p", CamcorderProfile.QUALITY_HIGH_SPEED_2160P to "high speed 2160p",
    )
}

/** Keys whose name does not start with "android." are added by the vendor. */
fun cameraIsVendorKey(name: String): Boolean = !name.startsWith("android.")

/** Numeric ids first in numeric order, so "2" sorts before "10", then other ids as text. */
fun cameraIdOrder(ids: Collection<String>): List<String> =
    ids.sortedWith(compareBy<String> { it.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it })
