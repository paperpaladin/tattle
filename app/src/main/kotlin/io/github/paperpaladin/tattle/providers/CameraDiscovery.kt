// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/** Camera ids tried when looking for cameras the id list leaves out. Real devices rarely have more than a dozen. */
private const val PROBE_LIMIT = 16

/** Result of asking for ids 0 to PROBE_LIMIT - 1 that are not in the list. */
internal class CameraProbe(
    /** Ids that answered and are neither listed nor behind a logical camera, with their characteristics. */
    val hidden: Map<String, CameraCharacteristics>,
    /** Ids that answered and are the physical cameras of a logical camera but are not listed. */
    val physicalOnly: List<String>,
    /** Failures other than "no such camera", as id and exception text. */
    val errors: List<String>,
)

/**
 * Asks the camera service for the characteristics of small integer ids that are not in the id list.
 * An unknown id throws IllegalArgumentException, which is the normal answer. The hidden physical cameras
 * of a logical camera usually answer, which is how the physical-only ids are told apart from the rest.
 */
internal fun cameraProbe(manager: CameraManager, listed: List<String>, physical: Set<String>): CameraProbe {
    val hidden = linkedMapOf<String, CameraCharacteristics>()
    val physicalOnly = mutableListOf<String>()
    val errors = mutableListOf<String>()
    for (n in 0 until PROBE_LIMIT) {
        val id = n.toString()
        if (id in listed) continue
        try {
            val chars = manager.getCameraCharacteristics(id)
            if (id in physical) physicalOnly += id else hidden[id] = chars
        } catch (e: IllegalArgumentException) {
            // No such camera.
        } catch (t: Throwable) {
            errors += "$id: $t"
        }
    }
    return CameraProbe(hidden, physicalOnly, errors)
}

/** Counts, id lists, concurrent sets, the probe result and the camera system features. */
internal fun cameraDiscoveryFields(
    context: Context,
    manager: CameraManager,
    listed: List<String>,
    loaded: Map<String, Result<CameraCharacteristics>>,
    physicalOf: Map<String, List<String>>,
    probe: CameraProbe,
): List<Field> {
    fun s(id: Int) = context.getString(id)
    val physicalIds = physicalOf.values.flatten().distinct()
    val fields = mutableListOf(
        field("camera.count", s(R.string.cam_count), "CameraManager.getCameraIdList().length", stability = Stability.PERMANENT_HARDWARE) {
            FieldValue.Ok(listed.size.toString())
        },
        field("camera.ids", s(R.string.cam_ids), "CameraManager.getCameraIdList(), CameraCharacteristics.LENS_FACING", stability = Stability.PERMANENT_HARDWARE) {
            listed.map { id -> "$id (${loaded[id]?.getOrNull()?.get(CameraCharacteristics.LENS_FACING)?.let(::cameraFacingName) ?: "unknown facing"})" }
        },
        field("camera.logical_count", s(R.string.cam_logical_count), "CameraCharacteristics.getPhysicalCameraIds()", stability = Stability.PERMANENT_HARDWARE, minSdk = 28) {
            FieldValue.Ok(physicalOf.size.toString())
        },
        field("camera.physical_count", s(R.string.cam_physical_count), "CameraCharacteristics.getPhysicalCameraIds()", stability = Stability.PERMANENT_HARDWARE, minSdk = 28) {
            FieldValue.Ok(physicalIds.size.toString())
        },
    )
    for ((logical, ids) in physicalOf) {
        fields += field("camera.$logical.physical_ids", context.getString(R.string.cam_physical_of, logical), "CameraCharacteristics.getPhysicalCameraIds()", stability = Stability.PERMANENT_HARDWARE, minSdk = 28) {
            ids
        }
    }
    fields += field("camera.concurrent", s(R.string.cam_concurrent), "CameraManager.getConcurrentCameraIds()", stability = Stability.PERMANENT_HARDWARE, minSdk = 30) {
        manager.concurrentCameraIds.map { set -> cameraIdOrder(set).joinToString(" + ") }.sorted()
            .ifEmpty { FieldValue.Unavailable(s(R.string.cam_none)) }
    }
    fields += field("camera.probe.range", s(R.string.cam_probe_range), "CameraManager.getCameraCharacteristics(\"0\" to \"${PROBE_LIMIT - 1}\")") {
        context.getString(R.string.cam_probe_range_value, PROBE_LIMIT - 1)
    }
    fields += field("camera.probe.unlisted", s(R.string.cam_probe_unlisted), "CameraManager.getCameraCharacteristics(id) for ids not in getCameraIdList()", stability = Stability.PERMANENT_HARDWARE) {
        val lines = probe.hidden.map { (id, chars) ->
            "$id: answered, ${chars.get(CameraCharacteristics.LENS_FACING)?.let(::cameraFacingName) ?: "unknown facing"}"
        } + probe.physicalOnly.map { "$it: answered, physical camera of a logical camera" }
        lines.ifEmpty { FieldValue.Unavailable(s(R.string.cam_probe_none)) }
    }
    if (probe.errors.isNotEmpty()) {
        fields += field("camera.probe.errors", s(R.string.cam_probe_errors), "CameraManager.getCameraCharacteristics(id)") { probe.errors }
    }
    fields += field("camera.features", s(R.string.cam_features), "PackageManager.getSystemAvailableFeatures(), names starting android.hardware.camera", stability = Stability.PERMANENT_HARDWARE) {
        context.packageManager.systemAvailableFeatures.mapNotNull { f ->
            f.name?.takeIf { it.startsWith("android.hardware.camera") }?.let { if (f.version != 0) "$it (version ${f.version})" else it }
        }.sorted().ifEmpty { FieldValue.Unavailable(s(R.string.cam_none)) }
    }
    return fields
}
