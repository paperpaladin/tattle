// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the newer constants are plain ints and are safe to pass on older releases.
// DEPRECATION: HdrCapabilities.getSupportedHdrTypes is deprecated in API 34 but is the only source before it.
@file:Suppress("InlinedApi", "DEPRECATION")

package io.github.paperpaladin.tattle.providers

import android.hardware.DataSpace
import android.hardware.HardwareBuffer
import android.hardware.LutProperties
import android.os.Build
import android.view.Display
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

private fun hz(value: Float) = FieldValue.Ok(trimNumber(value), "Hz")

private fun modeText(mode: Display.Mode): String = formatMode(
    mode.modeId, mode.physicalWidth, mode.physicalHeight, mode.refreshRate,
    if (Build.VERSION.SDK_INT >= 31) mode.alternativeRefreshRates else null,
    if (Build.VERSION.SDK_INT >= 34) mode.supportedHdrTypes else null,
)

/** Refresh rate, display modes and frame timing. */
internal fun DisplayRows.modes(): List<Field> = listOf(
    // The rate of the active mode. The user's smooth display setting and the system's own switching
    // change it, so it is a weaker signal than the list of modes.
    row("refresh_rate", R.string.dp_refresh_rate, "Display.getRefreshRate()", stability = Stability.USER_CHANGEABLE) {
        hz(display.refreshRate)
    },
    // The reference says this only covers the display's default modes and points to getSupportedModes().
    row(
        "supported_refresh_rates", R.string.dp_supported_refresh_rates, "Display.getSupportedRefreshRates()",
        stability = Stability.PERMANENT_HARDWARE,
    ) { FieldValue.Ok(display.supportedRefreshRates.sorted().joinToString(", ") { trimNumber(it) }, "Hz") },
    row("mode", R.string.dp_mode, "Display.getMode()", stability = Stability.USER_CHANGEABLE) {
        modeText(display.mode)
    },
    // Each mode carries its alternative refresh rates (API 31) and its HDR types (API 34) where the
    // release has them. The mode list is fixed by the panel and is the same on every unit of a model.
    row("modes", R.string.dp_modes, "Display.getSupportedModes()", stability = Stability.PERMANENT_HARDWARE) {
        display.supportedModes.sortedBy { it.modeId }.joinToString("\n") { modeText(it) }
    },
    row("mode_count", R.string.dp_mode_count, "Display.getSupportedModes().length", stability = Stability.PERMANENT_HARDWARE) {
        display.supportedModes.size
    },
    row(
        "adaptive_refresh_rate", R.string.dp_arr, "Display.hasArrSupport()",
        minSdk = 36, stability = Stability.PERMANENT_HARDWARE,
    ) { display.hasArrSupport() },
    row(
        "suggested_frame_rate.normal", R.string.dp_suggested_rate_normal,
        "Display.getSuggestedFrameRate(FRAME_RATE_CATEGORY_NORMAL)", minSdk = 36,
    ) { hz(display.getSuggestedFrameRate(Display.FRAME_RATE_CATEGORY_NORMAL)) },
    row(
        "suggested_frame_rate.high", R.string.dp_suggested_rate_high,
        "Display.getSuggestedFrameRate(FRAME_RATE_CATEGORY_HIGH)", minSdk = 36,
    ) { hz(display.getSuggestedFrameRate(Display.FRAME_RATE_CATEGORY_HIGH)) },
    // Added in API 37: the framework's table of scroll velocity against the frame rate it asks for.
    row(
        "frame_rate_velocity", R.string.dp_frame_rate_velocity, "Display.getFrameRateVelocityMapping()",
        minSdk = 37, stability = Stability.PERMANENT_HARDWARE,
    ) {
        display.frameRateVelocityMapping.map { s(R.string.dp_frame_rate_velocity_entry, trimNumber(it.framePerSecond), trimNumber(it.dpPerSecond)) }
            .ifEmpty { FieldValue.Unavailable(s(R.string.dp_none)) }
    },
    row(
        "minimal_post_processing", R.string.dp_minimal_post_processing,
        "Display.isMinimalPostProcessingSupported()", minSdk = 30, stability = Stability.PERMANENT_HARDWARE,
    ) { display.isMinimalPostProcessingSupported },
    row("app_vsync_offset", R.string.dp_app_vsync_offset, "Display.getAppVsyncOffsetNanos()") {
        FieldValue.Ok(display.appVsyncOffsetNanos.toString(), "ns")
    },
    row("presentation_deadline", R.string.dp_presentation_deadline, "Display.getPresentationDeadlineNanos()") {
        FieldValue.Ok(display.presentationDeadlineNanos.toString(), "ns")
    },
)

private fun nits(value: Float, none: String): FieldValue =
    luminance(value)?.let { FieldValue.Ok(it, "cd/m²") } ?: FieldValue.Unavailable(none)

// Buffer encodings worth asking the composer about: plain sRGB, the two HDR transfer functions, and
// extended-range sRGB in half floats.
private val overlayCombinations = listOf(
    Triple("sRGB RGBA_8888", DataSpace.DATASPACE_SRGB, HardwareBuffer.RGBA_8888),
    Triple("BT.2020 PQ RGBA_1010102", DataSpace.DATASPACE_BT2020_PQ, HardwareBuffer.RGBA_1010102),
    Triple("BT.2020 HLG RGBA_1010102", DataSpace.DATASPACE_BT2020_HLG, HardwareBuffer.RGBA_1010102),
    Triple("scRGB RGBA_FP16", DataSpace.DATASPACE_SCRGB, HardwareBuffer.RGBA_FP16),
)

