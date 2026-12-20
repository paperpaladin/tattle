// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A line graph of one or more series over a fixed-width window. The newest value is at the right
 * edge; a series shorter than [window] starts part-way in, and a null leaves a gap. [label] is the
 * accessibility description (metric name and current value).
 */
@Composable
internal fun LineGraph(
    series: List<List<Float?>>,
    range: ClosedFloatingPointRange<Float>,
    window: Int,
    label: String,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.5.dp,
    height: Dp = 72.dp,
) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics { contentDescription = label },
    ) {
        // Top and bottom edges, so an empty stretch still shows where the axis is.
        drawLine(grid, Offset(0f, 0f), Offset(size.width, 0f), 1f)
        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1f)
        val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
        val step = size.width / (window - 1).coerceAtLeast(1)
        series.forEachIndexed { s, values ->
            val path = Path()
            var pen = false
            val offset = window - values.size
            values.forEachIndexed { i, v ->
                if (v == null || v.isNaN()) {
                    pen = false
                } else {
                    val x = (offset + i) * step
                    val y = size.height * (1f - ((v - range.start) / span).coerceIn(0f, 1f))
                    if (pen) path.lineTo(x, y) else path.moveTo(x, y)
                    pen = true
                }
            }
            drawPath(path, colors[s % colors.size], style = Stroke(width = strokeWidth.toPx()))
        }
    }
}
