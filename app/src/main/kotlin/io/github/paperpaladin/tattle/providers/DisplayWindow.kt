// SPDX-License-Identifier: GPL-3.0-or-later
// DiscouragedApi, InternalInsetResource: the bar heights and the navigation mode are framework-internal
// resources with no public constant. Looking them up by name is the attempt this tab reports on.
@file:Suppress("DiscouragedApi", "InternalInsetResource")

package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import androidx.annotation.RequiresApi
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

/**
 * A WindowManager for this display and the words that describe how it was obtained.
 *
 * The reference says a display context is not a UI context and that a WindowManager must come from a
 * window context made with createDisplayContext(display).createWindowContext(type, null), API 30.
 * TYPE_APPLICATION is the type the reference uses in its own example. If the system refuses the window
 * context, for instance on a private display owned by another app, the display context is used instead
 * and the source text says so, with the refusal.
 *
 * The reference calls creating a window context expensive. One is made per display on every load and
 * released when it is collected, which is fine for a tab read on demand. Cache it per display id if this
 * tab is ever refreshed on a timer.
 */
@RequiresApi(30)
private fun DisplayRows.windowManager(): Pair<Result<WindowManager>, String> {
    val displayContext = runCatching { context.createDisplayContext(display) }
    val windowContext = displayContext.mapCatching {
        it.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION, null)
    }
    return if (windowContext.isSuccess) {
        windowContext.mapCatching { it.getSystemService(WindowManager::class.java) } to
            "createDisplayContext(display).createWindowContext(TYPE_APPLICATION)"
    } else {
        displayContext.mapCatching { it.getSystemService(WindowManager::class.java) } to
            "createDisplayContext(display) only, the window context was refused: ${windowContext.exceptionOrNull()}"
    }
}

private val insetKinds = listOf(
    "status_bars" to R.string.dp_insets_status_bars,
    "navigation_bars" to R.string.dp_insets_navigation_bars,
    "caption_bar" to R.string.dp_insets_caption_bar,
    "system_gestures" to R.string.dp_insets_system_gestures,
    "mandatory_system_gestures" to R.string.dp_insets_mandatory_gestures,
    "tappable_element" to R.string.dp_insets_tappable_element,
    "display_cutout" to R.string.dp_insets_display_cutout,
)

@RequiresApi(30)
private fun insetType(name: String): Int = when (name) {
    "status_bars" -> WindowInsets.Type.statusBars()
    "navigation_bars" -> WindowInsets.Type.navigationBars()
    "caption_bar" -> WindowInsets.Type.captionBar()
    "system_gestures" -> WindowInsets.Type.systemGestures()
    "mandatory_system_gestures" -> WindowInsets.Type.mandatorySystemGestures()
    "tappable_element" -> WindowInsets.Type.tappableElement()
    else -> WindowInsets.Type.displayCutout()
}

/**
 * Window metrics and system bar insets for one display, API 30 and later. They describe a full-size
 * window on the display, not this app's activity, so split-screen or freeform bounds do not show here.
 */
