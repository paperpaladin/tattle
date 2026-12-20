// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.overlay

import io.github.paperpaladin.tattle.monitor.ZoneTemp

/** A window position in pixels from the top left of the screen. */
internal data class ScreenPoint(val x: Int, val y: Int)

/** Pure logic for the floating overlay: the three size and opacity steps, and where it may sit. */
internal object OverlayLogic {
    /** Text sizes in sp, smallest first. */
    val TEXT_SP = listOf(11f, 14f, 18f)

    /** Opacity of the whole overlay, most see-through first. */
    val OPACITY = listOf(0.4f, 0.7f, 1.0f)

    const val DEFAULT_SIZE_STEP = 1
    const val DEFAULT_OPACITY_STEP = 1

    /** A stored step that is out of range becomes the nearest valid one. */
    fun clampStep(step: Int): Int = step.coerceIn(0, 2)

    fun textSp(step: Int): Float = TEXT_SP[clampStep(step)]

    fun opacity(step: Int): Float = OPACITY[clampStep(step)]

    /**
     * Keeps a window of [width] by [height] fully on a screen of [screenWidth] by [screenHeight].
     * A window larger than the screen sits at 0, so its top left corner stays reachable.
     */
    fun clampPosition(x: Int, y: Int, width: Int, height: Int, screenWidth: Int, screenHeight: Int): ScreenPoint =
        ScreenPoint(
            x.coerceIn(0, maxOf(0, screenWidth - width)),
            y.coerceIn(0, maxOf(0, screenHeight - height)),
        )

    /** The highest clock among the cores that could be read, in kHz. Null when none could. */
    fun highestKhz(cores: List<Long?>): Long? = cores.filterNotNull().maxOrNull()

    /** The hottest thermal zone, or null for none. */
    fun hottestZone(zones: List<ZoneTemp>): ZoneTemp? = zones.maxByOrNull { it.celsius }
}
