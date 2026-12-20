// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.background
import androidx.glance.color.ColorProvider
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
import io.github.paperpaladin.tattle.R

/**
 * What both widgets share. Sizes follow the Material 3 type scale, with nothing under 12 sp.
 * Text colours come from Glance's wallpaper-based roles on Android 12 and later. Before that there
 * are none, so they are the app's Material 3 baseline, the same values as res/values/colors_widget.xml
 * and its night variant, which colour the shapes. Glance's provider for a colour resource would let
 * both share one definition, but it is not public API.
 */
internal object WidgetStyle {
    private val dynamic = Build.VERSION.SDK_INT >= 31
    private val onSurface @Composable get() =
        if (dynamic) GlanceTheme.colors.onSurface else ColorProvider(day = Color(0xFF1D1B20), night = Color(0xFFE6E0E9))
    private val onVariant @Composable get() =
        if (dynamic) GlanceTheme.colors.onSurfaceVariant else ColorProvider(day = Color(0xFF49454F), night = Color(0xFFCAC4D0))
    private val onTile @Composable get() =
        if (dynamic) GlanceTheme.colors.onSecondaryContainer else ColorProvider(day = Color(0xFF1D192B), night = Color(0xFFE8DEF8))

    val hero @Composable get() = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Medium, color = onSurface)
    val label @Composable get() = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = onVariant)
    val body @Composable get() = TextStyle(fontSize = 14.sp, color = onVariant)
    val value @Composable get() = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = onSurface)
    val smallValue @Composable get() = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = onSurface)
    val tileLabel @Composable get() = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = onTile)
    val tileValue @Composable get() = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium, color = onTile)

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
