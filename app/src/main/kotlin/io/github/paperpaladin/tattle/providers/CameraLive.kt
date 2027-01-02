// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.HandlerThread
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** How long the callbacks get to deliver the state they hold. The camera service sends it as soon as they register. */
private const val CALLBACK_WAIT_MS = 500L

/** What the two callbacks reported while registered. */
private class CameraLiveState {
    val torch = ConcurrentHashMap<String, String>()
    val torchStrength = ConcurrentHashMap<String, Int>()
    val availability = ConcurrentHashMap<String, String>()
    val physical = ConcurrentHashMap<String, String>()
    @Volatile var prioritiesChanged = false
}

/**
 * Registers a torch callback and an availability callback, waits briefly for the state they deliver on
 * registration, unregisters them and shows what arrived. Neither needs a permission. This is only a snapshot:
 * an app that keeps them registered is told each time any app turns the flashlight on or off, and each time
 * another app opens or closes a camera, which is the live part and is not built here.
 *
 * The callbacks are delivered on a private handler thread, because the provider thread has no looper.
 * The Handler overloads exist from API 23, so they work at minSdk 26. Nothing opens a camera.
 */
internal fun cameraLiveFields(context: Context, manager: CameraManager, ids: List<String>, flashIds: List<String>): List<Field> {
    val state = CameraLiveState()
    val latch = CountDownLatch(ids.size + flashIds.size)
    val thread = HandlerThread("tattle-camera-callbacks").apply { start() }
    val handler = Handler(thread.looper)

    val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (state.torch.put(cameraId, if (enabled) "on" else "off") == null) latch.countDown()
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (state.torch.put(cameraId, "unavailable") == null) latch.countDown()
        }

        override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
            state.torchStrength[cameraId] = newStrengthLevel
        }
    }
    val availabilityCallback = object : CameraManager.AvailabilityCallback() {
        override fun onCameraAvailable(cameraId: String) {
            if (state.availability.put(cameraId, "available") == null) latch.countDown()
        }

        override fun onCameraUnavailable(cameraId: String) {
            if (state.availability.put(cameraId, "in use or not available") == null) latch.countDown()
        }

        override fun onPhysicalCameraAvailable(cameraId: String, physicalCameraId: String) {
            state.physical["$cameraId/$physicalCameraId"] = "available"
        }

        override fun onPhysicalCameraUnavailable(cameraId: String, physicalCameraId: String) {
            state.physical["$cameraId/$physicalCameraId"] = "in use or not available"
        }

        override fun onCameraAccessPrioritiesChanged() {
            state.prioritiesChanged = true
        }
    }

    val registered = mutableListOf<Field>()
    var registerTorch = false
    var registerAvailability = false
    try {
        try {
            manager.registerTorchCallback(torchCallback, handler)
            registerTorch = true
        } catch (t: Throwable) {
            registered += field("camera.torch.callback", context.getString(R.string.cam_torch_callback), "CameraManager.registerTorchCallback()") { throw t }
        }
        try {
            manager.registerAvailabilityCallback(availabilityCallback, handler)
            registerAvailability = true
        } catch (t: Throwable) {
            registered += field(
                "camera.availability.callback", context.getString(R.string.cam_availability_callback),
                "CameraManager.registerAvailabilityCallback()",
            ) { throw t }
        }
        latch.await(CALLBACK_WAIT_MS, TimeUnit.MILLISECONDS)
    } finally {
        // Each guarded, so a refusal cannot leave the thread running.
        if (registerTorch) runCatching { manager.unregisterTorchCallback(torchCallback) }
        if (registerAvailability) runCatching { manager.unregisterAvailabilityCallback(availabilityCallback) }
        thread.quitSafely()
    }

    val none = context.getString(R.string.cam_no_callback, CALLBACK_WAIT_MS)
    val rows = mutableListOf<Field>()
    rows += field("camera.live.explanation", context.getString(R.string.cam_live_explanation_label),
        "CameraManager.registerTorchCallback(), registerAvailabilityCallback()") { context.getString(R.string.cam_live_explanation) }
    for (id in ids) {
        rows += field("camera.$id.availability", context.getString(R.string.cam_availability, id), "CameraManager.AvailabilityCallback.onCameraAvailable(), onCameraUnavailable()") {
            state.availability[id] ?: FieldValue.Unavailable(none)
        }
        if (id in flashIds) {
            rows += field("camera.$id.torch.state", context.getString(R.string.cam_torch_state, id), "CameraManager.TorchCallback.onTorchModeChanged(), onTorchModeUnavailable()") {
                state.torch[id] ?: FieldValue.Unavailable(none)
            }
            rows += field(
                "camera.$id.torch.strength", context.getString(R.string.cam_torch_strength, id),
                "CameraManager.getTorchStrengthLevel()", minSdk = 33,
            ) {
                // Most flashes have one fixed strength (maximum level 1), and then there is no level to ask for.
                val max = manager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                if (max <= 1) FieldValue.Unavailable(context.getString(R.string.na_fixed_strength_no_strength_control))
                else FieldValue.Ok("${manager.getTorchStrengthLevel(id)} of $max", "level")
            }
        }
    }
    rows += field("camera.availability.physical", context.getString(R.string.cam_availability_physical), "CameraManager.AvailabilityCallback.onPhysicalCameraAvailable(), onPhysicalCameraUnavailable()", minSdk = 30) {
        state.physical.entries.sortedBy { it.key }.map { "${it.key}: ${it.value}" }.ifEmpty { FieldValue.Unavailable(none) }
    }
    rows += field("camera.availability.priorities", context.getString(R.string.cam_priorities_changed), "CameraManager.AvailabilityCallback.onCameraAccessPrioritiesChanged()", minSdk = 29) {
        state.prioritiesChanged
    }
    return registered + rows
}
