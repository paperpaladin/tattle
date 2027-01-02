// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * The codec part of tab 10 (the audio part belongs to another provider). Only reads MediaCodecList and
 * MediaCodecInfo: no codec is created, configured or started, and no permission is involved. The list is
 * read once and every capability is read once per codec and type, then reused by the summaries.
 *
 * API levels checked against the SDK 37.2 api-versions.xml in December 2026. Differences from the spec
 * inventory: the spec says "bitrate modes CBR/VBR/CQ", and CBR_FD is a fourth mode from API 31. The
 * inventory lists "hdr editing 33" but misses HLG editing, detached surface, dynamic colour aspects and
 * region of interest (all 35), which are added, as are MediaCodecInfo.getSecurityModel() (36),
 * EncoderCapabilities.getSupportedLayeringSchemas() (37.0), the REGULAR_CODECS count and the MIME
 * constants no codec offers. The spec puts "max instances" in the per-codec group; it is a property of
 * the type (CodecCapabilities.getMaxSupportedInstances(), API 23), so it is read per type and shown as
 * one row per codec. The docs audit and the fingerprint coverage note add nothing beyond the fp.codecs
 * hash, which stays in the fingerprint tab. HDR has no API of its own for decoders, so it is derived
 * from the profile constants and says so on each row.
 *
 * codec.fingerprint hashes "name|type|profiles" and is computed here from this tab's own reads. fp.codecs
 * hashes "name=encoder/decoder types" without profiles, so the two hashes differ by design.
 */
fun codecFields(context: Context): List<Field> {
    val data = try {
        codecLoad()
    } catch (t: Throwable) {
        return listOf(
            field("codec.list", context.getString(R.string.codec_list), "MediaCodecList(ALL_CODECS).getCodecInfos()", stability = Stability.PERMANENT_HARDWARE) { throw t },
        )
    }
    val descs = codecDescribe(data)
    val fields = mutableListOf<Field>()
    fields += codecSummaryRows(context, descs)
    fields += field(
        "codec.fingerprint", context.getString(R.string.codec_fingerprint),
        "SHA-256 over the sorted \"name|type|profiles\" entries of MediaCodecList(ALL_CODECS), aliases included",
        stability = Stability.PERMANENT_HARDWARE,
    ) { FingerprintHash.listSummary(context, codecFingerprintEntries(descs)) }
    fields += codecRelatedRows(context, data)
    fields += codecAuditRows(context)
    for (c in data) {
        fields += codecIdentityRows(context, c)
        if (c.isAlias) continue
        c.types.getOrNull()?.forEach { fields += codecTypeRows(context, c, it) }
    }
    return fields
}
