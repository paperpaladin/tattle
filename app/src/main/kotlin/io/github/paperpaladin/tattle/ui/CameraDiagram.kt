// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.cameraActiveSizeMm
import io.github.paperpaladin.tattle.providers.cameraEquivalentFocal35
import io.github.paperpaladin.tattle.providers.cameraFieldOfView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * One camera as the phone reports it: its id, which way it faces, its horizontal field of view in degrees at its
 * shortest focal length, and the 35mm equivalents of its shortest and longest focal lengths (the same unless the
 * camera reports optical zoom).
 */
internal data class LensFan(val id: String, val back: Boolean, val degrees: Double, val equivalentMm: Double?, val longestMm: Double? = equivalentMm)

/**
 * Pure, for tests: the cameras of one side, widest first. Every reported camera is kept, even two with the same
 * angle: the drawing shows what the phone reports, and hiding one would make it disagree with the rows below.
 */
internal fun lensFans(lenses: List<LensFan>, back: Boolean): List<LensFan> =
    lenses.filter { it.back == back }.sortedWith(compareByDescending<LensFan> { it.degrees }.thenBy { it.id })

/** Pure, for tests: "13 mm", or "24-70 mm" for a camera with optical zoom, or null with no equivalent. */
internal fun lensFanMm(fan: LensFan): String? {
    val short = fan.equivalentMm?.roundToInt() ?: return null
    val long = fan.longestMm?.roundToInt() ?: short
    return if (long > short) "$short-$long mm" else "$short mm"
}

/**
 * Each camera the phone reports, once. A logical camera made of physical ones (on Pixels, for one) is replaced by the
 * physical cameras it lists, since those are the sensors; their ids are the ones the rows below show.
 */
private fun readLenses(context: Context): List<LensFan> {
    val manager = context.getSystemService(CameraManager::class.java) ?: return emptyList()
    val ids = runCatching { manager.cameraIdList.toList() }.getOrDefault(emptyList())
    val all = ids.flatMap { id ->
        val physical = if (Build.VERSION.SDK_INT >= 28) runCatching { manager.getCameraCharacteristics(id).physicalCameraIds.toList() }.getOrDefault(emptyList()) else emptyList()
        physical.ifEmpty { listOf(id) }
    }.distinct()
    return all.mapNotNull { id ->
        runCatching {
            val c = manager.getCameraCharacteristics(id)
            val facing = c.get(CameraCharacteristics.LENS_FACING)
            if (facing != CameraCharacteristics.LENS_FACING_BACK && facing != CameraCharacteristics.LENS_FACING_FRONT) return@runCatching null
            val physical = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return@runCatching null
            val pixels = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE) ?: return@runCatching null
            val active = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return@runCatching null
            val focals = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.takeIf { it.isNotEmpty() } ?: return@runCatching null
            val focal = focals.min()
            val size = cameraActiveSizeMm(physical.width, physical.height, pixels.width, pixels.height, active.width(), active.height())
                ?: return@runCatching null
            // The sensor's long side, so a fan is the field of view across a landscape photo.
            val degrees = cameraFieldOfView(focal, maxOf(size.first, size.second)) ?: return@runCatching null
            LensFan(
                id, facing == CameraCharacteristics.LENS_FACING_BACK, degrees,
                cameraEquivalentFocal35(focal, size.first, size.second), cameraEquivalentFocal35(focals.max(), size.first, size.second),
            )
        }.getOrNull()
    }
}

/**
 * Each lens's field of view seen from above, as a fan from the phone: wide lenses spread, zoom lenses narrow. The
 * angles are worked out from each lens's focal length and sensor size, as in the Field of view row. Nothing is drawn
 * when no camera reports them.
 */
@Composable
internal fun CameraFanDiagram() {
    val context = LocalContext.current
    val lenses by produceState<List<LensFan>?>(null) { value = withContext(Dispatchers.IO) { runCatching { readLenses(context) }.getOrNull() } }
    val all = lenses ?: return
    val sides = listOf(true, false).map { it to lensFans(all, it) }.filter { it.second.isNotEmpty() }
    if (sides.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        sides.forEach { (back, fans) -> FanSide(back, fans) }
        Text(
            stringResource(R.string.cam_diagram_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun FanSide(back: Boolean, fans: List<LensFan>) {
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val tagStyle = MaterialTheme.typography.labelMedium.copy(color = scheme.onSurface)
    val camera = stringResource(R.string.cam_diagram_camera)
    val lines = fans.map { f -> listOfNotNull(String.format(camera, f.id), "${f.degrees.roundToInt()}°", lensFanMm(f)).joinToString(" · ") }
    val title = stringResource(if (back) R.string.cam_diagram_back else R.string.cam_diagram_front)
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
    Canvas(Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = "$title: ${lines.joinToString(", ")}" }) {
        val apex = Offset(size.width / 2, size.height - 4.dp.toPx())
        val r = size.height - 12.dp.toPx()
        val placed = mutableListOf<Rect>()
        fans.forEach { f ->
            val sweep = f.degrees.toFloat().coerceAtMost(178f)
            val start = -90f - sweep / 2
            val topLeft = Offset(apex.x - r, apex.y - r)
            drawArc(scheme.primary.copy(alpha = 0.10f), start, sweep, true, topLeft, Size(r * 2, r * 2))
            drawArc(scheme.primary, start, sweep, true, topLeft, Size(r * 2, r * 2), style = Stroke(1.5.dp.toPx()))
            // Only the id sits at the fan's right edge, short enough to stay clear of the other fans; the list under
            // the drawing gives each id's figures. Two cameras with the same angle share an edge, so a tag that would
            // cover one already drawn moves right.
            val edge = Math.toRadians((start + sweep).toDouble())
            val text = measurer.measure(f.id, tagStyle)
            var x = apex.x + (r * cos(edge)).toFloat() + 4.dp.toPx()
            val y = (apex.y + (r * sin(edge)).toFloat() - text.size.height).coerceIn(0f, size.height - text.size.height)
            fun box() = Rect(x, y, x + text.size.width, y + text.size.height)
            while (placed.any { it.overlaps(box()) }) x += text.size.width + 4.dp.toPx()
            placed += box()
            drawText(text, topLeft = Offset(x.coerceAtMost(size.width - text.size.width), y))
        }
        drawCircle(scheme.primary, 3.dp.toPx(), apex)
    }
    lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
}
