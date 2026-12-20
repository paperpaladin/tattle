// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the constants are plain ints and are safe to use on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaCodecInfo.CodecCapabilities as Caps
import android.media.MediaCodecInfo.CodecProfileLevel as P
import android.media.MediaCodecInfo.EncoderCapabilities as Enc

// Pure name tables for the codec tab. Nothing here touches a device, so it is unit tested.
// Decoded names are values, not labels, and stay in English next to the constant they name.

private fun table(vararg pairs: Pair<Int, String>): Map<Int, String> = mapOf(*pairs)

private val avcProfiles = table(
    P.AVCProfileBaseline to "Baseline", P.AVCProfileMain to "Main", P.AVCProfileExtended to "Extended", P.AVCProfileHigh to "High",
    P.AVCProfileHigh10 to "High 10", P.AVCProfileHigh422 to "High 4:2:2", P.AVCProfileHigh444 to "High 4:4:4",
    P.AVCProfileConstrainedBaseline to "Constrained Baseline", P.AVCProfileConstrainedHigh to "Constrained High",
)
private val avcLevels = table(
    P.AVCLevel1 to "1", P.AVCLevel1b to "1b", P.AVCLevel11 to "1.1", P.AVCLevel12 to "1.2", P.AVCLevel13 to "1.3",
    P.AVCLevel2 to "2", P.AVCLevel21 to "2.1", P.AVCLevel22 to "2.2", P.AVCLevel3 to "3", P.AVCLevel31 to "3.1",
    P.AVCLevel32 to "3.2", P.AVCLevel4 to "4", P.AVCLevel41 to "4.1", P.AVCLevel42 to "4.2", P.AVCLevel5 to "5",
    P.AVCLevel51 to "5.1", P.AVCLevel52 to "5.2", P.AVCLevel6 to "6", P.AVCLevel61 to "6.1", P.AVCLevel62 to "6.2",
)
private val hevcProfiles = table(
    P.HEVCProfileMain to "Main", P.HEVCProfileMain10 to "Main 10", P.HEVCProfileMainStill to "Main Still Picture",
    P.HEVCProfileMain10HDR10 to "Main 10 HDR10", P.HEVCProfileMain10HDR10Plus to "Main 10 HDR10+",
)
private val hevcLevels = table(
    P.HEVCMainTierLevel1 to "Main tier 1", P.HEVCHighTierLevel1 to "High tier 1",
    P.HEVCMainTierLevel2 to "Main tier 2", P.HEVCHighTierLevel2 to "High tier 2",
    P.HEVCMainTierLevel21 to "Main tier 2.1", P.HEVCHighTierLevel21 to "High tier 2.1",
    P.HEVCMainTierLevel3 to "Main tier 3", P.HEVCHighTierLevel3 to "High tier 3",
    P.HEVCMainTierLevel31 to "Main tier 3.1", P.HEVCHighTierLevel31 to "High tier 3.1",
    P.HEVCMainTierLevel4 to "Main tier 4", P.HEVCHighTierLevel4 to "High tier 4",
    P.HEVCMainTierLevel41 to "Main tier 4.1", P.HEVCHighTierLevel41 to "High tier 4.1",
    P.HEVCMainTierLevel5 to "Main tier 5", P.HEVCHighTierLevel5 to "High tier 5",
    P.HEVCMainTierLevel51 to "Main tier 5.1", P.HEVCHighTierLevel51 to "High tier 5.1",
    P.HEVCMainTierLevel52 to "Main tier 5.2", P.HEVCHighTierLevel52 to "High tier 5.2",
    P.HEVCMainTierLevel6 to "Main tier 6", P.HEVCHighTierLevel6 to "High tier 6",
    P.HEVCMainTierLevel61 to "Main tier 6.1", P.HEVCHighTierLevel61 to "High tier 6.1",
    P.HEVCMainTierLevel62 to "Main tier 6.2", P.HEVCHighTierLevel62 to "High tier 6.2",
)
private val vp9Profiles = table(
    P.VP9Profile0 to "Profile 0", P.VP9Profile1 to "Profile 1", P.VP9Profile2 to "Profile 2", P.VP9Profile3 to "Profile 3",
    P.VP9Profile2HDR to "Profile 2 HDR10", P.VP9Profile3HDR to "Profile 3 HDR10",
    P.VP9Profile2HDR10Plus to "Profile 2 HDR10+", P.VP9Profile3HDR10Plus to "Profile 3 HDR10+",
)
private val vp9Levels = table(
    P.VP9Level1 to "1", P.VP9Level11 to "1.1", P.VP9Level2 to "2", P.VP9Level21 to "2.1", P.VP9Level3 to "3",
    P.VP9Level31 to "3.1", P.VP9Level4 to "4", P.VP9Level41 to "4.1", P.VP9Level5 to "5", P.VP9Level51 to "5.1",
    P.VP9Level52 to "5.2", P.VP9Level6 to "6", P.VP9Level61 to "6.1", P.VP9Level62 to "6.2",
)
private val av1Profiles = table(
    P.AV1ProfileMain8 to "Main 8", P.AV1ProfileMain10 to "Main 10",
    P.AV1ProfileMain10HDR10 to "Main 10 HDR10", P.AV1ProfileMain10HDR10Plus to "Main 10 HDR10+",
)
private val av1Levels = table(
    P.AV1Level2 to "2.0", P.AV1Level21 to "2.1", P.AV1Level22 to "2.2", P.AV1Level23 to "2.3",
    P.AV1Level3 to "3.0", P.AV1Level31 to "3.1", P.AV1Level32 to "3.2", P.AV1Level33 to "3.3",
    P.AV1Level4 to "4.0", P.AV1Level41 to "4.1", P.AV1Level42 to "4.2", P.AV1Level43 to "4.3",
    P.AV1Level5 to "5.0", P.AV1Level51 to "5.1", P.AV1Level52 to "5.2", P.AV1Level53 to "5.3",
    P.AV1Level6 to "6.0", P.AV1Level61 to "6.1", P.AV1Level62 to "6.2", P.AV1Level63 to "6.3",
    P.AV1Level7 to "7.0", P.AV1Level71 to "7.1", P.AV1Level72 to "7.2", P.AV1Level73 to "7.3",
)
private val h263Profiles = table(
    P.H263ProfileBaseline to "Baseline", P.H263ProfileH320Coding to "H.320 Coding", P.H263ProfileBackwardCompatible to "Backward Compatible",
    P.H263ProfileISWV2 to "ISW v2", P.H263ProfileISWV3 to "ISW v3", P.H263ProfileHighCompression to "High Compression",
    P.H263ProfileInternet to "Internet", P.H263ProfileInterlace to "Interlace", P.H263ProfileHighLatency to "High Latency",
)
private val h263Levels = table(
    P.H263Level10 to "10", P.H263Level20 to "20", P.H263Level30 to "30", P.H263Level40 to "40",
    P.H263Level45 to "45", P.H263Level50 to "50", P.H263Level60 to "60", P.H263Level70 to "70",
)
private val mpeg4Profiles = table(
    P.MPEG4ProfileSimple to "Simple", P.MPEG4ProfileSimpleScalable to "Simple Scalable", P.MPEG4ProfileCore to "Core",
    P.MPEG4ProfileMain to "Main", P.MPEG4ProfileNbit to "N-bit", P.MPEG4ProfileScalableTexture to "Scalable Texture",
    P.MPEG4ProfileSimpleFace to "Simple Face", P.MPEG4ProfileSimpleFBA to "Simple FBA", P.MPEG4ProfileBasicAnimated to "Basic Animated",
    P.MPEG4ProfileHybrid to "Hybrid", P.MPEG4ProfileAdvancedRealTime to "Advanced Real Time", P.MPEG4ProfileCoreScalable to "Core Scalable",
    P.MPEG4ProfileAdvancedCoding to "Advanced Coding", P.MPEG4ProfileAdvancedCore to "Advanced Core",
    P.MPEG4ProfileAdvancedScalable to "Advanced Scalable", P.MPEG4ProfileAdvancedSimple to "Advanced Simple",
)
private val mpeg4Levels = table(
    P.MPEG4Level0 to "0", P.MPEG4Level0b to "0b", P.MPEG4Level1 to "1", P.MPEG4Level2 to "2", P.MPEG4Level3 to "3",
    P.MPEG4Level3b to "3b", P.MPEG4Level4 to "4", P.MPEG4Level4a to "4a", P.MPEG4Level5 to "5", P.MPEG4Level6 to "6",
)
private val mpeg2Profiles = table(
    P.MPEG2ProfileSimple to "Simple", P.MPEG2ProfileMain to "Main", P.MPEG2Profile422 to "4:2:2",
    P.MPEG2ProfileSNR to "SNR Scalable", P.MPEG2ProfileSpatial to "Spatial Scalable", P.MPEG2ProfileHigh to "High",
)
private val mpeg2Levels = table(
    P.MPEG2LevelLL to "Low", P.MPEG2LevelML to "Main", P.MPEG2LevelH14 to "High 1440", P.MPEG2LevelHL to "High", P.MPEG2LevelHP to "High P",
)
private val vp8Profiles = table(P.VP8ProfileMain to "Main")
private val vp8Levels = table(
    P.VP8Level_Version0 to "Version 0", P.VP8Level_Version1 to "Version 1", P.VP8Level_Version2 to "Version 2", P.VP8Level_Version3 to "Version 3",
)
private val dvProfiles = table(
    P.DolbyVisionProfileDvavPer to "dvav.per", P.DolbyVisionProfileDvavPen to "dvav.pen",
    P.DolbyVisionProfileDvheDer to "dvhe.der", P.DolbyVisionProfileDvheDen to "dvhe.den", P.DolbyVisionProfileDvheDtr to "dvhe.dtr (profile 5)",
    P.DolbyVisionProfileDvheStn to "dvhe.stn (profile 5)", P.DolbyVisionProfileDvheDth to "dvhe.dth", P.DolbyVisionProfileDvheDtb to "dvhe.dtb (profile 7)",
    P.DolbyVisionProfileDvheSt to "dvhe.st (profile 8.4)", P.DolbyVisionProfileDvavSe to "dvav.se (profile 9)", P.DolbyVisionProfileDvav110 to "dvav.110 (profile 10)",
)
private val dvLevels = table(
    P.DolbyVisionLevelHd24 to "HD 24", P.DolbyVisionLevelHd30 to "HD 30", P.DolbyVisionLevelFhd24 to "FHD 24",
    P.DolbyVisionLevelFhd30 to "FHD 30", P.DolbyVisionLevelFhd60 to "FHD 60", P.DolbyVisionLevelUhd24 to "UHD 24",
    P.DolbyVisionLevelUhd30 to "UHD 30", P.DolbyVisionLevelUhd48 to "UHD 48", P.DolbyVisionLevelUhd60 to "UHD 60",
    P.DolbyVisionLevelUhd120 to "UHD 120", P.DolbyVisionLevel8k30 to "8K 30", P.DolbyVisionLevel8k60 to "8K 60",
)
private val aacProfiles = table(
    P.AACObjectMain to "Main", P.AACObjectLC to "LC", P.AACObjectSSR to "SSR", P.AACObjectLTP to "LTP", P.AACObjectHE to "HE (SBR)",
    P.AACObjectScalable to "Scalable", P.AACObjectERLC to "ER LC", P.AACObjectERScalable to "ER Scalable", P.AACObjectLD to "LD",
    P.AACObjectHE_PS to "HE v2 (PS)", P.AACObjectELD to "ELD", P.AACObjectXHE to "xHE",
)

