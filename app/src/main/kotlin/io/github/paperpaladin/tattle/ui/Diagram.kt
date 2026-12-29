// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalWindowInfo
import android.view.RoundedCorner
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import java.util.Locale

/** What the drawing takes from this phone: the screen's width over its height, and where the camera cut-out sits (0 to 1 each way). */
/**
 * [cutoutSize] is the cut-out's width and height as shares of the screen's, and [corner] the screen's corner radius as a
 * share of its width, both null when the phone does not say.
 */
internal data class ScreenShape(val aspect: Float, val cutout: Offset?, val cutoutSize: Size? = null, val corner: Float? = null)

/**
 * Pure, so it can be tested: the screen's shape and a cut-out's centre as a share of the screen, both
 * turned back to the way the phone is normally held. [rotation] is Surface.ROTATION_*: 0, 1 (90°),
 * 2 (180°) or 3 (270°), and the sizes and the centre are as reported in that rotation. Zero sizes give a plain phone.
 */
internal fun screenShape(
    widthPx: Int, heightPx: Int, cutoutCentreX: Float?, cutoutCentreY: Float?, rotation: Int = 0,
    cutoutWidthPx: Int? = null, cutoutHeightPx: Int? = null, cornerPx: Int? = null,
): ScreenShape {
    if (widthPx <= 0 || heightPx <= 0) return ScreenShape(0.46f, null)
    val turned = rotation == 1 || rotation == 3
    val w = if (turned) heightPx else widthPx
    val h = if (turned) widthPx else heightPx
    val cutout = if (cutoutCentreX == null || cutoutCentreY == null) null else {
        val (x, y) = when (rotation) {
            1 -> heightPx - cutoutCentreY to cutoutCentreX
            2 -> widthPx - cutoutCentreX to heightPx - cutoutCentreY
            3 -> cutoutCentreY to widthPx - cutoutCentreX
            else -> cutoutCentreX to cutoutCentreY
        }
        Offset((x / w).coerceIn(0f, 1f), (y / h).coerceIn(0f, 1f))
    }
    // Turned sideways, the cut-out's width and height swap too.
    val size = if (cutout == null || cutoutWidthPx == null || cutoutHeightPx == null || cutoutWidthPx <= 0 || cutoutHeightPx <= 0) null else {
        val cw = if (turned) cutoutHeightPx else cutoutWidthPx
        val ch = if (turned) cutoutWidthPx else cutoutHeightPx
        Size((cw.toFloat() / w).coerceAtMost(1f), (ch.toFloat() / h).coerceAtMost(1f))
    }
    return ScreenShape(w.toFloat() / h, cutout, size, cornerPx?.takeIf { it > 0 }?.let { (it.toFloat() / w).coerceAtMost(0.5f) })
}

@Suppress("DEPRECATION") // getRealMetrics is the one call that gives the whole screen on every version from 26.
private fun shapeOf(display: Display?): ScreenShape {
    if (display == null) return screenShape(0, 0, null, null)
    val m = DisplayMetrics().also(display::getRealMetrics)
    val rect = if (Build.VERSION.SDK_INT >= 29) display.cutout?.boundingRects?.firstOrNull() else null
    // The screen's own corner radius, from Android 12. Earlier, and where a phone reports none, the drawing's default stays.
    val corner = if (Build.VERSION.SDK_INT >= 31) display.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius else null
    return screenShape(m.widthPixels, m.heightPixels, rect?.exactCenterX(), rect?.exactCenterY(), display.rotation, rect?.width(), rect?.height(), corner)
}

private class Facts(val display: String, val chip: String, val memory: String, val battery: String, val cameras: Int)

private val NO_FACTS = Facts("", "", "", "", 0)

