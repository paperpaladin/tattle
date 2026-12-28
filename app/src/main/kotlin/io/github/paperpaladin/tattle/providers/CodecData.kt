// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build

/** One type of one codec, read once. getCapabilitiesForType can be slow, so it is called one time and reused by every row. */
internal class CodecTypeData(val mime: String, val caps: Result<MediaCodecInfo.CodecCapabilities>)

internal class CodecData(val index: Int, val info: MediaCodecInfo, val types: Result<List<CodecTypeData>>) {
    val name: String get() = info.name

    // API 29 added the flags. Before that the only evidence is the name, which is a heuristic.
    val hardwareIsHeuristic = Build.VERSION.SDK_INT < 29
    val isAlias: Boolean = Build.VERSION.SDK_INT >= 29 && info.isAlias
    val canonicalName: String = if (Build.VERSION.SDK_INT >= 29) info.canonicalName else info.name
    val isHardware: Boolean = if (Build.VERSION.SDK_INT >= 29) info.isHardwareAccelerated else !codecIsSoftwareByName(info.name)
    val isSoftwareOnly: Boolean = if (Build.VERSION.SDK_INT >= 29) info.isSoftwareOnly else codecIsSoftwareByName(info.name)
    val isVendor: Boolean = if (Build.VERSION.SDK_INT >= 29) info.isVendor else !codecIsSoftwareByName(info.name)
}

/** Reads the whole list one time. A failure of the list itself is thrown, a failure of one codec or type stays in its Result. */
internal fun codecLoad(kind: Int = MediaCodecList.ALL_CODECS): List<CodecData> =
    MediaCodecList(kind).codecInfos.mapIndexed { i, info ->
        CodecData(
            i, info,
            runCatching { info.supportedTypes.map { CodecTypeData(it, runCatching { info.getCapabilitiesForType(it) }) } },
        )
    }

/** The plain description the pure summary code takes. A type that failed to read has no limits. */
internal fun codecDescribe(data: List<CodecData>): List<CodecDesc> = data.map { c ->
    CodecDesc(
        c.name, c.canonicalName, c.isAlias, c.info.isEncoder, c.isHardware, c.isVendor,
        c.types.getOrDefault(emptyList()).map { t -> codecTypeDesc(t) },
    )
}

private fun codecTypeDesc(t: CodecTypeData): CodecTypeDesc {
    val caps = t.caps.getOrNull() ?: return CodecTypeDesc(t.mime)
    val levels = caps.profileLevels.orEmpty().map { it.profile to it.level }
    val vc = runCatching { caps.videoCapabilities }.getOrNull()
    val ac = runCatching { caps.audioCapabilities }.getOrNull()
    // The largest width and the largest height at that width. The two upper bounds alone (often 4096 and 4096)
    // are usually not a size the codec supports together, and then the frame rate below could not be read.
    val w = vc?.supportedWidths?.upper
    val h = if (vc != null && w != null) runCatching { vc.getSupportedHeightsFor(w).upper }.getOrElse { vc.supportedHeights.upper } else null
    return CodecTypeDesc(
        t.mime, levels, w, h,
        // The frame rate at the largest size. It can throw when the size is not one the codec supports together.
        if (vc != null && w != null && h != null) runCatching { vc.getSupportedFrameRatesFor(w, h).upper.toInt() }.getOrNull() else null,
        vc?.supportedFrameRates?.upper?.toInt(),
        ac?.maxInputChannelCount,
        ac?.let { a -> a.supportedSampleRateRanges.maxOfOrNull { it.upper } },
    )
}
