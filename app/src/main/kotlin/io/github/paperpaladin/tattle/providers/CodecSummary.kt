// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the constants are plain ints and are safe to use on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.media.MediaFormat
import android.media.MediaCodecInfo.CodecProfileLevel as P

// Pure reduction of the codec list to the summary rows. The input is plain Kotlin data, built once
// from MediaCodecInfo, so the arithmetic is unit tested without a device.

/** What one codec offers for one MIME type. Video and audio limits are null when the type has none. */
data class CodecTypeDesc(
    val mime: String,
    val profileLevels: List<Pair<Int, Int>> = emptyList(),
    val maxWidth: Int? = null,
    val maxHeight: Int? = null,
    /** Highest frame rate the codec reaches at the largest size. */
    val fpsAtMaxSize: Int? = null,
    /** Highest frame rate over every size. */
    val maxFps: Int? = null,
    val maxChannels: Int? = null,
    val maxSampleRate: Int? = null,
)

data class CodecDesc(
    val name: String,
    val canonicalName: String,
    val isAlias: Boolean,
    val isEncoder: Boolean,
    val isHardware: Boolean,
    val isVendor: Boolean,
    val types: List<CodecTypeDesc>,
)

/**
 * Before API 29 there is no flag, only the name. Google's software codecs use these prefixes. A codec
 * with any other name is taken to be hardware, which is a guess: a vendor can ship a software codec
 * under its own name.
 */
fun codecIsSoftwareByName(name: String): Boolean =
    name.startsWith("OMX.google.") || name.startsWith("c2.android.") || name.startsWith("c2.google.")

data class CodecCounts(
    val total: Int, val decoders: Int, val encoders: Int, val hardware: Int, val software: Int, val vendor: Int, val aliases: Int,
)

/** Counts over the whole list, aliases included. A codec that is not hardware accelerated counts as software. */
fun codecCounts(codecs: List<CodecDesc>) = CodecCounts(
    total = codecs.size,
    decoders = codecs.count { !it.isEncoder },
    encoders = codecs.count { it.isEncoder },
    hardware = codecs.count { it.isHardware },
    software = codecs.count { !it.isHardware },
    vendor = codecs.count { it.isVendor },
    aliases = codecs.count { it.isAlias },
)

/** The best codec of one group: the largest size, with the frame rates it reaches. Audio fills channels and sample rate. */
data class CodecLimits(
    val codec: String,
    val width: Int?, val height: Int?, val fpsAtMaxSize: Int?, val maxFps: Int?,
    val channels: Int?, val sampleRate: Int?,
    /** How many codecs, aliases excluded, are in the group. */
    val count: Int,
)

/** Hardware and software, decode and encode, for one format. A null limit means no such codec. */
data class CodecFormatSummary(
    val hardwareDecode: CodecLimits?, val softwareDecode: CodecLimits?,
    val hardwareEncode: CodecLimits?, val softwareEncode: CodecLimits?,
)

/** Reduces the list to one format. mimes is every MIME type that counts as the format. Aliases are skipped: the canonical codec is there. */
fun codecFormatSummary(codecs: List<CodecDesc>, mimes: Set<String>): CodecFormatSummary {
    val wanted = mimes.map { it.lowercase() }.toSet()
    fun limits(encoder: Boolean, hardware: Boolean): CodecLimits? {
        val hits = codecs.filter { !it.isAlias && it.isEncoder == encoder && it.isHardware == hardware }
            .mapNotNull { c -> c.types.filter { it.mime.lowercase() in wanted }.takeIf { it.isNotEmpty() }?.let { c to it } }
        if (hits.isEmpty()) return null
        val pairs = hits.flatMap { (c, types) -> types.map { c to it } }
        val best = pairs.maxWith(
            compareBy<Pair<CodecDesc, CodecTypeDesc>>(
                { (it.second.maxWidth ?: 0).toLong() * (it.second.maxHeight ?: 0) },
                { it.second.fpsAtMaxSize ?: 0 },
                { it.second.maxChannels ?: 0 },
            ),
        )
        val t = best.second
        return CodecLimits(
            best.first.name, t.maxWidth, t.maxHeight, t.fpsAtMaxSize, pairs.mapNotNull { it.second.maxFps }.maxOrNull(),
            pairs.mapNotNull { it.second.maxChannels }.maxOrNull(), pairs.mapNotNull { it.second.maxSampleRate }.maxOrNull(),
            hits.size,
        )
    }
    return CodecFormatSummary(limits(false, true), limits(false, false), limits(true, true), limits(true, false))
}

