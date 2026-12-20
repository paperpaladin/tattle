// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * Tab 9, cameras. Only reads: CameraManager.getCameraCharacteristics() and related calls, which talk to the
 * camera service and never open a camera device or capture anything. Reading a camera's characteristics needs
 * no permission, except for the keys CameraCharacteristics.getKeysNeedingPermission() lists (API 29), which
 * are shown as needing CAMERA until it is granted.
 *
 * API levels checked against the SDK 37.2 api-versions.xml in December 2026. Differences from the spec
 * inventory: flash strength is API 33 for the torch levels and 35 for the single-flash and in-session
 * torch levels, not 35 for all. The spec's list lacks several keys the reference has, which are added:
 * INFO_VERSION, INFO_DEVICE_TYPE, the *_MAXIMUM_RESOLUTION keys, binning factor, stream use cases,
 * dynamic range and colour space profiles, multi-resolution streams, readout timestamp, autoframing,
 * settings override, low-light boost, AE priority, colour correction, rotate-and-crop, extended scene
 * modes and the mandatory stream combinations. The docs audit adds the availability callback, which the
 * spec lacks, and says device-specific metadata needs CAMERA, which the reference states only for "some" keys.
 *
 * A third-party report says the camera service can hang a caller. The calls here are the ones the
 * fingerprint tab already makes, and there is no timeout, because a wait would not stop the binder call.
 */
fun cameraFields(context: Context): List<Field> {
    val manager = context.getSystemService(CameraManager::class.java)
        ?: return listOf(
            field("camera.manager", context.getString(R.string.cam_manager), "Context.getSystemService(CameraManager.class)") {
                FieldValue.Unavailable(context.getString(R.string.cam_no_manager))
            },
        )
    val listed = try {
        cameraIdOrder(manager.cameraIdList.toList())
    } catch (t: Throwable) {
        return listOf(
            field("camera.ids", context.getString(R.string.cam_ids), "CameraManager.getCameraIdList()", stability = Stability.PERMANENT_HARDWARE) { throw t },
        )
    }
    val granted = context.checkSelfPermission(CAMERA_PERMISSION) == PackageManager.PERMISSION_GRANTED
    val loaded = listed.associateWith { id -> runCatching { manager.getCameraCharacteristics(id) } }

    // Physical cameras behind each logical camera (API 28).
    val physicalOf: Map<String, List<String>> = if (android.os.Build.VERSION.SDK_INT >= 28) {
        loaded.mapNotNull { (id, result) ->
            result.getOrNull()?.let { id to cameraIdOrder(it.physicalCameraIds) }?.takeIf { it.second.isNotEmpty() }
        }.toMap()
    } else {
        emptyMap()
    }
    val probe = cameraProbe(manager, listed, physicalOf.values.flatten().toSet())

    val fields = mutableListOf<Field>()
    fields += cameraDiscoveryFields(context, manager, listed, loaded, physicalOf, probe)

    fun group(id: String, prefix: String, tag: String, chars: CameraCharacteristics, withMedia: Boolean) {
        val r = CameraRows(context, prefix, tag, chars, cameraHiddenKeyNames(chars, prefix), granted)
        fields += r.identityRows() + r.sensorRows() + r.colorCalibrationRows() + r.lensRows() + r.calibrationRows() +
            r.flashRows() + r.controlRows() + r.requestRows() + r.streamRows() + r.keyRows() + r.permissionRows()
        if (withMedia) fields += r.extensionRows(manager, id) + r.profileRows(id)
    }

    for ((id, result) in loaded) {
        val chars = result.getOrNull()
        if (chars == null) {
            fields += field("camera.$id.characteristics", context.getString(R.string.cam_characteristics, id), "CameraManager.getCameraCharacteristics($id)") {
                throw result.exceptionOrNull()!!
            }
            continue
        }
        group(id, "camera.$id", context.getString(R.string.cam_tag, id), chars, true)
        for (physicalId in physicalOf[id].orEmpty()) {
            val physical = runCatching { manager.getCameraCharacteristics(physicalId) }
            val tag = context.getString(R.string.cam_tag_physical, id, physicalId)
            val physicalChars = physical.getOrNull()
            if (physicalChars == null) {
                fields += field("camera.$id.physical.$physicalId.characteristics", context.getString(R.string.cam_characteristics, "$id/$physicalId"), "CameraManager.getCameraCharacteristics($physicalId)") {
                    throw physical.exceptionOrNull()!!
                }
            } else {
                group(physicalId, "camera.$id.physical.$physicalId", tag, physicalChars, false)
            }
        }
    }
    // Ids that answered the probe and are neither listed nor behind a logical camera get a group of their own.
    for ((id, chars) in probe.hidden) group(id, "camera.$id", context.getString(R.string.cam_tag_unlisted, id), chars, false)

    val flashIds = loaded.filter { (_, r) -> r.getOrNull()?.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }.keys.toList()
    fields += cameraLiveFields(context, manager, listed, flashIds)
    return fields
}