private fun hex(v: Int) = "0x" + Integer.toHexString(v)

/** Profile name for a MIME type, or "profile 0x.." when this table does not know it. Profile and level are separate numbers. */
fun codecProfileName(mime: String, profile: Int): String =
    profileTable(mime)?.get(profile) ?: "profile ${hex(profile)}"

/** Level name for a MIME type, or "level 0x.." when unknown. */
fun codecLevelName(mime: String, level: Int): String =
    levelTable(mime)?.get(level)?.let { "level $it" } ?: "level ${hex(level)}"

private fun profileTable(mime: String): Map<Int, String>? = when (mime.lowercase()) {
    MediaFormat.MIMETYPE_VIDEO_AVC -> avcProfiles
    MediaFormat.MIMETYPE_VIDEO_HEVC -> hevcProfiles
    MediaFormat.MIMETYPE_VIDEO_VP9 -> vp9Profiles
    MediaFormat.MIMETYPE_VIDEO_AV1 -> av1Profiles
    MediaFormat.MIMETYPE_VIDEO_H263 -> h263Profiles
    MediaFormat.MIMETYPE_VIDEO_MPEG4 -> mpeg4Profiles
    MediaFormat.MIMETYPE_VIDEO_MPEG2 -> mpeg2Profiles
    MediaFormat.MIMETYPE_VIDEO_VP8 -> vp8Profiles
    MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION -> dvProfiles
    MediaFormat.MIMETYPE_AUDIO_AAC -> aacProfiles
    else -> null
}

