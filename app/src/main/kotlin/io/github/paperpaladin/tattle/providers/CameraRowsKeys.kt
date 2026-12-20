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
    fun vendorText(all: List<String>): String? =
        if (all.isEmpty()) null else "${all.size} keys, ${all.count(::cameraIsVendorKey)} vendor: " +
            (all.filter(::cameraIsVendorKey).joinToString(", ").ifEmpty { "none" })

    return listOf(
        row("keys.available", R.string.cam_keys_available, "CameraCharacteristics.getKeys()") {
            keyNames(chars.keys).takeIf { it.isNotEmpty() }?.let { "${it.size} keys: ${it.joinToString(", ")}" }
        },
        row("keys.vendor", R.string.cam_keys_vendor, "CameraCharacteristics.getKeys(), names not starting with \"android.\"") {
            keyNames(chars.keys).filter(::cameraIsVendorKey).takeIf { it.isNotEmpty() }
        },
        row("keys.request", R.string.cam_keys_request, "CameraCharacteristics.getAvailableCaptureRequestKeys()") {
            vendorText(keyNamesOf(chars.availableCaptureRequestKeys))
        },
        row("keys.result", R.string.cam_keys_result, "CameraCharacteristics.getAvailableCaptureResultKeys()") {
            vendorText(keyNamesOf(chars.availableCaptureResultKeys))
        },
        row("keys.session", R.string.cam_keys_session, "CameraCharacteristics.getAvailableSessionKeys()", 28) {
            vendorText(keyNamesOf(chars.availableSessionKeys))
        },
        row("keys.physical_request", R.string.cam_keys_physical_request, "CameraCharacteristics.getAvailablePhysicalCameraRequestKeys()", 28) {
            vendorText(keyNamesOf(chars.availablePhysicalCameraRequestKeys))
        },
        row("keys.session_characteristics", R.string.cam_keys_session_characteristics, "CameraCharacteristics.getAvailableSessionCharacteristicsKeys()", 35) {
            vendorText(keyNamesOf(chars.availableSessionCharacteristicsKeys))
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

/**
 * Names of the keys that need CAMERA, or an empty set where the call does not exist or fails.
 * Seen on a Galaxy Note9 with Android 10: the call lists 74 keys before CAMERA is granted and none
 * after, so the list seen before the grant is kept, under `cameraKey`, to tag the same rows afterwards.
 */
internal fun cameraHiddenKeyNames(chars: CameraCharacteristics, cameraKey: String): Set<String> {
    val now = if (android.os.Build.VERSION.SDK_INT >= 29) {
        try {
            chars.keysNeedingPermission.map { it.name }.toSet()
        } catch (t: Throwable) {
            emptySet()
        }
    } else {
        emptySet()
    }
    if (now.isNotEmpty()) hiddenSeen[cameraKey] = now
    return now.ifEmpty { hiddenSeen[cameraKey] ?: emptySet() }
}

// ponytail: kept in memory only, so an app started with CAMERA already granted cannot tell which
// keys were gated. Persisting the names would fix that, at the cost of the app storing something.
private val hiddenSeen = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

@androidx.annotation.RequiresApi(29)
private fun cameraHiddenKey(chars: CameraCharacteristics, name: String): CameraCharacteristics.Key<*> =
    (chars.keysNeedingPermission + chars.keys).first { it.name == name }
