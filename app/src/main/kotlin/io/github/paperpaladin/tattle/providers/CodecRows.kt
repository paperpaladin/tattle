// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.media.MediaCodecInfo
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * Builds a row for one codec. Every value is a property of the device model and its firmware, read
 * from MediaCodecInfo only: no codec is created or configured. idPrefix is "codec.12", tag is the codec
 * name (and the type for type rows), which keeps rows of different codecs apart in search results.
 */
internal class CodecRows(val context: Context, val idPrefix: String, val tag: String) {
    @ChecksSdkIntAtLeast(parameter = 3, lambda = 4)
    inline fun row(name: String, label: Int, source: String, minSdk: Int = 0, read: () -> Any?): Field =
        field(
            "$idPrefix.$name", labelText(label), source, stability = Stability.PERMANENT_HARDWARE, minSdk = minSdk,
        ) { read() ?: FieldValue.Unavailable(context.getString(R.string.codec_absent)) }

    fun labelText(label: Int): String = context.getString(R.string.codec_row_label, context.getString(label), tag)
}

/** The rows of the codec itself: names, flags, kind, types and instance limits. An alias gets three rows that point at the canonical codec. */
internal fun codecIdentityRows(context: Context, c: CodecData): List<Field> {
    val r = CodecRows(context, "codec.${c.index}", c.name)
    val info = c.info
    val heuristic = if (c.hardwareIsHeuristic) context.getString(R.string.codec_heuristic) else ""
    val flagSource = { api: String -> if (c.hardwareIsHeuristic) "name prefix heuristic (OMX.google., c2.android., c2.google. are software); $api needs API 29" else api }
    fun yesNo(v: Boolean) = context.getString(if (v) R.string.codec_yes else R.string.codec_no) + heuristic
    val rows = mutableListOf(
        r.row("name", R.string.codec_name, "MediaCodecInfo.getName()") { info.name },
        r.row("canonical_name", R.string.codec_canonical, "MediaCodecInfo.getCanonicalName()", minSdk = 29) { info.canonicalName },
        r.row("is_alias", R.string.codec_is_alias, "MediaCodecInfo.isAlias()", minSdk = 29) { context.getString(if (info.isAlias) R.string.codec_yes else R.string.codec_no) },
    )
    if (c.isAlias) return rows
    rows += r.row("kind", R.string.codec_kind, "MediaCodecInfo.isEncoder()") {
        context.getString(if (info.isEncoder) R.string.codec_encoder else R.string.codec_decoder)
    }
    rows += r.row("hardware", R.string.codec_hardware, flagSource("MediaCodecInfo.isHardwareAccelerated()")) { yesNo(c.isHardware) }
    rows += r.row("software_only", R.string.codec_software, flagSource("MediaCodecInfo.isSoftwareOnly()")) { yesNo(c.isSoftwareOnly) }
    rows += r.row("vendor", R.string.codec_vendor, flagSource("MediaCodecInfo.isVendor()")) { yesNo(c.isVendor) }
    rows += r.row("security_model", R.string.codec_security_model, "MediaCodecInfo.getSecurityModel()", minSdk = 36) {
        codecSecurityModelName(info.securityModel)
    }
    rows += r.row("supported_types", R.string.codec_types, "MediaCodecInfo.getSupportedTypes()") {
        c.types.getOrThrow().map { it.mime }
    }
    // The limit belongs to the type, so a codec with several types shows one value for each.
    rows += r.row("max_instances", R.string.codec_max_instances, "MediaCodecInfo.CodecCapabilities.getMaxSupportedInstances()", minSdk = 23) {
        c.types.getOrThrow().map { t -> "${t.mime}: ${t.caps.getOrThrow().maxSupportedInstances}" }
    }
    return rows
}

/** Short text for ranges, with the unit named once. */
internal fun codecRange(r: android.util.Range<*>?, unit: String? = null): String? =
    r?.let { codecRangeText(it.lower as Number, it.upper as Number, unit) }

/** A key that is safe in a field id: "video/avc" becomes "video_avc". */
internal fun codecTypeKey(mime: String): String = mime.replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').lowercase()

private val sizes = listOf("720p" to (1280 to 720), "1080p" to (1920 to 1080), "4K" to (3840 to 2160), "8K" to (7680 to 4320))

