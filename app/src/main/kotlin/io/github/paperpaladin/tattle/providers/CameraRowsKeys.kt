// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.hardware.camera2.CameraCharacteristics
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

private fun keyNames(keys: List<CameraCharacteristics.Key<*>>?): List<String> = keys.orEmpty().map { it.name }.sorted()

private fun keyNamesOf(keys: List<*>?): List<String> = keys.orEmpty().mapNotNull {
    when (it) {
        is CameraCharacteristics.Key<*> -> it.name
        is android.hardware.camera2.CaptureRequest.Key<*> -> it.name
        is android.hardware.camera2.CaptureResult.Key<*> -> it.name
        else -> null
    }
}.sorted()

/**
 * Key lists. The full list of characteristics keys is a strong fingerprint on its own, because each vendor
 * adds its own and each model exposes a different set. Vendor keys are those not named "android.*".
 * The request, result and session lists are counted, and their vendor keys are named.
 */
internal fun CameraRows.keyRows(): List<Field> {
    fun listRow(name: String, label: Int, source: String, minSdk: Int = 0, keys: () -> List<String>) =
        row(name, label, source, minSdk) { keys().takeIf { it.isNotEmpty() }?.let { "${it.size} keys: ${it.joinToString(", ")}" } }

    fun vendorRow(name: String, label: Int, source: String, minSdk: Int = 0, keys: () -> List<String>) =
        row(name, label, source, minSdk) {
            val all = keys()
            if (all.isEmpty()) null else "${all.size} keys, ${all.count(::cameraIsVendorKey)} vendor: " +
                (all.filter(::cameraIsVendorKey).joinToString(", ").ifEmpty { "none" })
        }

    return listOf(
        listRow("keys.available", R.string.cam_keys_available, "CameraCharacteristics.getKeys()") { keyNames(chars.keys) },
        row("keys.vendor", R.string.cam_keys_vendor, "CameraCharacteristics.getKeys(), names not starting with \"android.\"") {
            keyNames(chars.keys).filter(::cameraIsVendorKey).takeIf { it.isNotEmpty() }
        },
        vendorRow("keys.request", R.string.cam_keys_request, "CameraCharacteristics.getAvailableCaptureRequestKeys()") {
            keyNamesOf(chars.availableCaptureRequestKeys)
        },
        vendorRow("keys.result", R.string.cam_keys_result, "CameraCharacteristics.getAvailableCaptureResultKeys()") {
            keyNamesOf(chars.availableCaptureResultKeys)
        },
        vendorRow("keys.session", R.string.cam_keys_session, "CameraCharacteristics.getAvailableSessionKeys()", 28) {
            keyNamesOf(chars.availableSessionKeys)
        },
        vendorRow("keys.physical_request", R.string.cam_keys_physical_request, "CameraCharacteristics.getAvailablePhysicalCameraRequestKeys()", 28) {
            keyNamesOf(chars.availablePhysicalCameraRequestKeys)
        },
        vendorRow("keys.session_characteristics", R.string.cam_keys_session_characteristics, "CameraCharacteristics.getAvailableSessionCharacteristicsKeys()", 35) {
            keyNamesOf(chars.availableSessionCharacteristicsKeys)
        },
    )
}

/**
 * Keys that CameraCharacteristics.getKeysNeedingPermission() lists (API 29). Without CAMERA the service
 * leaves their values out, so each is shown as NeedsPermission, and with CAMERA it is read. The first row
 * lists the names. The reference says only that "some" keys need the permission and does not name them,
 * and docs/fingerprint-coverage.md expects the keys the fingerprint tab reads not to be among them, so
 * this list is the way to check on a given device. The same keys are also flagged in the named rows above.
 */
internal fun CameraRows.permissionRows(): List<Field> {
    val list = row("hidden_keys", R.string.cam_hidden_keys, "CameraCharacteristics.getKeysNeedingPermission()", 29) {
        // This row is a method call, so it never needs the permission itself.
        if (hidden.isEmpty()) null else "${hidden.size} keys: ${hidden.sorted().joinToString(", ")}"
    }
    if (android.os.Build.VERSION.SDK_INT < 29) return listOf(list)
    val perKey = hidden.sorted().map { name ->
        field(
            "$idPrefix.hidden.$name", name, "CameraCharacteristics.get($name)",
            access = Access.RuntimePermission(CAMERA_PERMISSION), stability = Stability.PERMANENT_HARDWARE,
            sensitive = true,
        ) {
            if (!granted) {
                FieldValue.NeedsPermission(CAMERA_PERMISSION)
            } else {
                cameraAnyText(chars.get(cameraHiddenKey(chars, name))) ?: FieldValue.Unavailable(context.getString(R.string.cam_absent))
            }
        }
    }
    return listOf(list) + perKey
}

/** Names of the keys that need CAMERA, or an empty set where the call does not exist or fails. */
internal fun cameraHiddenKeyNames(chars: CameraCharacteristics): Set<String> =
    if (android.os.Build.VERSION.SDK_INT >= 29) {
        try {
            chars.keysNeedingPermission.map { it.name }.toSet()
        } catch (t: Throwable) {
            emptySet()
        }
    } else {
        emptySet()
    }

@androidx.annotation.RequiresApi(29)
private fun cameraHiddenKey(chars: CameraCharacteristics, name: String): CameraCharacteristics.Key<*> =
    chars.keysNeedingPermission.first { it.name == name }
