// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.paperpaladin.tattle.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Battery level and state, RAM used of total, storage free of total. The theme is Glance's own
 * Material 3 one: wallpaper colours on Android 12 and later, the baseline palette before that.
 * Values are read when the widget updates and not held.
 */
internal class SmallWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = withContext(Dispatchers.IO) { WidgetReads.small(context) }
        val unavailable = context.getString(R.string.widget_unavailable)
        val labels = Triple(
            context.getString(R.string.widget_label_battery),
            context.getString(R.string.widget_label_ram),
            context.getString(R.string.widget_label_storage),
        )
        val tapHint = context.getString(R.string.widget_refresh_description)
        provideContent {
            GlanceTheme {
                Column(
                    modifier = GlanceModifier.fillMaxSize()
                        .appWidgetBackground()
                        .background(GlanceTheme.colors.widgetBackground)
                        .cornerRadius(16.dp)
                        .padding(10.dp)
                        .semantics { contentDescription = tapHint }
                        .clickable(actionRunCallback<WidgetTapCallback>()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        data.battery ?: unavailable,
                        style = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface),
                        maxLines = 1,
                    )
                    Text(
                        "${labels.first}, ${data.state}",
                        style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant),
                        maxLines = 1,
                    )
                    Spacer(GlanceModifier.height(6.dp))
                    Line(labels.second, data.ram ?: unavailable)
                    Spacer(GlanceModifier.height(4.dp))
                    Line(labels.third, data.storage ?: unavailable)
                }
            }
        }
    }
}

/** A small caption with its value under it. */
@Composable
private fun Line(caption: String, value: String) {
    Text(caption, style = TextStyle(fontSize = 10.sp, color = GlanceTheme.colors.onSurfaceVariant), maxLines = 1)
    Text(value, style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurface), maxLines = 1)
}

class SmallWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SmallWidget()
}
