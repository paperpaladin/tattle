// SPDX-License-Identifier: GPL-3.0-or-later
// InlinedApi: the newer constants are plain values and are safe to pass on older releases.
// DEPRECATION: Display.getSize, getRealSize and getRealMetrics are deprecated in favour of WindowMetrics,
// but they are the only per-display source of these values, and what they return is the point of the row.
@file:Suppress("InlinedApi", "DEPRECATION")

package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import androidx.annotation.ChecksSdkIntAtLeast
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * Tab 8, display. API levels and permissions were checked against the reference and the SDK 37.2
 * api-versions.xml in December 2026. No read in this tab needs a permission.
 *
 * The provider runs on a background thread with the application context, which is not a visual context.
 * Display objects come from DisplayManager, so their own getters need no window. Rows that need a window
 * say in their source which derived context they used.
 */
fun displayFields(context: Context): List<Field> {
    val manager = context.getSystemService(DisplayManager::class.java)
    val displays = try {
        manager.displays.toList()
    } catch (t: Throwable) {
        return listOf(
            field("display.displays", context.getString(R.string.dp_displays), "DisplayManager.getDisplays()") { throw t },
        )
    }
    val perDisplay = displays.flatMap { display ->
        val rows = DisplayRows(context, display, displays.size > 1)
        rows.basics() + rows.modes() + rows.hdr() + rows.panel() + rows.productInfo() + rows.window()
    }
    return managerFields(context, manager, displays) + perDisplay + systemBarFields(context) +
        foldFields(context) + configurationFields(context) + displaySettingFields(context)
}

/** A row with an id under "display." and its label from a string resource. */
@ChecksSdkIntAtLeast(parameter = 4, lambda = 6)
internal inline fun row(
    context: Context, id: String, label: Int, source: String,
    minSdk: Int = 0, stability: Stability? = null, read: () -> Any?,
): Field = field("display.$id", context.getString(label), source, stability = stability, minSdk = minSdk, read = read)

internal fun px(text: String) = FieldValue.Ok(text, "px")

/** True on Android 16 QPR2 (API 36.1) and later. SDK_INT_FULL itself only exists from API 36. */
@ChecksSdkIntAtLeast(api = Build.VERSION_CODES_FULL.BAKLAVA_1)
internal fun isAtLeast36_1(): Boolean =
    Build.VERSION.SDK_INT >= 36 && Build.VERSION.SDK_INT_FULL >= Build.VERSION_CODES_FULL.BAKLAVA_1

private fun managerFields(context: Context, manager: DisplayManager, displays: List<Display>): List<Field> = listOf(
    // The reference does not say so on getDisplays(), but Display.FLAG_PRIVATE and
    // VIRTUAL_DISPLAY_FLAG_PUBLIC do: a private virtual display is only listed for the app that owns it.
    // So this list is every public display plus this app's own, not every display on the device.
    row(context, "displays", R.string.dp_displays, "DisplayManager.getDisplays()") {
        displays.map { "${it.displayId}: ${it.name}" }
    },
    row(
        context, "displays.presentation", R.string.dp_displays_presentation,
        "DisplayManager.getDisplays(DISPLAY_CATEGORY_PRESENTATION)",
    ) {
        manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).map { "${it.displayId}: ${it.name}" }
            .ifEmpty { FieldValue.Unavailable(context.getString(R.string.dp_none)) }
    },
    // Added in API 36.1. Lists built-in panels even when they are inactive, such as the other screen of a
    // foldable. The reference warns that the id of an inactive display may change once it becomes active.
    row(
        context, "displays.built_in", R.string.dp_displays_built_in,
        "DisplayManager.getDisplays(DISPLAY_CATEGORY_BUILT_IN_DISPLAYS)", stability = Stability.PERMANENT_HARDWARE,
    ) {
        if (!isAtLeast36_1()) FieldValue.Unavailable(context.getString(R.string.dp_needs_36_1))
        else manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_BUILT_IN_DISPLAYS)
            .map { "${it.displayId}: ${it.name}" }
            .ifEmpty { FieldValue.Unavailable(context.getString(R.string.dp_none)) }
    },
)

/** The rows for one display. Ids are "display.<displayId>.<name>". */
internal class DisplayRows(val context: Context, val display: Display, private val multiple: Boolean) {
    val prefix = display.displayId.toString()
    val realMetrics = runCatching { DisplayMetrics().also { display.getRealMetrics(it) } }

    fun s(id: Int, vararg args: Any): String = context.getString(id, *args)

    // With more than one display the same label would repeat, so each label then names its display.
    fun label(id: Int): String =
        if (multiple) context.getString(R.string.dp_on_display, s(id), display.displayId) else s(id)