@Suppress("DEPRECATION")
private fun facts(context: Context, display: Display?): Facts {
    val m = DisplayMetrics().also { display?.getRealMetrics(it) }
    val screen = if (display == null) "" else String.format(Locale.ROOT, "%d × %d\n%.0f Hz", m.widthPixels, m.heightPixels, display.refreshRate)
    val soc = (if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null)?.takeIf { it.isNotBlank() && it != Build.UNKNOWN } ?: Build.HARDWARE
    val ram = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(it) }.totalMem
    val charge = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let {
        val level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level >= 0 && scale > 0) "${level * 100 / scale}%" else null
    }.orEmpty()
    val cameras = try { context.getSystemService(CameraManager::class.java)?.cameraIdList?.size ?: 0 } catch (e: Exception) { 0 }
    return Facts(screen, soc, String.format(Locale.ROOT, "%.1f GiB", ram / 1073741824.0), charge, cameras)
}

/**
 * A drawing of a phone with six parts labelled; a label opens its section. The outline has this
 * screen's proportions and the dot is where the system says the camera cut-out is. The chip and the
 * battery are drawn where there is room: no phone tells an app where its parts are.
 */
@Composable
internal fun PhoneDiagram(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val display = LocalView.current.display
    // Read again when the screen changes size as well as on rotation: unfolding a foldable or resizing a window
    // does not rotate, and the outline and the size label stayed those of the folded screen.
    val window = LocalWindowInfo.current.containerSize
    val shape = remember(display?.rotation, window) { shapeOf(display) }
    // The camera list and memory are binder calls; they are made off the main thread, with blank labels meanwhile.
    val f by produceState(NO_FACTS, display?.rotation, window) {
        value = withContext(Dispatchers.Default) { facts(context, display) }
    }
    val line = MaterialTheme.colorScheme.primary
    val lead = MaterialTheme.colorScheme.outline
    Column(Modifier.padding(bottom = 12.dp)) {
        // Kept left to right in Arabic, Hebrew and other right-to-left languages: the lines are drawn for this
        // order, and a mirrored row put each label at the end of another part's line. Text inside still runs right to left.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        // At least 232 dp, and taller when the labels need it: at a large font size a fixed height cut off the bottom ones.
        BoxWithConstraints {
        // The drawing needs about 132 dp in the middle. On a narrow screen at a large font size that left each label
        // column too little room and broke words mid-way, so then the labels take the whole width without it.
        val drawing = maxWidth >= 260.dp * LocalDensity.current.fontScale
        Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 232.dp).height(IntrinsicSize.Min)) {
            Labels(
                Alignment.End,
                listOf(
                    Triple("display", stringResource(R.string.diagram_display), f.display),
                    Triple("memory", stringResource(R.string.diagram_memory), f.memory),
                    Triple("network", stringResource(R.string.diagram_radios), stringResource(R.string.diagram_radios_sub)),
                ),
                Modifier.weight(1f), onOpen,
            )
            if (drawing) Canvas(Modifier.width(132.dp).fillMaxHeight()) {
                val w = size.width
                val h = size.height
                val ph = h * 0.92f
                // ponytail: a tablet or an opened fold is drawn as an upright phone, narrowed to leave room for the
                // labels' lines. A wide drawing would need its own layout; add one when a tablet user asks.
                // Never an empty range: when the labels make the row tall, 38 % of the height can exceed the room left.
                val room = w - 36.dp.toPx()
                val pw = (ph * shape.aspect).coerceAtMost(room).coerceAtLeast(minOf(ph * 0.38f, room))
                val left = (w - pw) / 2
                val top = (h - ph) / 2
                val thin = Stroke(1.5.dp.toPx())
                // This screen's corner radius when it reports one, at the drawing's scale.
                val corner = shape.corner?.let { (it * pw).coerceIn(4.dp.toPx(), pw / 3) } ?: 14.dp.toPx()
                drawRoundRect(line, Offset(left, top), Size(pw, ph), CornerRadius(corner), style = Stroke(2.dp.toPx()))
                // The cut-out in its own proportions, enlarged where it would be too small to see: a hole stays round,
                // a notch stays wide. Without a size, a dot where it is.
                val cut = shape.cutoutSize?.let { s ->
                    val ratio = (s.width * pw) / (s.height * ph).coerceAtLeast(0.001f)
                    val hgt = (s.height * ph).coerceIn(7.dp.toPx(), ph * 0.08f)
                    Size((hgt * ratio).coerceIn(hgt * 0.6f, pw * 0.7f), hgt)
                } ?: Size(7.dp.toPx(), 7.dp.toPx())
                // A notch reaches the screen's top edge: it hangs from the outline, rounded only below. A hole floats.
                val notch = shape.cutoutSize != null && shape.cutout != null && shape.cutout.y - shape.cutoutSize.height / 2 < 0.004f
                val cx = (left + pw * (shape.cutout?.x ?: 0.5f)).coerceIn(left + cut.width / 2 + 3.dp.toPx(), left + pw - cut.width / 2 - 3.dp.toPx())
                val dot = if (notch) Offset(cx, top + cut.height / 2) else Offset(cx, (top + ph * (shape.cutout?.y ?: 0f)).coerceAtLeast(top + cut.height / 2 + 5.dp.toPx()))
                if (notch) {
                    val r = CornerRadius(cut.height / 2)
                    drawPath(
                        Path().apply {
                            addRoundRect(RoundRect(Rect(Offset(dot.x - cut.width / 2, top), cut), CornerRadius.Zero, CornerRadius.Zero, r, r))
                        },
                        line,
                    )
                } else {
                    drawRoundRect(line, Offset(dot.x - cut.width / 2, dot.y - cut.height / 2), cut, CornerRadius(cut.height / 2))
                }
                val chip = Size(pw * 0.6f, pw * 0.4f)
                drawRoundRect(line, Offset((w - chip.width) / 2, (h - chip.height) / 2), chip, CornerRadius(4.dp.toPx()), style = thin)
                val cell = Size(pw * 0.5f, ph * 0.14f)
                drawRoundRect(
                    line, Offset((w - cell.width) / 2, h * 5 / 6 - cell.height / 2), cell, CornerRadius(4.dp.toPx()),
                    style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                )
                fun lead(from: Offset, to: Offset) = drawLine(lead, from, to, 1.dp.toPx())
                // The labels sit at a sixth, a half and five sixths of the height, on each side.
                lead(Offset(dot.x, dot.y + cut.height / 2), Offset(dot.x, h / 6)); lead(Offset(dot.x, h / 6), Offset(w, h / 6))
                lead(Offset((w + chip.width) / 2, h / 2), Offset(w, h / 2))
                lead(Offset((w + cell.width) / 2, h * 5 / 6), Offset(w, h * 5 / 6))
                lead(Offset(left, h / 6), Offset(0f, h / 6))
                lead(Offset((w - chip.width) / 2, h / 2), Offset(0f, h / 2))
                lead(Offset(left, h * 5 / 6), Offset(0f, h * 5 / 6))
            }
            Labels(
                Alignment.Start,
                listOf(
                    Triple("camera", stringResource(R.string.diagram_camera), if (f.cameras > 0) pluralStringResource(R.plurals.diagram_cameras, f.cameras, f.cameras) else ""),
                    Triple("cpu", stringResource(R.string.diagram_chip), f.chip),
                    Triple("battery", stringResource(R.string.diagram_battery), f.battery),
                ),
                Modifier.weight(1f), onOpen,
            )
        }
        if (drawing) Text(
            stringResource(R.string.diagram_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        }
        }
        }
    }
}

@Composable
private fun Labels(side: Alignment.Horizontal, items: List<Triple<String, String, String>>, modifier: Modifier, onOpen: (String) -> Unit) {
    Column(modifier.fillMaxHeight(), verticalArrangement = Arrangement.SpaceAround, horizontalAlignment = side) {
        items.forEach { (id, title, sub) ->
            Column(
                Modifier.clip(RoundedCornerShape(12.dp)).clickable { onOpen(id) }.padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalAlignment = side,
            ) {
                Text(title, style = MaterialTheme.typography.labelLarge)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = if (side == Alignment.End) TextAlign.End else TextAlign.Start,
                )
            }
        }
    }
}
