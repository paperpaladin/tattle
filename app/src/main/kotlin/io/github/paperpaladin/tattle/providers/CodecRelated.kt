// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the MIME constants are plain strings and are safe to use on older releases.
@file:Suppress("InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.media.MediaCodecList
import android.media.MediaFormat
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private val picks = listOf(
    "avc" to ("AVC" to MediaFormat.MIMETYPE_VIDEO_AVC),
    "hevc" to ("HEVC" to MediaFormat.MIMETYPE_VIDEO_HEVC),
    "av1" to ("AV1" to MediaFormat.MIMETYPE_VIDEO_AV1),
    "vp9" to ("VP9" to MediaFormat.MIMETYPE_VIDEO_VP9),
)

/**
 * Cheap related reads. findDecoderForFormat and findEncoderForFormat only search the list and create
 * nothing. The format has a size and no frame rate: before API 23 a frame rate in the format made the
 * search unreliable, and the picks are for a plain 1080p stream.
 */
internal fun codecRelatedRows(context: Context, data: List<CodecData>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val rows = mutableListOf<Field>()
    rows += field(
        "codec.related.regular_count", s(R.string.codec_regular_count), "MediaCodecList(REGULAR_CODECS).getCodecInfos()",
        stability = Stability.PERMANENT_HARDWARE,
    ) {
        val regular = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.size
        context.getString(R.string.codec_regular_count_value, regular, data.size, data.size - regular)
    }
    val list = runCatching { MediaCodecList(MediaCodecList.REGULAR_CODECS) }
    for ((key, pick) in picks) {
        val (tag, mime) = pick
        val format = { MediaFormat.createVideoFormat(mime, 1920, 1080) }
        rows += field(
            "codec.related.$key.decoder", context.getString(R.string.codec_find_decoder, tag),
            "MediaCodecList(REGULAR_CODECS).findDecoderForFormat(MediaFormat.createVideoFormat(\"$mime\", 1920, 1080))",
            stability = Stability.PERMANENT_HARDWARE,
        ) { list.getOrThrow().findDecoderForFormat(format()) ?: FieldValue.Unavailable(context.getString(R.string.codec_find_none)) }
        rows += field(
            "codec.related.$key.encoder", context.getString(R.string.codec_find_encoder, tag),
            "MediaCodecList(REGULAR_CODECS).findEncoderForFormat(MediaFormat.createVideoFormat(\"$mime\", 1920, 1080))",
            stability = Stability.PERMANENT_HARDWARE,
        ) { list.getOrThrow().findEncoderForFormat(format()) ?: FieldValue.Unavailable(context.getString(R.string.codec_find_none)) }
    }
    rows += field(
        "codec.related.unused_mimes", s(R.string.codec_unused_mimes),
        "MediaFormat.MIMETYPE_* constants (read with reflection, so only the ones this release has) compared with getSupportedTypes() of every codec",
        stability = Stability.PERMANENT_HARDWARE,
    ) {
        val known = MediaFormat::class.java.fields
            .filter { it.name.startsWith("MIMETYPE_") && it.type == String::class.java }
            .mapNotNull { it.get(null) as? String }
        val offered = data.flatMap { it.types.getOrDefault(emptyList()).map { t -> t.mime } }
        val unused = codecUnusedMimes(known, offered)
        if (unused.isEmpty()) FieldValue.Unavailable(context.getString(R.string.codec_all_offered)) else unused
    }
    return rows
}
