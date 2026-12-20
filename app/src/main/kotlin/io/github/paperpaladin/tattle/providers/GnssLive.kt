// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.content.Context
import android.location.LocationManager
import android.os.SystemClock
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

private const val FINE = Manifest.permission.ACCESS_FINE_LOCATION

/**
 * The satellite view and the last fix ages, behind ACCESS_FINE_LOCATION. Without it every row is NeedsPermission. With it,
 * the first GnssStatus callback of the shared window (RadioLive.kt) is summarised: counts per constellation, the number used
 * in the fix, the C/N0 range and the carrier frequencies. A satellite count tells an app whether the phone is outdoors, and
 * the sky view over time narrows a position, so these rows are marked sensitive. No coordinate is shown or kept: the last
 * known location is reduced to its age and accuracy, and the Location object is dropped after those two numbers are read.
 *
 * The status callback arrives about once a second and only while location is on, so a 400 ms window often catches nothing.
 * That is shown as "nothing arrived", never as zero satellites. A continuing satellite view is a later milestone.
 */
internal fun gnssLiveFields(context: Context, live: RadioLive): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val access = Access.RuntimePermission(FINE)
    val source = "LocationManager.registerGnssStatusCallback(GnssStatus.Callback, Handler)"

    // The value of a satellite row: the permission request, the reason it was skipped, a registration failure, or the read.
    fun fromSnapshot(read: (GnssSnapshot) -> Any?): Any? {
        live.gnssSkip?.let { return if (it == FINE) FieldValue.NeedsPermission(FINE) else FieldValue.Unavailable(it) }
        live.gnssError?.let { throw it }
        val snapshot = live.gnss ?: return FieldValue.Unavailable(s(R.string.gnss_none_in_window, RADIO_WINDOW_MS))
        return read(snapshot)
    }

    val rows = mutableListOf<Field>()
    rows += field("gnss.live.explanation", s(R.string.gnss_live_explanation_label), source) { s(R.string.explain_gnss_live) }
    rows += field("gnss.live.total", s(R.string.gnss_live_total), source, access = access, sensitive = true) {
        fromSnapshot { FieldValue.Ok(it.total.toString(), "satellites") }
    }
    rows += field("gnss.live.used", s(R.string.gnss_live_used), "GnssStatus.usedInFix(int)", access = access, sensitive = true) {
        fromSnapshot { FieldValue.Ok(it.usedInFix.toString(), "satellites") }
    }
    for (c in gnssConstellations) {
        val name = gnssConstellationName(c)
        rows += field("gnss.live.constellation.${name.lowercase()}", s(R.string.gnss_live_constellation, name), "GnssStatus.getConstellationType(int)", access = access, sensitive = true) {
            fromSnapshot { snap ->
                val (seen, used) = snap.perConstellation[c] ?: (0 to 0)
                s(R.string.gnss_live_constellation_value, seen, used)
            }
        }
    }
    rows += field("gnss.live.cn0", s(R.string.gnss_live_cn0), "GnssStatus.getCn0DbHz(int)", access = access, sensitive = true) {
        fromSnapshot { snap -> gnssCn0Range(snap.cn0DbHz)?.let { FieldValue.Ok(it, "dB-Hz") } ?: FieldValue.Unavailable(s(R.string.gnss_no_cn0)) }
    }
    rows += field("gnss.live.carrier_frequencies", s(R.string.gnss_live_carriers), "GnssStatus.getCarrierFrequencyHz(int)", access = access, sensitive = true) {
        fromSnapshot { snap ->
            snap.carrierFrequenciesHz.distinct().sorted().map { hz ->
                "${String.format(java.util.Locale.ROOT, "%.2f", hz / 1_000_000.0)} MHz (${gnssBandName(hz) ?: s(R.string.gnss_band_unnamed)})"
            }.ifEmpty { FieldValue.Unavailable(s(R.string.gnss_no_carriers)) }
        }
    }
    rows += field("gnss.live.l5_e5", s(R.string.gnss_live_l5), "gnssSeesL5E5(GnssStatus.getCarrierFrequencyHz(int))", access = access, sensitive = true) {
        fromSnapshot { snap -> if (snap.carrierFrequenciesHz.isEmpty()) FieldValue.Unavailable(s(R.string.gnss_no_carriers)) else gnssSeesL5E5(snap.carrierFrequenciesHz) }
    }
    rows += field("gnss.live.dual_frequency", s(R.string.gnss_live_dual), "gnssIsDualFrequency(GnssStatus.getCarrierFrequencyHz(int))", access = access, sensitive = true) {
        fromSnapshot { snap -> if (snap.carrierFrequenciesHz.isEmpty()) FieldValue.Unavailable(s(R.string.gnss_no_carriers)) else gnssIsDualFrequency(snap.carrierFrequenciesHz) }
    }

    // Last known fix per provider: age and accuracy only.
    rows += field("gnss.last_known.note", s(R.string.gnss_last_known_note_label), "LocationManager.getLastKnownLocation(String)") {
        s(R.string.gnss_last_known_note)
    }
    val lmResult = runCatching { context.getSystemService(LocationManager::class.java) }
    val names = runCatching { lmResult.getOrThrow()?.allProviders.orEmpty() }.getOrDefault(emptyList())
    for (name in names) {
        // One read per provider. The coordinates are never copied out of the Location.
        val last = if (radioGranted(context, FINE)) runCatching { lmResult.getOrThrow()?.getLastKnownLocation(name) } else null
        val ageAndAccuracy = last?.mapCatching { loc -> loc?.let { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos to (if (it.hasAccuracy()) it.accuracy else null) } }
        val src = "LocationManager.getLastKnownLocation(\"$name\"), age from Location.getElapsedRealtimeNanos()"
        fun valueOf(read: (Pair<Long, Float?>) -> Any?): Any? = when {
            !radioGranted(context, FINE) -> FieldValue.NeedsPermission(FINE)
            else -> ageAndAccuracy!!.getOrThrow()?.let(read) ?: FieldValue.Unavailable(s(R.string.gnss_no_last_known))
        }
        rows += field("gnss.last_known.$name.age", s(R.string.gnss_last_known_age, name), src, access = access, sensitive = true) {
            valueOf { radioAgeText(it.first / 1_000_000) }
        }
        rows += field("gnss.last_known.$name.accuracy", s(R.string.gnss_last_known_accuracy, name), "Location.getAccuracy()", access = access, sensitive = true) {
            valueOf { (_, acc) -> acc?.let { FieldValue.Ok(it.toString(), "m") } ?: FieldValue.Unavailable(s(R.string.gnss_no_accuracy)) }
        }
    }
    return rows
}