/** "none", or "yes, 2 codecs, up to 3840x2160 at 60 fps (240 fps at smaller sizes), best c2.x" for video. */
fun codecLimitsText(l: CodecLimits?): String {
    if (l == null) return "no"
    val parts = mutableListOf("yes, ${l.count} ${if (l.count == 1) "codec" else "codecs"}")
    if (l.width != null && l.height != null) {
        var size = "up to ${l.width}x${l.height}"
        if (l.fpsAtMaxSize != null) size += " at ${l.fpsAtMaxSize} fps"
        if (l.maxFps != null && l.maxFps != l.fpsAtMaxSize) size += " (${l.maxFps} fps at smaller sizes)"
        parts += size
    }
    if (l.channels != null) parts += "up to ${l.channels} channels"
    if (l.sampleRate != null) parts += "up to ${l.sampleRate} Hz"
    parts += "best ${l.codec}"
    return parts.joinToString(", ")
}

/** One row of the HDR summary: the formats whose decoders advertise it, split by hardware and software. */
data class CodecHdrRow(val name: String, val derivation: String, val hardware: List<String>, val software: List<String>)

private data class HdrRule(val name: String, val derivation: String, val matches: (String, Int) -> Boolean)

private val tenBit = mapOf(
    MediaFormat.MIMETYPE_VIDEO_HEVC to setOf(P.HEVCProfileMain10, P.HEVCProfileMain10HDR10, P.HEVCProfileMain10HDR10Plus),
    MediaFormat.MIMETYPE_VIDEO_VP9 to setOf(P.VP9Profile2, P.VP9Profile2HDR, P.VP9Profile2HDR10Plus, P.VP9Profile3, P.VP9Profile3HDR, P.VP9Profile3HDR10Plus),
    MediaFormat.MIMETYPE_VIDEO_AV1 to setOf(P.AV1ProfileMain10, P.AV1ProfileMain10HDR10, P.AV1ProfileMain10HDR10Plus),
    MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION to setOf(P.DolbyVisionProfileDvheSt),
)

private val hdrRules = listOf(
    HdrRule("HDR10", "a decoder lists an HDR10 profile (HEVC Main 10 HDR10, VP9 profile 2 or 3 HDR, AV1 Main 10 HDR10)") { mime, p ->
        (mime == MediaFormat.MIMETYPE_VIDEO_HEVC && p == P.HEVCProfileMain10HDR10) ||
            (mime == MediaFormat.MIMETYPE_VIDEO_VP9 && (p == P.VP9Profile2HDR || p == P.VP9Profile3HDR)) ||
            (mime == MediaFormat.MIMETYPE_VIDEO_AV1 && p == P.AV1ProfileMain10HDR10)
    },
    HdrRule("HDR10+", "a decoder lists an HDR10+ profile (API 29: HEVC Main 10 HDR10+, VP9 profile 2 or 3 HDR10+, AV1 Main 10 HDR10+)") { mime, p ->
        (mime == MediaFormat.MIMETYPE_VIDEO_HEVC && p == P.HEVCProfileMain10HDR10Plus) ||
            (mime == MediaFormat.MIMETYPE_VIDEO_VP9 && (p == P.VP9Profile2HDR10Plus || p == P.VP9Profile3HDR10Plus)) ||
            (mime == MediaFormat.MIMETYPE_VIDEO_AV1 && p == P.AV1ProfileMain10HDR10Plus)
    },
    // There is no HLG profile constant. A 10-bit profile is what carries HLG, so this is an inference.
    HdrRule("HLG", "inferred: there is no HLG profile, so a decoder with a 10-bit profile (HEVC Main 10, VP9 profile 2, AV1 Main 10, Dolby Vision 8.4) is counted") { mime, p ->
        tenBit[mime]?.contains(p) == true
    },
    HdrRule("Dolby Vision", "a decoder for video/dolby-vision lists any profile") { mime, _ -> mime == MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION },
)

/** HDR support derived from the profiles of the decoders, aliases skipped. Each row names the formats behind it. */
fun codecHdrRows(codecs: List<CodecDesc>): List<CodecHdrRow> {
    val decoders = codecs.filter { !it.isEncoder && !it.isAlias }
    return hdrRules.map { rule ->
        fun formats(hardware: Boolean) = decoders.filter { it.isHardware == hardware }.flatMap { c ->
            c.types.filter { t -> t.profileLevels.any { rule.matches(t.mime.lowercase(), it.first) } }.map { codecFormatTag(it.mime) }
        }.distinct().sorted()
        CodecHdrRow(rule.name, rule.derivation, formats(true), formats(false))
    }
}

/** "AV1" for video/av01 and so on; any other type is returned as it is. */
fun codecFormatTag(mime: String): String = when (mime.lowercase()) {
    MediaFormat.MIMETYPE_VIDEO_AV1 -> "AV1"
    MediaFormat.MIMETYPE_VIDEO_HEVC -> "HEVC"
    MediaFormat.MIMETYPE_VIDEO_VP9 -> "VP9"
    MediaFormat.MIMETYPE_VIDEO_AVC -> "AVC"
    MediaFormat.MIMETYPE_VIDEO_VP8 -> "VP8"
    MediaFormat.MIMETYPE_VIDEO_MPEG4 -> "MPEG-4"
    MediaFormat.MIMETYPE_VIDEO_H263 -> "H.263"
    MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION -> "Dolby Vision"
    else -> mime
}

