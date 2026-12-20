// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * Input and haptics (inventory tab 15): input devices, touch, keys, ViewConfiguration, keyboards (IMEs) and
 * vibrators. Reads state only. Nothing here vibrates, injects an event or opens a keyboard picker, and no read needs
 * a permission: VIBRATE is needed to vibrate or cancel, not to ask what a vibrator supports (annotations.zip for
 * platform 37.2 lists RequiresPermission on vibrate() and cancel() only).
 *
 * Rows that the fingerprint tab already has are not repeated. fp.input.devices (FingerprintHardware.kt) has the name,
 * vendor ID, product ID and the raw source mask of each input device, so the per-device groups here leave those out
 * and add what is missing. fp.ime.* (FingerprintPersonal.kt, the "keyboards" part of the fingerprint tab) has the
 * default IME, the enabled and installed IMEs and the subtype languages with modes, so the keyboard group adds only
 * the rest. The identifiers tab has the descriptor of every device as one row (id.other.input_device_descriptors);
 * the descriptor is repeated here per device because this section groups everything by device. The display tab has
 * Configuration.touchscreen and Configuration.keyboard (display.config.*), which are not repeated.
 *
 * Where the documentation and the specification disagree, the documentation is followed:
 * - InputDevice.getKeyboardLayoutType(), getKeyboardLanguageTag() (34) and the device bus are not in the public SDK of
 *   platform 37.2 (android.jar and api-versions.xml have no such method), so those rows say so instead of reading.
 * - Vibrator.getFrequencyProfile() is API 36, not 34 or 35 as the specification says. getQFactor() and
 *   getResonantFrequency() are 34, not 32. VibratorFrequencyProfile has the frequency range, not a measurement interval.
 * - No public getDefaultVibrationIntensity, isVibrateOnForUsage or areVendorEffectsSupported exists in platform 37.2.
 *   The public 36 additions are areEnvelopeEffectsSupported() and getEnvelopeEffectInfo().
 * - VibrationEffect has four public predefined effects (click, double click, tick, heavy click). The others are hidden.
 * - ViewConfiguration.getScaledHandwritingSlop() and getScaledHandwritingGestureLineMargin() are both API 34. The
 *   rotary-encoder fling getters are the (inputDeviceId, axis, source) overloads of getScaledMinimumFlingVelocity and
 *   getScaledMaximumFlingVelocity, API 34.
 * - Several methods the specification places in API 36 or 37 carry a minor version (36.1, 37.0) in api-versions.xml.
 *   They are attempted from Android 16 and 17 and shown as blocked when the running release lacks them.
 */
fun inputTabFields(context: Context): List<Field> =
    inputTabGroup(context, "touch") { inputTabTouchFields(context) } +
        inputTabGroup(context, "keys") { inputTabKeyFields(context) } +
        inputTabGroup(context, "viewconfig") { inputTabViewConfigFields(context) } +
        inputTabGroup(context, "ime") { imeKeyboardFields(context) } +
        inputTabGroup(context, "haptic") { hapticFields(context) } +
        inputTabGroup(context, "devices") { inputTabDeviceFields(context) } + inputTabGroup(context, "audit") { inputAuditRows(context) }

/** A group that throws while its rows are built becomes one Blocked row instead of losing the whole section. */
internal fun inputTabGroup(context: Context, id: String, build: () -> List<Field>): List<Field> = try {
    build()
} catch (t: Throwable) {
    listOf(Field("input.$id.group", context.getString(R.string.input_group_failed, id), FieldValue.Blocked(t.toString()), "input group $id"))
}

/** field() for rows that need no permission. The annotation tells lint that the read only runs at minSdk or later. */
@ChecksSdkIntAtLeast(parameter = 5, lambda = 7)
internal inline fun inputTabField(
    id: String,
    label: String,
    source: String,
    stability: Stability? = null,
    sensitive: Boolean = false,
    minSdk: Int = 0,
    sdkInt: Int = Build.VERSION.SDK_INT,
    read: () -> Any?,
): Field = field(id, label, source, stability = stability, sensitive = sensitive, minSdk = minSdk, sdkInt = sdkInt, read = read)

/** A row for a method the specification names that is not in the public SDK. It says so instead of dropping the item. */
internal fun inputTabHidden(context: Context, id: String, label: String, source: String): Field =
    Field(id, label, FieldValue.Unavailable(context.getString(R.string.input_not_public)), source)
