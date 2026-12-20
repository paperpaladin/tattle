// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R

/** The live and highest count of fingers down at once. Pass is the user's call; the highest count goes in the note. */
@Composable
internal fun MultiTouchTest(finish: Finish) {
    var current by remember { mutableIntStateOf(0) }
    var highest by remember { mutableIntStateOf(0) }
    var points by remember { mutableStateOf(emptyList<Offset>()) }
    val resources = LocalResources.current
    val dot = MaterialTheme.colorScheme.primary
    TestFrame(
        stringResource(R.string.hwtest_touch_multi_help),
        finish,
        note = { resources.getQuantityString(R.plurals.hwtest_touch_points, highest, highest) },
        scroll = false,
    ) {
        Text(stringResource(R.string.hwtest_touch_multi_readout, current, highest), style = MaterialTheme.typography.titleMedium)
        Canvas(
            Modifier.weight(1f).fillMaxSize().border(1.dp, MaterialTheme.colorScheme.outline).pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        // The initial pass sees every pointer before anything else can take it.
                        val down = awaitPointerEvent(PointerEventPass.Initial).changes.filter { it.pressed }
                        current = down.size
                        if (current > highest) highest = current
                        points = down.map { it.position }
                    }
                }
            },
        ) {
            points.forEach { drawCircle(dot, radius = 36.dp.toPx(), center = it) }
        }
    }
}

private const val GRID_COLUMNS = 6
private const val GRID_ROWS = 9

/** Drag over the grid until every cell is filled. Passes by itself when the last one is. */
@Composable
internal fun GridTest(finish: Finish) {
    var touched by remember { mutableStateOf(emptySet<Int>()) }
    val total = GRID_COLUMNS * GRID_ROWS
    val fill = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outlineVariant
    val resources = LocalResources.current
    LaunchedEffect(touched.size) {
        if (touched.size == total) finish(TestResult.PASS, resources.getString(R.string.hwtest_touch_grid_note, total))
    }
    TestFrame(
        stringResource(R.string.hwtest_touch_grid_help, total),
        finish,
        note = { resources.getString(R.string.hwtest_touch_grid_partial, touched.size, total) },
        passEnabled = false,
        scroll = false,
    ) {
        Text(stringResource(R.string.hwtest_touch_grid_readout, touched.size, total), style = MaterialTheme.typography.titleMedium)
        Canvas(
            Modifier.weight(1f).fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        for (change in event.changes) {
                            if (!change.pressed) continue
                            val col = (change.position.x / size.width * GRID_COLUMNS).toInt()
                            val row = (change.position.y / size.height * GRID_ROWS).toInt()
                            if (col in 0 until GRID_COLUMNS && row in 0 until GRID_ROWS) touched = touched + (row * GRID_COLUMNS + col)
                        }
                    }
                }
            },
        ) {
            val w = size.width / GRID_COLUMNS
            val h = size.height / GRID_ROWS
            for (i in 0 until total) {
                val topLeft = Offset(i % GRID_COLUMNS * w, i / GRID_COLUMNS * h)
                if (i in touched) drawRect(fill, topLeft, Size(w, h))
                drawRect(line, topLeft, Size(w, h), style = Stroke(1f))
            }
        }
    }
}

/** Eight targets: four corners and four edge midpoints, right at the edge of the screen. Each must be tapped. */
@Composable
internal fun EdgesTest(finish: Finish) {
    var hit by remember { mutableStateOf(emptySet<Alignment>()) }
    val spots = listOf(
        Alignment.TopStart, Alignment.TopCenter, Alignment.TopEnd,
        Alignment.CenterStart, Alignment.CenterEnd,
        Alignment.BottomStart, Alignment.BottomCenter, Alignment.BottomEnd,
    )
    val resources = LocalResources.current
    LaunchedEffect(hit.size) {
        if (hit.size == spots.size) finish(TestResult.PASS, resources.getString(R.string.hwtest_touch_edges_note, spots.size, spots.size))
    }
    FullScreenPanel(finish, verdict = false, onTap = {}) {
        for (spot in spots) {
            val done = spot in hit
            Box(
                Modifier.align(spot).size(64.dp)
                    .background(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .pointerInput(spot) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                if (e.changes.any { it.pressed }) hit = hit + spot
                            }
                        }
                    },
            )
        }
        Surface(Modifier.align(Alignment.Center).padding(24.dp), shape = MaterialTheme.shapes.medium) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.hwtest_touch_edges_help, hit.size, spots.size), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { finish(TestResult.FAIL, resources.getString(R.string.hwtest_touch_edges_note, hit.size, spots.size)) }) {
                    Text(stringResource(R.string.hwtest_fail))
                }
                TextButton(onClick = { finish(TestResult.SKIP, null) }) { Text(stringResource(R.string.hwtest_skip)) }
            }
        }
    }
}
