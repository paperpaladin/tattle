// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import io.github.paperpaladin.tattle.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The one key kept in each configurable widget's own Glance preferences state. */
internal val WidgetValuesKey = stringPreferencesKey("values")

/** One label and its value text, as the configurable widget lists them. */
private class ValueRow(val label: String, val value: String)

/**
 * Up to four values the user picked, as tiles where they fit and as a list where they do not. The choice sits in the widget's own Glance
 * preferences state under [WidgetValuesKey], so two widgets can show different values. A widget
 * that was never configured shows [WidgetLogic.DEFAULT_SELECTION].
 */
internal class ConfigurableWidget : GlanceAppWidget() {
    // Exact, so the layout can be chosen for the space there is: tonal tiles two across, or a plain list.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val unavailable = context.getString(R.string.widget_unavailable)
        suspend fun rows(state: Preferences?): List<ValueRow> {
            val stored = state?.get(WidgetValuesKey)
            val chosen = if (stored == null) WidgetLogic.DEFAULT_SELECTION else WidgetLogic.decode(stored)
            return withContext(Dispatchers.IO) {
                chosen.map { ValueRow(WidgetReads.label(context, it), WidgetReads.read(context, it) ?: unavailable) }
            }
        }
        val first = rows(
            try {
                getAppWidgetState<Preferences>(context, id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            },
        )
        val empty = context.getString(R.string.widget_nothing_chosen)
        val tapHint = context.getString(R.string.widget_refresh_description)
        provideContent {
            // Read through the state, so a saved choice or a refresh redraws a composition Glance has kept alive.
            val state = currentState<Preferences>()
            val rows by produceState(first, state) { value = rows(state) }
            val size = LocalSize.current
            val padding = WidgetStyle.padding(size.height)
            WidgetSurface(tapHint, padding) {
                if (rows.isNotEmpty() && WidgetLogic.tilesFit(rows.size, size.width.value, size.height.value - padding.value * 2)) {
                    // Each row of tiles takes an equal share of the height, so the tiles fill the widget.
                    rows.chunked(2).forEachIndexed { index, pair ->
                        if (index > 0) Spacer(GlanceModifier.height(TILE_GAP.dp))
                        Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                            Tile(pair[0], GlanceModifier.defaultWeight().fillMaxHeight(), wide = pair.size == 1)
                            // The last tile of an odd count takes the whole row.
                            if (pair.size > 1) {
                                Spacer(GlanceModifier.width(TILE_GAP.dp))
                                Tile(pair[1], GlanceModifier.defaultWeight().fillMaxHeight())
                            }
                        }
                    }
                } else {
                    // Glance columns have no vertical arrangement here, so two weighted spacers centre the list.
                    Spacer(GlanceModifier.defaultWeight())
                    if (rows.isEmpty()) Text(empty, style = WidgetStyle.body)
                    rows.forEach { Entry(it, if (size.height < 140.dp) 2.dp else 4.dp) }
                    Spacer(GlanceModifier.defaultWeight())
                }
            }
        }
    }
}

private const val TILE_GAP = 8

/**
 * A tonal tile: the label over the value. A half-width tile has no room for a "part / whole" value,
 * so it shows the part, and the label says what it is. A tile with a row to itself shows both.
 */
@Composable
private fun Tile(row: ValueRow, modifier: GlanceModifier, wide: Boolean = false) {
    Column(
        modifier = modifier.background(ImageProvider(R.drawable.widget_tile)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(row.label, style = WidgetStyle.tileLabel, maxLines = 1)
        Text(if (wide) row.value else row.value.substringBefore(" / "), style = WidgetStyle.tileValue, maxLines = 1)
    }
}

/** A list row for when there is no room for tiles: the label, and the value at the far end. */
@Composable
private fun Entry(row: ValueRow, gap: Dp) {
    Row(modifier = GlanceModifier.fillMaxWidth().padding(vertical = gap), verticalAlignment = Alignment.CenterVertically) {
        Text(row.label, modifier = GlanceModifier.defaultWeight(), style = WidgetStyle.body, maxLines = 1)
        Text(row.value, style = WidgetStyle.value, maxLines = 1)
    }
}

class ConfigurableWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ConfigurableWidget()
}
