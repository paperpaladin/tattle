// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability

// Part 4: every public ViewConfiguration getter, ids viewconfig.*. The scaled values depend on the screen density, so
// they change with the display size setting. The base values are the unscaled constants the system starts from. The
// values come from a ViewConfiguration of the application context, which has no window.
// getFocusTraversalThreshold and isFocusNavigationEnabled (37.1) take an input device, axis and source, and describe
// focus navigation, not a hardware value, so they are not read here. The millisecond getters (36.1) repeat the
// static timeouts per configuration and are attempted from Android 16; an older release shows them as unsupported.

/** The first input device that has a rotary encoder, or null. */
private fun inputTabRotaryDevice(): Int? =
    InputDevice.getDeviceIds().firstOrNull { InputDevice.getDevice(it)?.supportsSource(InputDevice.SOURCE_ROTARY_ENCODER) == true }

@Suppress("DEPRECATION")
internal fun inputTabViewConfigFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val vc = ViewConfiguration.get(context.applicationContext)
    val rotary = ::inputTabRotaryDevice
    return listOf(
        inputTabField("viewconfig.tap_timeout", s(R.string.viewconfig_tap_timeout), "ViewConfiguration.getTapTimeout()", null) { FieldValue.Ok((ViewConfiguration.getTapTimeout()).toString(), "ms") },
        inputTabField("viewconfig.double_tap_timeout", s(R.string.viewconfig_double_tap_timeout), "ViewConfiguration.getDoubleTapTimeout()", null) { FieldValue.Ok((ViewConfiguration.getDoubleTapTimeout()).toString(), "ms") },
        inputTabField("viewconfig.long_press_timeout", s(R.string.viewconfig_long_press_timeout), "ViewConfiguration.getLongPressTimeout()", null) { FieldValue.Ok((ViewConfiguration.getLongPressTimeout()).toString(), "ms") },
        inputTabField("viewconfig.key_repeat_timeout", s(R.string.viewconfig_key_repeat_timeout), "ViewConfiguration.getKeyRepeatTimeout()", null, minSdk = 12) { FieldValue.Ok((ViewConfiguration.getKeyRepeatTimeout()).toString(), "ms") },
        inputTabField("viewconfig.key_repeat_delay", s(R.string.viewconfig_key_repeat_delay), "ViewConfiguration.getKeyRepeatDelay()", null, minSdk = 12) { FieldValue.Ok((ViewConfiguration.getKeyRepeatDelay()).toString(), "ms") },
        inputTabField("viewconfig.jump_tap_timeout", s(R.string.viewconfig_jump_tap_timeout), "ViewConfiguration.getJumpTapTimeout()", null) { FieldValue.Ok((ViewConfiguration.getJumpTapTimeout()).toString(), "ms") },
        inputTabField("viewconfig.multi_press_timeout", s(R.string.viewconfig_multi_press_timeout), "ViewConfiguration.getMultiPressTimeout()", null, minSdk = 31) { FieldValue.Ok((ViewConfiguration.getMultiPressTimeout()).toString(), "ms") },
        inputTabField("viewconfig.pressed_state_duration", s(R.string.viewconfig_pressed_state_duration), "ViewConfiguration.getPressedStateDuration()", null) { FieldValue.Ok((ViewConfiguration.getPressedStateDuration()).toString(), "ms") },
        inputTabField("viewconfig.zoom_controls_timeout", s(R.string.viewconfig_zoom_controls_timeout), "ViewConfiguration.getZoomControlsTimeout()", null) { FieldValue.Ok((ViewConfiguration.getZoomControlsTimeout()).toString(), "ms") },
        inputTabField("viewconfig.global_action_key_timeout", s(R.string.viewconfig_global_action_key_timeout), "ViewConfiguration.getGlobalActionKeyTimeout()", null) { FieldValue.Ok((ViewConfiguration.getGlobalActionKeyTimeout()).toString(), "ms") },
        inputTabField("viewconfig.action_mode_hide_duration", s(R.string.viewconfig_action_mode_hide_duration), "ViewConfiguration.getDefaultActionModeHideDuration()", null, minSdk = 23) { FieldValue.Ok((ViewConfiguration.getDefaultActionModeHideDuration()).toString(), "ms") },
        inputTabField("viewconfig.scroll_bar_fade_duration", s(R.string.viewconfig_scroll_bar_fade_duration), "ViewConfiguration.getScrollBarFadeDuration()", null, minSdk = 5) { FieldValue.Ok((ViewConfiguration.getScrollBarFadeDuration()).toString(), "ms") },
        inputTabField("viewconfig.scroll_default_delay", s(R.string.viewconfig_scroll_default_delay), "ViewConfiguration.getScrollDefaultDelay()", null, minSdk = 5) { FieldValue.Ok((ViewConfiguration.getScrollDefaultDelay()).toString(), "ms") },
        inputTabField("viewconfig.touch_slop", s(R.string.viewconfig_touch_slop), "ViewConfiguration.getScaledTouchSlop()", Stability.USER_CHANGEABLE) { FieldValue.Ok((vc.scaledTouchSlop).toString(), "px") },
        inputTabField("viewconfig.touch_slop_base", s(R.string.viewconfig_touch_slop_base), "ViewConfiguration.getTouchSlop()", null) { FieldValue.Ok((ViewConfiguration.getTouchSlop()).toString(), "px") },
        inputTabField("viewconfig.paging_touch_slop", s(R.string.viewconfig_paging_touch_slop), "ViewConfiguration.getScaledPagingTouchSlop()", Stability.USER_CHANGEABLE, minSdk = 8) { FieldValue.Ok((vc.scaledPagingTouchSlop).toString(), "px") },
        inputTabField("viewconfig.double_tap_slop", s(R.string.viewconfig_double_tap_slop), "ViewConfiguration.getScaledDoubleTapSlop()", Stability.USER_CHANGEABLE) { FieldValue.Ok((vc.scaledDoubleTapSlop).toString(), "px") },
        inputTabField("viewconfig.window_touch_slop", s(R.string.viewconfig_window_touch_slop), "ViewConfiguration.getScaledWindowTouchSlop()", Stability.USER_CHANGEABLE) { FieldValue.Ok((vc.scaledWindowTouchSlop).toString(), "px") },
        inputTabField("viewconfig.window_touch_slop_base", s(R.string.viewconfig_window_touch_slop_base), "ViewConfiguration.getWindowTouchSlop()", null) { FieldValue.Ok((ViewConfiguration.getWindowTouchSlop()).toString(), "px") },
        inputTabField("viewconfig.edge_slop", s(R.string.viewconfig_edge_slop), "ViewConfiguration.getScaledEdgeSlop()", Stability.USER_CHANGEABLE) { FieldValue.Ok((vc.scaledEdgeSlop).toString(), "px") },
        inputTabField("viewconfig.edge_slop_base", s(R.string.viewconfig_edge_slop_base), "ViewConfiguration.getEdgeSlop()", null) { FieldValue.Ok((ViewConfiguration.getEdgeSlop()).toString(), "px") },
        inputTabField("viewconfig.hover_slop", s(R.string.viewconfig_hover_slop), "ViewConfiguration.getScaledHoverSlop()", Stability.USER_CHANGEABLE, minSdk = 28) { FieldValue.Ok((vc.scaledHoverSlop).toString(), "px") },
        inputTabField("viewconfig.min_scaling_span", s(R.string.viewconfig_min_scaling_span), "ViewConfiguration.getScaledMinimumScalingSpan()", Stability.USER_CHANGEABLE, minSdk = 29) { FieldValue.Ok((vc.scaledMinimumScalingSpan).toString(), "px") },
        inputTabField("viewconfig.min_fling_velocity", s(R.string.viewconfig_min_fling_velocity), "ViewConfiguration.getScaledMinimumFlingVelocity()", Stability.USER_CHANGEABLE) { FieldValue.Ok((vc.scaledMinimumFlingVelocity).toString(), "px/s") },
        inputTabField("viewconfig.max_fling_velocity", s(R.string.viewconfig_max_fling_velocity), "ViewConfiguration.getScaledMaximumFlingVelocity()", Stability.USER_CHANGEABLE, minSdk = 4) { FieldValue.Ok((vc.scaledMaximumFlingVelocity).toString(), "px/s") },
        inputTabField("viewconfig.min_fling_velocity_base", s(R.string.viewconfig_min_fling_velocity_base), "ViewConfiguration.getMinimumFlingVelocity()", null) { FieldValue.Ok((ViewConfiguration.getMinimumFlingVelocity()).toString(), "px/s") },
        inputTabField("viewconfig.max_fling_velocity_base", s(R.string.viewconfig_max_fling_velocity_base), "ViewConfiguration.getMaximumFlingVelocity()", null) { FieldValue.Ok((ViewConfiguration.getMaximumFlingVelocity()).toString(), "px/s") },
        inputTabField("viewconfig.scroll_bar_size", s(R.string.viewconfig_scroll_bar_size), "ViewConfiguration.getScaledScrollBarSize()", Stability.USER_CHANGEABLE) { FieldValue.Ok((vc.scaledScrollBarSize).toString(), "px") },
        inputTabField("viewconfig.scroll_bar_size_base", s(R.string.viewconfig_scroll_bar_size_base), "ViewConfiguration.getScrollBarSize()", null) { FieldValue.Ok((ViewConfiguration.getScrollBarSize()).toString(), "px") },
        inputTabField("viewconfig.fading_edge_length", s(R.string.viewconfig_fading_edge_length), "ViewConfiguration.getScaledFadingEdgeLength()", Stability.USER_CHANGEABLE) { FieldValue.Ok((vc.scaledFadingEdgeLength).toString(), "px") },
        inputTabField("viewconfig.fading_edge_length_base", s(R.string.viewconfig_fading_edge_length_base), "ViewConfiguration.getFadingEdgeLength()", null) { FieldValue.Ok((ViewConfiguration.getFadingEdgeLength()).toString(), "px") },
        inputTabField("viewconfig.overscroll_distance", s(R.string.viewconfig_overscroll_distance), "ViewConfiguration.getScaledOverscrollDistance()", Stability.USER_CHANGEABLE, minSdk = 9) { FieldValue.Ok((vc.scaledOverscrollDistance).toString(), "px") },
        inputTabField("viewconfig.overfling_distance", s(R.string.viewconfig_overfling_distance), "ViewConfiguration.getScaledOverflingDistance()", Stability.USER_CHANGEABLE, minSdk = 9) { FieldValue.Ok((vc.scaledOverflingDistance).toString(), "px") },
        inputTabField("viewconfig.max_drawing_cache", s(R.string.viewconfig_max_drawing_cache), "ViewConfiguration.getScaledMaximumDrawingCacheSize()", Stability.USER_CHANGEABLE) { FieldValue.Ok((vc.scaledMaximumDrawingCacheSize).toString(), "bytes") },
        inputTabField("viewconfig.max_drawing_cache_base", s(R.string.viewconfig_max_drawing_cache_base), "ViewConfiguration.getMaximumDrawingCacheSize()", null) { FieldValue.Ok((ViewConfiguration.getMaximumDrawingCacheSize()).toString(), "bytes") },
        inputTabField("viewconfig.scroll_friction", s(R.string.viewconfig_scroll_friction), "ViewConfiguration.getScrollFriction()", null) { ViewConfiguration.getScrollFriction() },
        inputTabField("viewconfig.ambiguous_gesture", s(R.string.viewconfig_ambiguous_gesture), "ViewConfiguration.getAmbiguousGestureMultiplier()", null, minSdk = 29) { ViewConfiguration.getAmbiguousGestureMultiplier() },
        inputTabField("viewconfig.ambiguous_gesture_scaled", s(R.string.viewconfig_ambiguous_gesture_scaled), "ViewConfiguration.getScaledAmbiguousGestureMultiplier()", null, minSdk = 30) { vc.scaledAmbiguousGestureMultiplier },
        inputTabField("viewconfig.horizontal_scroll_factor", s(R.string.viewconfig_horizontal_scroll_factor), "ViewConfiguration.getScaledHorizontalScrollFactor()", Stability.USER_CHANGEABLE, minSdk = 26) { FieldValue.Ok((vc.scaledHorizontalScrollFactor).toString(), "px per scroll unit") },
        inputTabField("viewconfig.vertical_scroll_factor", s(R.string.viewconfig_vertical_scroll_factor), "ViewConfiguration.getScaledVerticalScrollFactor()", Stability.USER_CHANGEABLE, minSdk = 26) { FieldValue.Ok((vc.scaledVerticalScrollFactor).toString(), "px per scroll unit") },
        inputTabField("viewconfig.handwriting_slop", s(R.string.viewconfig_handwriting_slop), "ViewConfiguration.getScaledHandwritingSlop()", Stability.USER_CHANGEABLE, minSdk = 34) { FieldValue.Ok((vc.scaledHandwritingSlop).toString(), "px") },
        inputTabField("viewconfig.handwriting_line_margin", s(R.string.viewconfig_handwriting_line_margin), "ViewConfiguration.getScaledHandwritingGestureLineMargin()", Stability.USER_CHANGEABLE, minSdk = 34) { FieldValue.Ok((vc.scaledHandwritingGestureLineMargin).toString(), "px") },
        inputTabField("viewconfig.menu_shortcuts_with_keyboard", s(R.string.viewconfig_menu_shortcuts_with_keyboard), "ViewConfiguration.shouldShowMenuShortcutsWhenKeyboardPresent()", null, minSdk = 28) { vc.shouldShowMenuShortcutsWhenKeyboardPresent() },
        // The rotary encoder fling velocities (34) need a device that has a rotary encoder, such as a watch crown.
        inputTabField("viewconfig.rotary_min_fling_velocity", s(R.string.viewconfig_rotary_min_fling), "ViewConfiguration.getScaledMinimumFlingVelocity(int, int, int)", Stability.USER_CHANGEABLE, minSdk = 34) {
            rotary()?.let { FieldValue.Ok(vc.getScaledMinimumFlingVelocity(it, MotionEvent.AXIS_SCROLL, InputDevice.SOURCE_ROTARY_ENCODER).toString(), "px/s") }
                ?: FieldValue.Unavailable(s(R.string.viewconfig_no_rotary))
        },
        inputTabField("viewconfig.rotary_max_fling_velocity", s(R.string.viewconfig_rotary_max_fling), "ViewConfiguration.getScaledMaximumFlingVelocity(int, int, int)", Stability.USER_CHANGEABLE, minSdk = 34) {
            rotary()?.let { FieldValue.Ok(vc.getScaledMaximumFlingVelocity(it, MotionEvent.AXIS_SCROLL, InputDevice.SOURCE_ROTARY_ENCODER).toString(), "px/s") }
                ?: FieldValue.Unavailable(s(R.string.viewconfig_no_rotary))
        },
    ) + inputTabViewConfig361(context, vc)
}

