// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.paperpaladin.tattle.R

/**
 * What both widgets share. The colours are resources, not GlanceTheme, so one set of names gives the
 * wallpaper colours on Android 12 and later and the app's Material 3 baseline before that, in light
 * and dark, and the picker preview can use the same names. Sizes follow the Material 3 type scale,
 * with nothing under 12 sp.
 */
internal object WidgetStyle {
    private val onSurface = ColorProvider(R.color.widget_on_surface)
    private val onVariant = ColorProvider(R.color.widget_on_surface_variant)
    private val onTile = ColorProvider(R.color.widget_on_tile)

    val hero = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Medium, color = onSurface)
    val label = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = onVariant)
    val body = TextStyle(fontSize = 14.sp, color = onVariant)
    val value = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = onSurface)
    val smallValue = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = onSurface)
    val tileLabel = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = onTile)
    val tileValue = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = onTile)

    /** Material's widget padding. A widget squeezed to its smallest size keeps more room for content. */
    fun padding(height: Dp): Dp = if (height < 140.dp) 12.dp else 16.dp
}

/**
 * The widget's container: a rounded shape in the surface colour. It is a drawable, because Glance's
 * cornerRadius does nothing before Android 12, which left the widget square there. Tapping refreshes.
 */
@Composable
internal fun WidgetSurface(tapHint: String, padding: Dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = GlanceModifier.fillMaxSize()
            .appWidgetBackground()
            .background(ImageProvider(R.drawable.widget_surface))
            .padding(padding)
            .semantics { contentDescription = tapHint }
            .clickable(actionRunCallback<WidgetTapCallback>()),
        content = content,
    )
}

/**
 * A progress bar drawn from two shapes, so it has the widget's colours on every Android version.
 * Glance cannot size a child as a share of its parent, so the filled part is worked out from the
 * width the launcher reports. The track fills the real width. Seen on One UI with Android 10: the
 * launcher reports about 6 % less than it gives, so the fill reads that much short there. From
 * Android 12 the reported size is the real one.
 */
@Composable
internal fun WidgetBar(fraction: Float, width: Dp, height: Dp = 6.dp) {
    Box(GlanceModifier.fillMaxWidth().height(height).background(ImageProvider(R.drawable.widget_bar_track))) {
        // Never narrower than it is tall, so a small value still shows as a rounded dot.
        val filled = (width * fraction.coerceIn(0f, 1f)).coerceAtLeast(height)
        if (fraction > 0f) Box(GlanceModifier.width(filled).height(height).background(ImageProvider(R.drawable.widget_bar_fill))) {}
    }
}
