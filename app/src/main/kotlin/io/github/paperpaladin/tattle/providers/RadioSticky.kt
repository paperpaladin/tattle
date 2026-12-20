// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * The last broadcast of an action that the system keeps as sticky. Passing no receiver reads it and registers nothing, and
 * it needs no permission. Null in the result means no such broadcast has been sent since boot (or the release no longer
 * keeps it). A failure is returned as the exception so the row shows it.
 */
internal fun radioSticky(context: Context, action: String): Result<Intent?> =
    runCatching { context.registerReceiver(null, IntentFilter(action)) }

/** Every extra of a broadcast as key to value. The values are of unknown type, so the old untyped getter is the point. */
@Suppress("DEPRECATION")
internal fun radioExtrasOf(intent: Intent): Map<String, Any?> {
    val bundle = intent.extras ?: return emptyMap()
    return bundle.keySet().associateWith { bundle.get(it) }
}

/**
 * Sticky broadcasts that need no permission and are not another tab's. Already elsewhere, so not repeated: the battery
 * (battery tab), the headset plug (AudioMidi.kt) and the USB state (UsbRows.kt).
 *
 * - ACTION_DOCK_EVENT: the dock the phone sits in (desk, car, or the two older audio kinds). Present only after a dock
 *   event since boot.
 * - AudioManager.ACTION_HDMI_AUDIO_PLUG: whether an HDMI sink is plugged in. Whether the platform sends it sticky is not
 *   verified here, so a missing broadcast is shown as "none since boot" and not as "unplugged".
 * - ACTION_DEVICE_STORAGE_LOW and ACTION_DEVICE_STORAGE_OK: documented as sticky only before API 26 ("Deprecated in API
 *   level 26: no longer sticky"), so on a current phone they are expected to read as none. They are attempted for the old
 *   releases the app supports.
 * Every extra of each broadcast is dumped, because an extra the reference does not list is still readable.
 */
@Suppress("DEPRECATION")
internal fun radioStickyFields(context: Context): List<Field> {
    fun s(id: Int, vararg a: Any) = context.getString(id, *a)
    val user = Stability.USER_CHANGEABLE
    val rows = mutableListOf<Field>()
    fun stickyRow(key: String, label: Int, action: String, read: (Intent) -> Any?) {
        val result = radioSticky(context, action)
        rows += field("sticky.$key", s(label), "registerReceiver(null, $action)", stability = user) {
            val intent = result.getOrThrow() ?: return@field FieldValue.Unavailable(s(R.string.sticky_none))
            read(intent)
        }
    }
    fun extras(intent: Intent): Any = radioDumpExtras(radioExtrasOf(intent)).ifEmpty { FieldValue.Unavailable(s(R.string.sticky_no_extras)) }
    rows += field("sticky.explanation", s(R.string.sticky_explanation_label), "registerReceiver(null, IntentFilter)") { s(R.string.explain_sticky) }

    stickyRow("dock.state", R.string.sticky_dock_state, Intent.ACTION_DOCK_EVENT) {
        val state = it.getIntExtra(Intent.EXTRA_DOCK_STATE, -1)
        if (state == -1) FieldValue.Unavailable(s(R.string.sticky_no_dock_extra)) else "${radioDockStateName(state)} ($state)"
    }
    stickyRow("dock.extras", R.string.sticky_dock_extras, Intent.ACTION_DOCK_EVENT, ::extras)

    stickyRow("hdmi.state", R.string.sticky_hdmi_state, AudioManager.ACTION_HDMI_AUDIO_PLUG) {
        when (it.getIntExtra(AudioManager.EXTRA_AUDIO_PLUG_STATE, -1)) {
            -1 -> FieldValue.Unavailable(s(R.string.sticky_no_hdmi_extra))
            1 -> s(R.string.sticky_hdmi_plugged)
            else -> s(R.string.sticky_hdmi_unplugged)
        }
    }
    stickyRow("hdmi.extras", R.string.sticky_hdmi_extras, AudioManager.ACTION_HDMI_AUDIO_PLUG, ::extras)

    stickyRow("storage.low", R.string.sticky_storage_low, Intent.ACTION_DEVICE_STORAGE_LOW) { s(R.string.sticky_present, radioDumpExtras(radioExtrasOf(it))) }
    stickyRow("storage.ok", R.string.sticky_storage_ok, Intent.ACTION_DEVICE_STORAGE_OK) { s(R.string.sticky_present, radioDumpExtras(radioExtrasOf(it))) }
    return rows
}