/**
 * The getters added in 36.1. Lint checks them against API 36.1 and a device on 36.0 does not have them, so they are
 * guarded by minSdk = 36 and isAtLeast36_1(): on 36.0 they read "needs 36.1" instead of a blocked NoSuchMethodError.
 */
@SuppressLint("NewApi")
private fun inputTabViewConfig361(context: Context, vc: ViewConfiguration): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        inputTabField("viewconfig.tap_timeout_ms", s(R.string.viewconfig_tap_timeout_ms), "ViewConfiguration.getTapTimeoutMillis()", null, minSdk = 36) { if (!isAtLeast36_1()) return@inputTabField FieldValue.Unavailable(s(R.string.dp_needs_36_1)); FieldValue.Ok((vc.tapTimeoutMillis).toString(), "ms") },
        inputTabField("viewconfig.double_tap_timeout_ms", s(R.string.viewconfig_double_tap_timeout_ms), "ViewConfiguration.getDoubleTapTimeoutMillis()", null, minSdk = 36) { if (!isAtLeast36_1()) return@inputTabField FieldValue.Unavailable(s(R.string.dp_needs_36_1)); FieldValue.Ok((vc.doubleTapTimeoutMillis).toString(), "ms") },
        inputTabField("viewconfig.long_press_timeout_ms", s(R.string.viewconfig_long_press_timeout_ms), "ViewConfiguration.getLongPressTimeoutMillis()", null, minSdk = 36) { if (!isAtLeast36_1()) return@inputTabField FieldValue.Unavailable(s(R.string.dp_needs_36_1)); FieldValue.Ok((vc.longPressTimeoutMillis).toString(), "ms") },
        inputTabField("viewconfig.multi_press_timeout_ms", s(R.string.viewconfig_multi_press_timeout_ms), "ViewConfiguration.getMultiPressTimeoutMillis()", null, minSdk = 36) { if (!isAtLeast36_1()) return@inputTabField FieldValue.Unavailable(s(R.string.dp_needs_36_1)); FieldValue.Ok((vc.multiPressTimeoutMillis).toString(), "ms") },
        inputTabField("viewconfig.text_cursor_blink", s(R.string.viewconfig_text_cursor_blink), "ViewConfiguration.getTextCursorBlinkIntervalMillis()", null, minSdk = 36) { if (!isAtLeast36_1()) return@inputTabField FieldValue.Unavailable(s(R.string.dp_needs_36_1)); FieldValue.Ok((vc.textCursorBlinkIntervalMillis).toString(), "ms") },
        inputTabField("viewconfig.scroll_friction_amount", s(R.string.viewconfig_scroll_friction_amount), "ViewConfiguration.getScrollFrictionAmount()", null, minSdk = 36) { if (!isAtLeast36_1()) return@inputTabField FieldValue.Unavailable(s(R.string.dp_needs_36_1)); vc.scrollFrictionAmount },
    )
}