    @ChecksSdkIntAtLeast(parameter = 3, lambda = 5)
    inline fun row(
        name: String, label: Int, source: String,
        minSdk: Int = 0, stability: Stability? = null, read: () -> Any?,
    ): Field = field("display.$prefix.$name", label(label), source, stability = stability, minSdk = minSdk, read = read)

    fun basics(): List<Field> = listOf(
        row("name", R.string.dp_name, "Display.getName()") { display.name },
        // Logical display ids are assigned as displays appear. 0 is the default display.
        row("id", R.string.dp_id, "Display.getDisplayId()") { display.displayId },
        row("valid", R.string.dp_valid, "Display.isValid()") { display.isValid },
        // Added in API 36.1: true for a panel that is part of the device.
        row("internal", R.string.dp_internal, "Display.isInternal()", stability = Stability.PERMANENT_HARDWARE) {
            if (isAtLeast36_1()) display.isInternal else FieldValue.Unavailable(s(R.string.dp_needs_36_1))
        },
        // The reference notes that FLAG_SECURE and FLAG_SUPPORTS_PROTECTED_BUFFERS only appear on an
        // external display once HDCP negotiation completes, so flags are not a stable value.
        row("flags", R.string.dp_flags, "Display.getFlags()") {
            "${displayFlagNames(display.flags, s(R.string.dp_none)).joinToString(", ")} (0x${Integer.toHexString(display.flags)})"
        },
        row("state", R.string.dp_state, "Display.getState()") { "${displayStateName(display.state)} (${display.state})" },
        row("rotation", R.string.dp_rotation, "Display.getRotation()") { rotationName(display.rotation) },
        // Deprecated in API 30. Excludes system decorations, and for a Display that did not come from an
        // activity it describes the application as a whole, not a window.
        row("size", R.string.dp_size, "Display.getSize(), deprecated in API 30", stability = Stability.USER_CHANGEABLE) {
            Point().also { display.getSize(it) }.let { px("${it.x} x ${it.y}") }
        },
        // Deprecated in API 31. Follows the current rotation, and follows an emulated size set with "wm size".
        row(
            "real_size", R.string.dp_real_size, "Display.getRealSize(), deprecated in API 31",
            stability = Stability.USER_CHANGEABLE,
        ) { Point().also { display.getRealSize(it) }.let { px("${it.x} x ${it.y}") } },
        row("size_range", R.string.dp_size_range, "Display.getCurrentSizeRange()", stability = Stability.USER_CHANGEABLE) {
            val smallest = Point()
            val largest = Point()
            display.getCurrentSizeRange(smallest, largest)
            px("${smallest.x} x ${smallest.y} to ${largest.x} x ${largest.y}")
        },
        // The user changes this with the display size setting, and "wm density" overrides it.
        row(
            "density_dpi", R.string.dp_density_dpi, "Display.getRealMetrics().densityDpi",
            stability = Stability.USER_CHANGEABLE,
        ) { FieldValue.Ok(realMetrics.getOrThrow().densityDpi.toString(), "dpi") },
        row(
            "density", R.string.dp_density, "Display.getRealMetrics().density",
            stability = Stability.USER_CHANGEABLE,
        ) { trimNumber(realMetrics.getOrThrow().density, 4) },
        // xdpi and ydpi describe the panel, not the user's density setting. Some devices report a
        // nominal figure here, which makes the diagonal below wrong by the same proportion.
        row("xdpi", R.string.dp_xdpi, "Display.getRealMetrics().xdpi", stability = Stability.PERMANENT_HARDWARE) {
            FieldValue.Ok(trimNumber(realMetrics.getOrThrow().xdpi, 3), "dpi")
        },
        row("ydpi", R.string.dp_ydpi, "Display.getRealMetrics().ydpi", stability = Stability.PERMANENT_HARDWARE) {
            FieldValue.Ok(trimNumber(realMetrics.getOrThrow().ydpi, 3), "dpi")
        },
        row(
            "diagonal", R.string.dp_diagonal, "Computed from Display.getRealMetrics() widthPixels, heightPixels, xdpi, ydpi",
            stability = Stability.PERMANENT_HARDWARE,
        ) {
            val m = realMetrics.getOrThrow()
            diagonalInches(m.widthPixels, m.heightPixels, m.xdpi, m.ydpi)?.let { FieldValue.Ok(trimNumber(it), "in") }
                ?: FieldValue.Unavailable(s(R.string.dp_no_dpi))
        },
        row(
            "aspect_ratio", R.string.dp_aspect_ratio, "Computed from Display.getRealMetrics() widthPixels, heightPixels",
            stability = Stability.PERMANENT_HARDWARE,
        ) { realMetrics.getOrThrow().let { aspectRatio(it.widthPixels, it.heightPixels) } },
    )
}
