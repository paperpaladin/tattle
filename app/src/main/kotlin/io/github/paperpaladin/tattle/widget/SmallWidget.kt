// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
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
        val first = withContext(Dispatchers.IO) { WidgetReads.small(context) }
        val unavailable = context.getString(R.string.widget_unavailable)
        val battery = context.getString(R.string.widget_label_battery)
        val ram = context.getString(R.string.widget_label_ram)
        val storage = context.getString(R.string.widget_label_storage)
        val tapHint = context.getString(R.string.widget_refresh_description)
        provideContent {
            // Glance keeps this composition alive for a while after an update, and an update then only
            // recomposes what reads the widget's state. So the values are read again whenever the state
            // changes, and WidgetRefresh changes it on every refresh.
            val state = currentState<Preferences>()
            val data by produceState(first, state) { value = withContext(Dispatchers.IO) { WidgetReads.small(context) } }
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
                    // A two-cell width on a Pixel has no room for "part / whole" beside the label: the part stays.
                    fun fit(value: String?) = (value ?: unavailable).let { if (size.width < 210.dp) it.substringBefore(" / ") else it }
                    Meter(ram, fit(data.ram), data.ramFraction.takeIf { bars }, inner)
                    Spacer(GlanceModifier.height(8.dp))
                    Meter(storage, fit(data.storage), data.storageUsedFraction.takeIf { bars }, inner)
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
