// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Vibrator
import android.os.VibratorManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

// Part 6: vibrators, ids haptic.default.* for the default vibrator and haptic.<vibrator id>.* for each vibrator of the
// VibratorManager (31). Only support is asked. Nothing here calls vibrate() or cancel(), which are the two calls that
// need the VIBRATE permission. Everything below needs none.
//
// Not read, because platform 37.2 has no public method: the default vibration intensity, isVibrateOnForUsage and
// areVendorEffectsSupported. The public 36 additions are the envelope effect query and the frequency profile.
// getPresetDuration and isPresetSupported (37.2) take a preset effect and are not asked about.

private val hapticStability = Stability.PERMANENT_HARDWARE

private fun hapticFloat(v: Float, unit: String?, notKnown: String): FieldValue =
    if (v.isNaN()) FieldValue.Unavailable(notKnown) else FieldValue.Ok(v.toString(), unit)

// The VibratorManager calls run only when manager is not null, which is only so from API 31.
@SuppressLint("NewApi")
@Suppress("DEPRECATION")
internal fun hapticFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val manager = if (Build.VERSION.SDK_INT >= 31) context.getSystemService(VibratorManager::class.java) else null
    val default: Vibrator? = try {
        manager?.defaultVibrator ?: context.getSystemService(Vibrator::class.java)
    } catch (t: Throwable) {
        null
    }
    val ids = inputTabField("haptic.manager.ids", s(R.string.haptic_ids), "VibratorManager.getVibratorIds()", hapticStability, minSdk = 31) {
        manager!!.vibratorIds.toList()
    }
    val defaultRows = if (default == null) {
        listOf(inputTabField("haptic.default.vibrator", s(R.string.haptic_default), "Context.getSystemService(Vibrator)") { null })
    } else {
        hapticVibratorRows(context, "haptic.default", s(R.string.haptic_default), default)
    }
    val others = try {
        if (manager == null) emptyList() else manager.vibratorIds.toList().flatMap { id ->
            hapticVibratorRows(context, "haptic.$id", context.getString(R.string.haptic_numbered, id), manager.getVibrator(id))
        }
    } catch (t: Throwable) {
        listOf(inputTabField("haptic.vibrators", s(R.string.haptic_ids), "VibratorManager.getVibrator(int)") { throw t })
    }
    return listOf(ids) + defaultRows + others
}

private fun hapticVibratorRows(context: Context, p: String, name: String, v: Vibrator): List<Field> {
    fun label(text: String) = context.getString(R.string.input_label, name, text)
    fun s(id: Int) = label(context.getString(id))
    val effects = hapticEffects.map { (code, effect) ->
        inputTabField("$p.effect.${inputTabSlug(effect)}", label(context.getString(R.string.haptic_effect, effect)), "Vibrator.areEffectsSupported(int...)", hapticStability, minSdk = 30) {
            hapticSupportName(v.areEffectsSupported(code)[0])
        }
    }
    val primitives = hapticPrimitives.map { (code, primitive) ->
        inputTabField("$p.primitive.${inputTabSlug(primitive)}", label(context.getString(R.string.haptic_primitive, primitive)), "Vibrator.arePrimitivesSupported(int...)", hapticStability, minSdk = 30) {
            v.arePrimitivesSupported(code)[0]
        }
    }
    val durations = hapticPrimitives.map { (code, primitive) ->
        inputTabField("$p.primitive_duration.${inputTabSlug(primitive)}", label(context.getString(R.string.haptic_primitive_duration, primitive)), "Vibrator.getPrimitiveDurations(int...)", hapticStability, minSdk = 31) {
            // A primitive the vibrator does not support has the duration 0.
            FieldValue.Ok(v.getPrimitiveDurations(code)[0].toString(), "ms")
        }
    }
    return listOf(
        inputTabField("$p.has_vibrator", s(R.string.haptic_has), "Vibrator.hasVibrator()", hapticStability) { v.hasVibrator() },
        inputTabField("$p.amplitude_control", s(R.string.haptic_amplitude), "Vibrator.hasAmplitudeControl()", hapticStability) { v.hasAmplitudeControl() },
        inputTabField("$p.id", s(R.string.haptic_id), "Vibrator.getId()", hapticStability, minSdk = 31) { v.id },
        inputTabField("$p.all_effects", s(R.string.haptic_all_effects), "Vibrator.areAllEffectsSupported(int...)", hapticStability, minSdk = 30) {
            hapticSupportName(v.areAllEffectsSupported(*hapticEffects.map { it.first }.toIntArray()))
        },
        inputTabField("$p.all_primitives", s(R.string.haptic_all_primitives), "Vibrator.areAllPrimitivesSupported(int...)", hapticStability, minSdk = 30) {
            v.areAllPrimitivesSupported(*hapticPrimitives.map { it.first }.toIntArray())
        },
    ) + effects + primitives + durations + listOf(
        inputTabField("$p.q_factor", s(R.string.haptic_q), "Vibrator.getQFactor()", hapticStability, minSdk = 34) {
            hapticFloat(v.qFactor, null, context.getString(R.string.haptic_not_known))
        },
        inputTabField("$p.resonant_frequency", s(R.string.haptic_resonant), "Vibrator.getResonantFrequency()", hapticStability, minSdk = 34) {
            hapticFloat(v.resonantFrequency, "Hz", context.getString(R.string.haptic_not_known))
        },
        inputTabField("$p.frequency_min", s(R.string.haptic_freq_min), "Vibrator.getFrequencyProfile().getMinFrequencyHz()", hapticStability, minSdk = 36) {
            v.frequencyProfile?.let { hapticFloat(it.minFrequencyHz, "Hz", context.getString(R.string.haptic_not_known)) }
        },
        inputTabField("$p.frequency_max", s(R.string.haptic_freq_max), "Vibrator.getFrequencyProfile().getMaxFrequencyHz()", hapticStability, minSdk = 36) {
            v.frequencyProfile?.let { hapticFloat(it.maxFrequencyHz, "Hz", context.getString(R.string.haptic_not_known)) }
        },
        inputTabField("$p.frequency_max_acceleration", s(R.string.haptic_freq_accel), "Vibrator.getFrequencyProfile().getMaxOutputAccelerationGs()", hapticStability, minSdk = 36) {
            v.frequencyProfile?.let { hapticFloat(it.maxOutputAccelerationGs, "g", context.getString(R.string.haptic_not_known)) }
        },
        inputTabField("$p.envelope_supported", s(R.string.haptic_envelope), "Vibrator.areEnvelopeEffectsSupported()", hapticStability, minSdk = 36) { v.areEnvelopeEffectsSupported() },
        inputTabField("$p.envelope_info", s(R.string.haptic_envelope_info), "Vibrator.getEnvelopeEffectInfo()", hapticStability, minSdk = 36) {
            v.envelopeEffectInfo?.let {
                "up to ${it.maxSize} control points, each ${it.minControlPointDurationMillis} to ${it.maxControlPointDurationMillis} ms, total up to ${it.maxDurationMillis} ms"
            }
        },
    )
}
