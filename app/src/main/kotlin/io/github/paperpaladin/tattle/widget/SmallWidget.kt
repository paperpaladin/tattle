// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import io.github.paperpaladin.tattle.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Battery level and state as the headline, then RAM used and storage free, each with a bar.
 * A tall cell also shows the battery temperature and power.
 * What is shown depends on the height the launcher gives: the two lower bars go first, then the
 * two lower lines. Values are read when the widget updates and not held.
 */
internal class SmallWidget : GlanceAppWidget() {
    // Exact, so the bars can be sized and rows dropped for the space there is.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) { WidgetReads.small(context) }
        val unavailable = context.getString(R.string.widget_unavailable)
        val battery = context.getString(R.string.widget_label_battery)
        val ram = context.getString(R.string.widget_label_ram)
        val storage = context.getString(R.string.widget_label_storage)
        val tapHint = context.getString(R.string.widget_refresh_description)
        provideContent {
            val size = LocalSize.current
            val padding = WidgetStyle.padding(size.height)
            val inner = size.width - padding * 2
            WidgetSurface(tapHint, padding) {
                Text(battery, style = WidgetStyle.label, maxLines = 1)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(data.battery ?: unavailable, style = WidgetStyle.hero, maxLines = 1)
                    Spacer(GlanceModifier.width(8.dp))
                    Text(data.state, style = WidgetStyle.body, maxLines = 1, modifier = GlanceModifier.padding(bottom = 6.dp))
                }
                data.batteryFraction?.let { WidgetBar(it, inner) }
                // Room to spare on a tall cell: the battery's temperature and power go under its bar.
                if (size.height >= 200.dp && data.detail.isNotEmpty()) {
                    Text(data.detail, style = WidgetStyle.body, maxLines = 1, modifier = GlanceModifier.padding(top = 8.dp))
                }
                if (size.height >= 130.dp) {
                    // Pushes the two meters to the bottom edge, so spare height sits between the groups.
                    Spacer(GlanceModifier.defaultWeight())
                    val bars = size.height >= 170.dp
                    Meter(ram, data.ram ?: unavailable, data.ramFraction.takeIf { bars }, inner)
                    Spacer(GlanceModifier.height(8.dp))
                    Meter(storage, data.storage ?: unavailable, data.storageUsedFraction.takeIf { bars }, inner)
                }
            }
        }
    }
}

/** A label with its value at the far end, and under them a bar when there is a fraction to show. */
@Composable
private fun Meter(label: String, value: String, fraction: Float?, width: Dp) {
    // Its own column: Glance keeps only the first ten children of a container and drops the rest without a word.
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text(label, style = WidgetStyle.label, maxLines = 1, modifier = GlanceModifier.defaultWeight())
            Text(value, style = WidgetStyle.smallValue, maxLines = 1)
        }
        if (fraction != null) {
            Spacer(GlanceModifier.height(4.dp))
            WidgetBar(fraction, width, height = 4.dp)
        }
    }
}

class SmallWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SmallWidget()
}