private fun levelTable(mime: String): Map<Int, String>? = when (mime.lowercase()) {
    MediaFormat.MIMETYPE_VIDEO_AVC -> avcLevels
    MediaFormat.MIMETYPE_VIDEO_HEVC -> hevcLevels
    MediaFormat.MIMETYPE_VIDEO_VP9 -> vp9Levels
    MediaFormat.MIMETYPE_VIDEO_AV1 -> av1Levels
    MediaFormat.MIMETYPE_VIDEO_H263 -> h263Levels
    MediaFormat.MIMETYPE_VIDEO_MPEG4 -> mpeg4Levels
    MediaFormat.MIMETYPE_VIDEO_MPEG2 -> mpeg2Levels
    MediaFormat.MIMETYPE_VIDEO_VP8 -> vp8Levels
    MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION -> dvLevels
    else -> null
}

/**
 * Profile and level pairs as one text: "High (level 4, level 4.1); Main (...)". Levels of one profile are
 * joined, profiles keep first-seen order. A type without level names (audio) shows the profile alone when
 * the level is 0.
 */
fun codecProfileLevelText(mime: String, pairs: List<Pair<Int, Int>>): String =
    pairs.groupBy({ it.first }, { it.second }).entries.joinToString("; ") { (profile, levels) ->
        val name = codecProfileName(mime, profile)
        val real = levels.filter { it != 0 }.distinct().sorted()
        if (real.isEmpty()) name else "$name (${real.joinToString(", ") { codecLevelName(mime, it) }})"
    }