internal fun DisplayRows.window(): List<Field> {
    val (manager, how) =
        if (Build.VERSION.SDK_INT >= 30) windowManager()
        else Result.failure<WindowManager>(IllegalStateException()) to "needs a window context"
    val changeable = Stability.USER_CHANGEABLE
    return listOf(
        row(
            "window.current_bounds", R.string.dp_window_current,
            "WindowManager.getCurrentWindowMetrics().getBounds(), $how", minSdk = 30, stability = changeable,
        ) { manager.getOrThrow().currentWindowMetrics.bounds.let { px("${it.width()} x ${it.height()} at ${it.left},${it.top}") } },
        row(
            "window.maximum_bounds", R.string.dp_window_maximum,
            "WindowManager.getMaximumWindowMetrics().getBounds(), $how", minSdk = 30, stability = changeable,
        ) { manager.getOrThrow().maximumWindowMetrics.bounds.let { px("${it.width()} x ${it.height()} at ${it.left},${it.top}") } },
        row(
            "window.density", R.string.dp_window_density,
            "WindowManager.getCurrentWindowMetrics().getDensity(), $how", minSdk = 34, stability = changeable,
        ) { trimNumber(manager.getOrThrow().currentWindowMetrics.density, 4) },
    ) + insetKinds.map { (name, label) ->
        // Insets of each kind as they would be with the bars showing, whatever is hidden at the moment.
        row(
            "window.insets.$name", label,
            "WindowManager.getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(), $how",
            minSdk = 30, stability = changeable,
        ) {
            val insets = manager.getOrThrow().currentWindowMetrics.windowInsets
            px(insetsText(insets.getInsetsIgnoringVisibility(insetType(name))))
        }
    } + listOf(
        row(
            "window.privacy_indicator_bounds", R.string.dp_window_privacy_indicator,
            "WindowManager.getCurrentWindowMetrics().getWindowInsets().getPrivacyIndicatorBounds(), $how", minSdk = 31,
        ) {
            manager.getOrThrow().currentWindowMetrics.windowInsets.privacyIndicatorBounds?.let { px(rectText(it)) }
                ?: FieldValue.Unavailable(s(R.string.dp_not_reported))
        },
        row(
            "window.round", R.string.dp_window_round,
            "WindowManager.getCurrentWindowMetrics().getWindowInsets().isRound(), $how", minSdk = 30,
        ) { manager.getOrThrow().currentWindowMetrics.windowInsets.isRound },
        // Off when the GPU cannot do it, in battery saver, and when the user turned blurs off.
        row(
            "window.cross_window_blur", R.string.dp_window_blur, "WindowManager.isCrossWindowBlurEnabled(), $how",
            minSdk = 31, stability = changeable,
        ) { manager.getOrThrow().isCrossWindowBlurEnabled },
    )
}

private fun systemResourceId(name: String, type: String): Int = Resources.getSystem().getIdentifier(name, type, "android")

/** System bar sizes and navigation mode from framework-internal resources, and what needs an activity. */
internal fun systemBarFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val missing = FieldValue.Unavailable(s(R.string.dp_resource_missing))
    return listOf(
        // Works on every release, unlike the insets above, but an OEM may not honour or keep these names.
        row(
            context, "bars.status_bar_height", R.string.dp_status_bar_height,
            "Resources.getSystem() dimen android:status_bar_height, internal resource",
            stability = Stability.USER_CHANGEABLE,
        ) {
            val id = systemResourceId("status_bar_height", "dimen")
            if (id == 0) missing else px(Resources.getSystem().getDimensionPixelSize(id).toString())
        },
        row(
            context, "bars.navigation_bar_height", R.string.dp_navigation_bar_height,
            "Resources.getSystem() dimen android:navigation_bar_height, internal resource",
            stability = Stability.USER_CHANGEABLE,
        ) {
            val id = systemResourceId("navigation_bar_height", "dimen")
            if (id == 0) missing else px(Resources.getSystem().getDimensionPixelSize(id).toString())
        },
        // Attempt. The resource exists from Android 10, when gesture navigation arrived, and the system
        // swaps its value with a resource overlay when the user changes navigation mode.
        row(
            context, "navigation.mode.resource", R.string.dp_nav_mode_resource,
            "Resources.getSystem() integer android:config_navBarInteractionMode, internal resource",
            stability = Stability.USER_CHANGEABLE,
        ) {
            val id = systemResourceId("config_navBarInteractionMode", "integer")
            if (id == 0) missing else Resources.getSystem().getInteger(id).let { "${navBarModeName(it)} ($it)" }
        },
        // The window context above stands in for a window on the display. The bounds of this app's own
        // activity in split-screen or freeform mode, and the insets its window really receives, can only
        // be read from the activity, which this provider is not given.
        row(context, "window.activity", R.string.dp_window_activity, "Activity.getWindowManager().getCurrentWindowMetrics()") {
            FieldValue.Unavailable(s(R.string.dp_needs_activity))
        },
    )
}