fun codecHdrText(row: CodecHdrRow): String =
    "hardware decode: ${row.hardware.joinToString(", ").ifEmpty { "none" }}; software decode: ${row.software.joinToString(", ").ifEmpty { "none" }}"

/** A format the summary reports: a label key, the MIME types that count as it, and whether it is video. */
data class CodecFormat(val key: String, val label: String, val mimes: Set<String>, val video: Boolean)

val CODEC_VIDEO_FORMATS = listOf(
    CodecFormat("av1", "AV1", setOf(MediaFormat.MIMETYPE_VIDEO_AV1), true),
    CodecFormat("hevc", "HEVC (H.265)", setOf(MediaFormat.MIMETYPE_VIDEO_HEVC), true),
    CodecFormat("vp9", "VP9", setOf(MediaFormat.MIMETYPE_VIDEO_VP9), true),
    CodecFormat("avc", "AVC (H.264)", setOf(MediaFormat.MIMETYPE_VIDEO_AVC), true),
    CodecFormat("vp8", "VP8", setOf(MediaFormat.MIMETYPE_VIDEO_VP8), true),
    CodecFormat("mpeg4", "MPEG-4 part 2", setOf(MediaFormat.MIMETYPE_VIDEO_MPEG4), true),
    CodecFormat("h263", "H.263", setOf(MediaFormat.MIMETYPE_VIDEO_H263), true),
    CodecFormat("dolby_vision", "Dolby Vision", setOf(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION), true),
)

// Constants from API 33 and later are plain strings once compiled, so naming them here is safe on older releases.
val CODEC_AUDIO_FORMATS = listOf(
    CodecFormat("aac", "AAC", setOf(MediaFormat.MIMETYPE_AUDIO_AAC), false),
    CodecFormat("opus", "Opus", setOf(MediaFormat.MIMETYPE_AUDIO_OPUS), false),
    CodecFormat("vorbis", "Vorbis", setOf(MediaFormat.MIMETYPE_AUDIO_VORBIS), false),
    CodecFormat("flac", "FLAC", setOf(MediaFormat.MIMETYPE_AUDIO_FLAC), false),
    CodecFormat("ac3", "AC-3", setOf(MediaFormat.MIMETYPE_AUDIO_AC3), false),
    CodecFormat("eac3", "E-AC-3", setOf(MediaFormat.MIMETYPE_AUDIO_EAC3), false),
    CodecFormat("eac3_joc", "E-AC-3-JOC (Dolby Atmos)", setOf(MediaFormat.MIMETYPE_AUDIO_EAC3_JOC), false),
    CodecFormat("ac4", "AC-4", setOf(MediaFormat.MIMETYPE_AUDIO_AC4), false),
    CodecFormat(
        "dts", "DTS", setOf(MediaFormat.MIMETYPE_AUDIO_DTS, MediaFormat.MIMETYPE_AUDIO_DTS_HD, MediaFormat.MIMETYPE_AUDIO_DTS_UHD), false,
    ),
    CodecFormat(
        "mpegh", "MPEG-H",
        setOf(
            MediaFormat.MIMETYPE_AUDIO_MPEGH_MHA1, MediaFormat.MIMETYPE_AUDIO_MPEGH_MHM1, MediaFormat.MIMETYPE_AUDIO_MPEGH_BL_L3,
            MediaFormat.MIMETYPE_AUDIO_MPEGH_BL_L4, MediaFormat.MIMETYPE_AUDIO_MPEGH_LC_L3, MediaFormat.MIMETYPE_AUDIO_MPEGH_LC_L4,
        ),
        false,
    ),
    CodecFormat("amr", "AMR (narrowband and wideband)", setOf(MediaFormat.MIMETYPE_AUDIO_AMR_NB, MediaFormat.MIMETYPE_AUDIO_AMR_WB), false),
)

/** Entries of the whole-list fingerprint: "name|type|profiles" for each type of each codec, aliases included. */
fun codecFingerprintEntries(codecs: List<CodecDesc>): List<String> =
    codecs.flatMap { c ->
        c.types.map { t -> "${c.name}|${t.mime}|${t.profileLevels.map { "${it.first}/${it.second}" }.sorted().joinToString(",")}" }
    }

/** MIME types that a MediaFormat constant names and no codec lists, sorted. */
fun codecUnusedMimes(known: Collection<String>, offered: Collection<String>): List<String> {
    val have = offered.map { it.lowercase() }.toSet()
    return known.filter { it.lowercase() !in have }.distinct().sorted()
}
