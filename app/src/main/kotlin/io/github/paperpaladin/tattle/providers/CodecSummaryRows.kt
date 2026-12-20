// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private const val LIST = "MediaCodecList(ALL_CODECS).getCodecInfos()"

private fun hardwareSource(): String =
    if (Build.VERSION.SDK_INT >= 29) "hardware = MediaCodecInfo.isHardwareAccelerated()"
    else "hardware = name does not start with OMX.google., c2.android. or c2.google. (heuristic, the flags need API 29)"

/**
 * The summary rows, first in the tab. They reduce the descriptions that were built from the same reads as
 * the per-codec rows, so they cost no further calls. Each states in its source how it was derived.
 */
internal fun codecSummaryRows(context: Context, descs: List<CodecDesc>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val rows = mutableListOf<Field>()
    rows += field(
        "codec.summary.count", s(R.string.codec_summary_count),
        "$LIST: isEncoder(), isAlias() (29), isVendor() (29); ${hardwareSource()}; software = not hardware", stability = Stability.PERMANENT_HARDWARE,
    ) {
        val c = codecCounts(descs)
        context.getString(R.string.codec_summary_count_value, c.total, c.decoders, c.encoders, c.hardware, c.software, c.vendor, c.aliases)
    }
    fun formatRow(f: CodecFormat, label: Int, detail: String) = field(
        "codec.summary.${f.key}", context.getString(label, f.label),
        "$LIST, getCapabilitiesForType(): $detail; ${hardwareSource()}; aliases are not counted",
        stability = Stability.PERMANENT_HARDWARE,
    ) {
        val x = codecFormatSummary(descs, f.mimes)
        listOf(
            "hardware decode" to x.hardwareDecode, "hardware encode" to x.hardwareEncode,
            "software decode" to x.softwareDecode, "software encode" to x.softwareEncode,
        ).joinToString("; ") { (name, limits) -> "$name: ${codecLimitsText(limits)}" }
    }
    for (f in CODEC_VIDEO_FORMATS) {
        rows += formatRow(f, R.string.codec_summary_video, "MIME ${f.mimes.joinToString(", ")}; size and frame rate from VideoCapabilities.getSupportedWidths(), getSupportedHeights(), getSupportedFrameRatesFor(), getSupportedFrameRates()")
    }
    for (h in codecHdrRows(descs)) {
        rows += field(
            "codec.summary.hdr_${h.name.lowercase().replace("+", " plus").replace(Regex("[^a-z0-9]+"), "_").trim('_')}", context.getString(R.string.codec_summary_hdr, h.name),
            "$LIST, getCapabilitiesForType().profileLevels: ${h.derivation}; ${hardwareSource()}", stability = Stability.PERMANENT_HARDWARE,
        ) { codecHdrText(h) }
    }
    for (f in CODEC_AUDIO_FORMATS) {
        rows += formatRow(f, R.string.codec_summary_audio, "MIME ${f.mimes.joinToString(", ")}; channels and sample rate from AudioCapabilities.getMaxInputChannelCount(), getSupportedSampleRateRanges()")
    }
    return rows
}