private val colourFormats = mapOf(
    1 to "Monochrome", 2 to "RGB332", 3 to "RGB444", 4 to "ARGB4444", 5 to "ARGB1555", 6 to "RGB565", 7 to "BGR565",
    8 to "RGB666", 9 to "ARGB1665", 10 to "ARGB1666", 11 to "RGB888", 12 to "BGR888", 13 to "ARGB1887", 14 to "ARGB1888",
    15 to "BGRA8888", 16 to "ARGB8888", 17 to "YUV411 planar", 18 to "YUV411 packed planar", 19 to "YUV420 planar",
    20 to "YUV420 packed planar", 21 to "YUV420 semi-planar", 22 to "YUV422 planar", 23 to "YUV422 packed planar",
    24 to "YUV422 semi-planar", 25 to "YCbYCr", 26 to "YCrYCb", 27 to "CbYCrY", 28 to "CrYCbY", 29 to "YUV444 interleaved",
    30 to "Raw Bayer 8-bit", 31 to "Raw Bayer 10-bit", 32 to "Raw Bayer 8-bit compressed", 33 to "L2", 34 to "L4", 35 to "L8",
    36 to "L16", 37 to "L24", 38 to "L32", 39 to "YUV420 packed semi-planar", 40 to "YUV422 packed semi-planar",
    41 to "BGR666", 42 to "ARGB6666", 43 to "ABGR6666",
    Caps.COLOR_FormatSurface to "Surface", Caps.COLOR_FormatYUV420Flexible to "YUV420 flexible",
    Caps.COLOR_FormatYUV422Flexible to "YUV422 flexible", Caps.COLOR_FormatYUV444Flexible to "YUV444 flexible",
    Caps.COLOR_FormatRGBFlexible to "RGB flexible", Caps.COLOR_FormatRGBAFlexible to "RGBA flexible",
    Caps.COLOR_Format32bitABGR2101010 to "ABGR 2-10-10-10", Caps.COLOR_FormatYUVP010 to "YUV P010",
)

/** "YUV420 flexible (0x7f420888)". An unknown value is shown as hex only. */
fun codecColourFormatName(format: Int): String =
    colourFormats[format]?.let { "$it (${hex(format)})" } ?: hex(format)

