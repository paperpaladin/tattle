// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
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
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.paperpaladin.tattle.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The one key kept in each configurable widget's own Glance preferences state. */
internal val WidgetValuesKey = stringPreferencesKey("values")

/** One label and its value text, as the configurable widget lists them. */
private class ValueRow(val label: String, val value: String)

/**
 * Up to four values the user picked, one row each. The choice sits in the widget's own Glance
 * preferences state under [WidgetValuesKey], so two widgets can show different values. A widget
 * that was never configured shows [WidgetLogic.DEFAULT_SELECTION].
 */
internal class ConfigurableWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val stored: String? = try {
            getAppWidgetState<Preferences>(context, id)[WidgetValuesKey]
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val chosen = if (stored == null) WidgetLogic.DEFAULT_SELECTION else WidgetLogic.decode(stored)
        val unavailable = context.getString(R.string.widget_unavailable)
        val rows = withContext(Dispatchers.IO) {
            chosen.map { ValueRow(WidgetReads.label(context, it), WidgetReads.read(context, it) ?: unavailable) }
        }
        val empty = context.getString(R.string.widget_nothing_chosen)
        val tapHint = context.getString(R.string.widget_refresh_description)
        provideContent {
            GlanceTheme {
                Column(
                    modifier = GlanceModifier.fillMaxSize()
                        .appWidgetBackground()
                        .background(GlanceTheme.colors.widgetBackground)
                        .cornerRadius(16.dp)
                        .padding(12.dp)
                        .semantics { contentDescription = tapHint }
                        .clickable(actionRunCallback<WidgetTapCallback>()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (rows.isEmpty()) {
                        Text(empty, style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurface))
                    }
                    rows.forEach { Entry(it) }
                }
            }
        }
    }
}

@Composable
private fun Entry(row: ValueRow) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            row.label,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
            maxLines = 1,
        )
        Text(
            row.value,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface),
            maxLines = 1,
        )
    }
}

class ConfigurableWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ConfigurableWidget()
}