/** The rows of one type of a non-alias codec. caps is already read, and a failed read becomes one Blocked row. */
internal fun codecTypeRows(context: Context, c: CodecData, t: CodecTypeData): List<Field> {
    val r = CodecRows(context, "codec.${c.index}.${codecTypeKey(t.mime)}", "${c.name}, ${t.mime}")
    val caps = t.caps.getOrElse { e ->
        return listOf(r.row("capabilities", R.string.codec_capabilities, "MediaCodecInfo.getCapabilitiesForType(\"${t.mime}\")") { throw e })
    }
    val src = "MediaCodecInfo.CodecCapabilities"
    val rows = mutableListOf<Field>()
    rows += r.row("profile_levels", R.string.codec_profile_levels, "$src.profileLevels") {
        codecProfileLevelText(t.mime, caps.profileLevels.map { it.profile to it.level }).ifEmpty { null }
    }
    val video = t.mime.startsWith("video/") || caps.videoCapabilities != null
    val audio = t.mime.startsWith("audio/") || caps.audioCapabilities != null
    if (video) {
        rows += r.row("colour_formats", R.string.codec_colour_formats, "$src.colorFormats") {
            codecColourFormatsText(caps.colorFormats.toList()).ifEmpty { null }
        }
        val vc = caps.videoCapabilities
        val v = "$src.getVideoCapabilities()"
        rows += r.row("size_range", R.string.codec_size_range, "$v.getSupportedWidths(), getSupportedHeights()") {
            vc?.let { FieldValue.Ok("width ${codecRange(it.supportedWidths)}, height ${codecRange(it.supportedHeights)}", "px") }
        }
        rows += r.row("alignment", R.string.codec_alignment, "$v.getWidthAlignment(), getHeightAlignment()") {
            vc?.let { FieldValue.Ok("${it.widthAlignment} x ${it.heightAlignment}", "px") }
        }
        rows += r.row("frame_rates", R.string.codec_frame_rates, "$v.getSupportedFrameRates()") {
            vc?.let { FieldValue.Ok(codecRange(it.supportedFrameRates)!!, "fps") }
        }
        rows += r.row("bitrate", R.string.codec_bitrate, "$v.getBitrateRange()") { vc?.let { FieldValue.Ok(codecRange(it.bitrateRange)!!, "bit/s") } }
        rows += r.row("performance_points", R.string.codec_performance_points, "$v.getSupportedPerformancePoints()", 29) {
            vc?.supportedPerformancePoints?.map { p -> p.toString() }?.distinct()?.ifEmpty { null }
        }
        rows += r.row("size_support", R.string.codec_size_support, "$v.isSizeSupported(width, height)") {
            vc?.let { x -> sizes.joinToString("; ") { (label, wh) -> "$label ${if (x.isSizeSupported(wh.first, wh.second)) "yes" else "no"}" } }
        }
        // getAchievableFrameRatesFor returns null when the codec has no figure for that size, and throws for a size it does not support.
        rows += r.row("achievable_frame_rates", R.string.codec_achievable_fps, "$v.getAchievableFrameRatesFor(width, height)", 23) {
            vc?.let { x ->
                sizes.mapNotNull { (label, wh) ->
                    runCatching { x.getAchievableFrameRatesFor(wh.first, wh.second) }.getOrNull()?.let { "$label ${codecRange(it)}" }
                }.joinToString("; ").ifEmpty { null }?.let { FieldValue.Ok(it, "fps") }
            }
        }
    }
    if (audio) {
        val ac = caps.audioCapabilities
        val a = "$src.getAudioCapabilities()"
        rows += r.row("sample_rates", R.string.codec_sample_rates, "$a.getSupportedSampleRates(), getSupportedSampleRateRanges()") {
            ac?.let {
                val discrete = it.supportedSampleRates
                FieldValue.Ok(
                    if (discrete != null && discrete.isNotEmpty()) discrete.joinToString(", ") else it.supportedSampleRateRanges.joinToString(", ") { r2 -> codecRange(r2)!! },
                    "Hz",
                )
            }
        }
        rows += r.row("max_channels", R.string.codec_max_channels, "$a.getMaxInputChannelCount()") { ac?.let { FieldValue.Ok(it.maxInputChannelCount.toString(), "channels") } }
        rows += r.row("channel_ranges", R.string.codec_channel_ranges, "$a.getInputChannelCountRanges(), getMinInputChannelCount()", 31) {
            ac?.let { x -> "minimum ${x.minInputChannelCount}; ranges ${x.inputChannelCountRanges.joinToString(", ") { r2 -> codecRange(r2)!! }}" }
        }
        rows += r.row("audio_bitrate", R.string.codec_bitrate, "$a.getBitrateRange()") { ac?.let { FieldValue.Ok(codecRange(it.bitrateRange)!!, "bit/s") } }
    }
    if (c.info.isEncoder) {
        val ec = caps.encoderCapabilities
        val e = "$src.getEncoderCapabilities()"
        rows += r.row("bitrate_modes", R.string.codec_bitrate_modes, "$e.isBitrateModeSupported(mode)") {
            ec?.let { x ->
                CODEC_BITRATE_MODES.filter { (mode, _) ->
                    // CBR_FD is API 31. An older release reports the constant as unsupported or throws, and both mean "not offered".
                    runCatching { x.isBitrateModeSupported(mode) }.getOrDefault(false)
                }.map { it.second }.ifEmpty { listOf(context.getString(R.string.codec_none)) }
            }
        }
        rows += r.row("complexity_range", R.string.codec_complexity, "$e.getComplexityRange()") { ec?.let { codecRange(it.complexityRange) } }
        rows += r.row("quality_range", R.string.codec_quality, "$e.getQualityRange()", 28) { ec?.let { codecRange(it.qualityRange) } }
        rows += r.row("layering_schemas", R.string.codec_layering, "$e.getSupportedLayeringSchemas()", 37) {
            ec?.supportedLayeringSchemas?.toList()?.ifEmpty { null }
        }
    }
    rows += r.row("features", R.string.codec_features, "$src.isFeatureSupported(feature), isFeatureRequired(feature)") {
        codecFeatureText(
            CODEC_FEATURES.map { f ->
                // A constant newer than the device is just a string the codec does not know, so the API level is checked first.
                if (Build.VERSION.SDK_INT < f.sdk) {
                    CodecFeatureState(f, null, null)
                } else {
                    CodecFeatureState(f, caps.isFeatureSupported(f.key), runCatching { caps.isFeatureRequired(f.key) }.getOrDefault(false))
                }
            },
        )
    }
    rows += r.row("default_format", R.string.codec_default_format, "$src.getDefaultFormat()", 21) {
        // The default format is a MediaFormat. Its toString is "{key=value, ...}" and is empty on most codecs.
        caps.defaultFormat?.toString()?.takeIf { it.length > 2 }
    }
    return rows
}