@RequiresApi(36)
private fun lutText(lut: LutProperties): String {
    val dimension = when (lut.dimension) {
        LutProperties.ONE_DIMENSION -> "1D"
        LutProperties.THREE_DIMENSION -> "3D"
        else -> "dimension ${lut.dimension}"
    }
    return "$dimension, size ${lut.size}, sampling keys ${lut.samplingKeys.joinToString("/")}"
}

/** HDR capabilities, colour gamut, HDR headroom and hardware overlay support. */
internal fun DisplayRows.hdr(): List<Field> {
    val caps = runCatching { display.hdrCapabilities }
    val noHdr = s(R.string.dp_no_hdr_capabilities)
    val notReported = s(R.string.dp_not_reported)
    val hardware = Stability.PERMANENT_HARDWARE
    return listOf(
        // Deprecated in API 34 in favour of the per-mode list in the next row. HDR10+ was added to the
        // constants in API 29 and HLG+ in API 37, so older releases cannot report those two.
        row("hdr.types", R.string.dp_hdr_types, "Display.getHdrCapabilities().getSupportedHdrTypes()", stability = hardware) {
            caps.getOrThrow()?.let { hdrTypeNames(it.supportedHdrTypes, s(R.string.dp_none)) } ?: FieldValue.Unavailable(noHdr)
        },
        row(
            "hdr.mode_types", R.string.dp_hdr_mode_types, "Display.getMode().getSupportedHdrTypes()",
            minSdk = 34, stability = hardware,
        ) { hdrTypeNames(display.mode.supportedHdrTypes, s(R.string.dp_none)) },
        row(
            "hdr.max_luminance", R.string.dp_hdr_max_luminance,
            "Display.getHdrCapabilities().getDesiredMaxLuminance()", stability = hardware,
        ) { caps.getOrThrow()?.let { nits(it.desiredMaxLuminance, notReported) } ?: FieldValue.Unavailable(noHdr) },
        row(
            "hdr.max_average_luminance", R.string.dp_hdr_max_average_luminance,
            "Display.getHdrCapabilities().getDesiredMaxAverageLuminance()", stability = hardware,
        ) { caps.getOrThrow()?.let { nits(it.desiredMaxAverageLuminance, notReported) } ?: FieldValue.Unavailable(noHdr) },
        row(
            "hdr.min_luminance", R.string.dp_hdr_min_luminance,
            "Display.getHdrCapabilities().getDesiredMinLuminance()", stability = hardware,
        ) { caps.getOrThrow()?.let { nits(it.desiredMinLuminance, notReported) } ?: FieldValue.Unavailable(noHdr) },
        row("hdr.is_hdr", R.string.dp_is_hdr, "Display.isHdr()", stability = hardware) { display.isHdr },
        row("wide_color_gamut", R.string.dp_wide_color_gamut, "Display.isWideColorGamut()", stability = hardware) {
            display.isWideColorGamut
        },
        row(
            "wide_gamut_color_space", R.string.dp_wide_gamut_color_space,
            "Display.getPreferredWideGamutColorSpace()", minSdk = 29, stability = hardware,
        ) { display.preferredWideGamutColorSpace?.name ?: FieldValue.Unavailable(s(R.string.dp_no_wide_gamut)) },
        row(
            "hdr.sdr_ratio_available", R.string.dp_hdr_sdr_ratio_available, "Display.isHdrSdrRatioAvailable()",
            minSdk = 34, stability = hardware,
        ) { display.isHdrSdrRatioAvailable },
        // Target HDR peak brightness over SDR white, right now. It moves with screen brightness and with
        // what is on screen, and reads 1 when the display cannot report it.
        row("hdr.sdr_ratio", R.string.dp_hdr_sdr_ratio, "Display.getHdrSdrRatio()", minSdk = 34) {
            trimNumber(display.hdrSdrRatio, 3)
        },
        row(
            "hdr.highest_sdr_ratio", R.string.dp_hdr_highest_sdr_ratio, "Display.getHighestHdrSdrRatio()",
            minSdk = 36, stability = hardware,
        ) { trimNumber(display.highestHdrSdrRatio, 3) },
        row(
            "overlay.mixed_color_spaces", R.string.dp_overlay_mixed, "Display.getOverlaySupport().isMixedColorSpacesSupported()",
            minSdk = 35, stability = hardware,
        ) { display.overlaySupport.isMixedColorSpacesSupported },
        row(
            "overlay.combinations", R.string.dp_overlay_combinations,
            "Display.getOverlaySupport().isCombinationSupported(dataspace, format)", minSdk = 35, stability = hardware,
        ) {
            val overlay = display.overlaySupport
            overlayCombinations.joinToString("\n") { (name, dataSpace, format) ->
                "$name: ${overlay.isCombinationSupported(dataSpace, format)}"
            }
        },
        row(
            "overlay.luts", R.string.dp_overlay_luts, "Display.getOverlaySupport().getLutProperties()",
            minSdk = 36, stability = hardware,
        ) {
            display.overlaySupport.lutProperties?.map { lutText(it) }?.ifEmpty { null }
                ?: FieldValue.Unavailable(s(R.string.dp_none))
        },
    )
}
