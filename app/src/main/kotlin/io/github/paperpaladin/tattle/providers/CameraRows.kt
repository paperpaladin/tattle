// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import androidx.annotation.ChecksSdkIntAtLeast
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/** Thrown by CameraReader.get when a key is hidden until CAMERA is granted. The row turns it into NeedsPermission. */
internal class CameraKeyHidden : RuntimeException()

/**
 * Reads keys of one camera. A key that getKeysNeedingPermission() lists is read as hidden while CAMERA
 * is not granted, because the service returns nothing for it and a plain null would look like "not supported".
 */
internal class CameraReader(
    private val chars: CameraCharacteristics,
    private val hidden: Set<String>,
    private val granted: Boolean,
) {
    var usedHidden = false
        private set

    fun <T> get(key: CameraCharacteristics.Key<T>): T? {
        if (key.name in hidden) {
            usedHidden = true
            if (!granted) throw CameraKeyHidden()
        }
        return chars.get(key)
    }
}

/**
 * The rows of one camera, either a listed camera or a physical camera behind a logical one.
 * idPrefix is "camera.0" or "camera.0.physical.2". tag appears in every label so rows of different
 * cameras can be told apart in search results.
 */
internal class CameraRows(
    val context: Context,
    val idPrefix: String,
    val tag: String,
    val chars: CameraCharacteristics,
    val hidden: Set<String>,
    val granted: Boolean,
) {
    /**
     * One row. read runs with a CameraReader. A null result is shown as Unavailable, not as an error,
     * because most keys are optional. Every characteristic is a property of the camera model, so
     * stability is PERMANENT_HARDWARE for all of them; per-unit values pass sensitive = true.
     */
    @ChecksSdkIntAtLeast(parameter = 3, lambda = 5)
    inline fun row(
        name: String, label: Int, source: String, minSdk: Int = 0, sensitive: Boolean = false,
        read: CameraReader.() -> Any?,
    ): Field {
        val reader = CameraReader(chars, hidden, granted)
        val f = field(
            "$idPrefix.$name", labelText(label), source,
            stability = Stability.PERMANENT_HARDWARE, sensitive = sensitive, minSdk = minSdk,
        ) {
            try {
                reader.read() ?: FieldValue.Unavailable(context.getString(R.string.cam_absent))
            } catch (e: CameraKeyHidden) {
                FieldValue.NeedsPermission(CAMERA_PERMISSION)
            }
        }
        return if (reader.usedHidden) f.copy(access = Access.RuntimePermission(CAMERA_PERMISSION)) else f
    }

    fun labelText(label: Int): String = context.getString(R.string.cam_row_label, context.getString(label), tag)
}

internal const val CAMERA_PERMISSION = Manifest.permission.CAMERA

internal fun cameraOk(text: String, unit: String? = null) = FieldValue.Ok(text, unit)

/** Floats as "1.8, 2.4", or null for a missing or empty array. */
internal fun cameraFloats(values: FloatArray?, places: Int = 2): String? =
    values?.takeIf { it.isNotEmpty() }?.joinToString(", ") { trimNumber(it, places) }

/** An array or collection value as readable text, for keys this app has no decoder for. */
internal fun cameraAnyText(value: Any?): String? = when (value) {
    null -> null
    is IntArray -> value.joinToString(", ")
    is LongArray -> value.joinToString(", ")
    is FloatArray -> value.joinToString(", ") { trimNumber(it, 4) }
    is DoubleArray -> value.joinToString(", ") { trimNumber(it, 4) }
    is BooleanArray -> value.joinToString(", ")
    is ByteArray -> value.joinToString(", ")
    is Array<*> -> value.joinToString(", ") { cameraAnyText(it) ?: "null" }
    is Iterable<*> -> value.joinToString(", ") { cameraAnyText(it) ?: "null" }
    else -> value.toString()
}.takeIf { it?.isNotEmpty() == true }
