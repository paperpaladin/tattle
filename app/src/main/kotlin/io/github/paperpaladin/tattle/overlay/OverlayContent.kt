// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.monitor.MonitorState
import io.github.paperpaladin.tattle.widget.WidgetLogic

/**
 * The box drawn in the overlay window: the newest sample from [MonitorState], four lines. Fixed
 * black and white, because it sits over any app and cannot follow their colours. Moving it is done
 * by the window's touch listener, not here.
 */
@Composable
internal fun OverlayContent() {
    val samples by MonitorState.samples.collectAsState()
    // Android hides the window when "Display over other apps" is taken away but leaves it, and the sampling, in
    // place. Each sample checks, and the overlay is removed once it may no longer draw.
    val context = LocalContext.current
    LaunchedEffect(samples) { if (!OverlayController.canDraw(context)) OverlayController.hide(context) }
    val sizeStep by OverlayController.sizeStep.collectAsState()
    val opacityStep by OverlayController.opacityStep.collectAsState()
    val sample = samples.lastOrNull()
    val none = stringResource(R.string.overlay_unavailable)
    val size = OverlayLogic.textSp(sizeStep).sp
    Column(
        Modifier
            .alpha(OverlayLogic.opacity(opacityStep))
            .background(Color.Black, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        val lines = listOf(
            stringResource(R.string.overlay_cpu, WidgetLogic.mhz(sample?.let { OverlayLogic.highestKhz(it.coreKhz) }) ?: none),
            stringResource(R.string.overlay_battery_temp, WidgetLogic.celsius(sample?.batteryC) ?: none),
            stringResource(
                R.string.overlay_zone_temp,
                WidgetLogic.celsius(sample?.let { OverlayLogic.hottestZone(it.zones)?.celsius }) ?: none,
            ),
            stringResource(R.string.overlay_power, WidgetLogic.watts(sample?.powerW) ?: none),
            stringResource(R.string.overlay_display, WidgetLogic.hertz(sample?.refreshHz) ?: none),
        )
        lines.forEach { Text(it, color = Color.White, fontSize = size, fontFamily = FontFamily.Monospace, maxLines = 1) }
    }
}