/** All colour formats of one type as one text, in numeric order. */
fun codecColourFormatsText(formats: List<Int>): String = formats.distinct().sorted().joinToString(", ") { codecColourFormatName(it) }

/** The bitrate modes of EncoderCapabilities, in the order they are listed. */
val CODEC_BITRATE_MODES: List<Pair<Int, String>> = listOf(
    Enc.BITRATE_MODE_CQ to "CQ (constant quality)",
    Enc.BITRATE_MODE_VBR to "VBR (variable bitrate)",
    Enc.BITRATE_MODE_CBR to "CBR (constant bitrate)",
    Enc.BITRATE_MODE_CBR_FD to "CBR-FD (constant bitrate, frame dropping allowed)",
)

fun codecBitrateModeName(mode: Int): String = CODEC_BITRATE_MODES.firstOrNull { it.first == mode }?.second ?: "mode $mode"

/** One feature flag the tab reports. sdk is the API level that added the constant. */
data class CodecFeature(val key: String, val label: String, val sdk: Int)

val CODEC_FEATURES: List<CodecFeature> = listOf(
    CodecFeature(Caps.FEATURE_AdaptivePlayback, "adaptive playback", 19),
    CodecFeature(Caps.FEATURE_SecurePlayback, "secure playback", 21),
    CodecFeature(Caps.FEATURE_TunneledPlayback, "tunnelled playback", 21),
    CodecFeature(Caps.FEATURE_LowLatency, "low latency", 30),
    CodecFeature(Caps.FEATURE_IntraRefresh, "intra refresh", 24),
    CodecFeature(Caps.FEATURE_MultipleFrames, "multiple frames", 29),
    CodecFeature(Caps.FEATURE_PartialFrame, "partial frame", 26),
    CodecFeature(Caps.FEATURE_DynamicTimestamp, "dynamic timestamp", 29),
    CodecFeature(Caps.FEATURE_FrameParsing, "frame parsing", 29),
    CodecFeature(Caps.FEATURE_QpBounds, "QP bounds", 31),
    CodecFeature(Caps.FEATURE_EncodingStatistics, "encoding statistics", 33),
    CodecFeature(Caps.FEATURE_HdrEditing, "HDR editing", 33),
    CodecFeature(Caps.FEATURE_DetachedSurface, "detached surface", 35),
    CodecFeature(Caps.FEATURE_DynamicColorAspects, "dynamic colour aspects", 35),
    CodecFeature(Caps.FEATURE_HlgEditing, "HLG editing", 35),
    CodecFeature(Caps.FEATURE_Roi, "region of interest", 35),
)

/** What one feature read gave. A null supported means the platform is older than the constant. */
data class CodecFeatureState(val feature: CodecFeature, val supported: Boolean?, val required: Boolean?)

/** "supported: a, b (required); not supported: c; not known on this release: d (API 35)". */
fun codecFeatureText(states: List<CodecFeatureState>): String {
    val parts = mutableListOf<String>()
    val yes = states.filter { it.supported == true }
    parts += "supported: " + yes.joinToString(", ") { it.feature.label + if (it.required == true) " (required)" else "" }.ifEmpty { "none" }
    // A required feature that is not supported would be a contradiction, so it is shown rather than hidden.
    val no = states.filter { it.supported == false }
    if (no.isNotEmpty()) {
        parts += "not supported: " + no.joinToString(", ") { it.feature.label + if (it.required == true) " (but marked required)" else "" }
    }
    val unknown = states.filter { it.supported == null }
    if (unknown.isNotEmpty()) parts += "not known on this release: " + unknown.joinToString(", ") { "${it.feature.label} (API ${it.feature.sdk})" }
    return parts.joinToString("; ")
}

fun codecSecurityModelName(model: Int): String = when (model) {
    MediaCodecInfo.SECURITY_MODEL_SANDBOXED -> "sandboxed"
    MediaCodecInfo.SECURITY_MODEL_MEMORY_SAFE -> "memory safe"
    else -> "model $model"
}

/** "1280 to 3840" or "1280" when both ends match, with an optional unit. */
fun codecRangeText(low: Number, high: Number, unit: String? = null): String {
    val a = trimNumber(low.toDouble())
    val b = trimNumber(high.toDouble())
    return (if (a == b) a else "$a to $b") + (unit?.let { " $it" } ?: "")
}
