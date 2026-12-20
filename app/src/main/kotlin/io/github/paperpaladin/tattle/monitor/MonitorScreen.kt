// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.CpuLogic
import io.github.paperpaladin.tattle.providers.MemoryLogic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private val WINDOWS = listOf(60, 120, 300)

/** The window being drawn and the colours the graphs use, derived from the theme. */
private class View(val samples: List<Sample>, val window: Int, val colors: List<Color>) {
    /** [n] colours stepping from the first theme colour to the second, for a graph with many lines. */
    fun ramp(n: Int): List<Color> =
        if (n <= 1) colors.take(1) else List(n) { lerp(colors[0], colors[1], it / (n - 1f)) }
}

/**
 * The live monitors: one graph per metric over a rolling window, then the task panel. It starts the
 * sampling service when it enters the composition and releases it when it leaves, so the caller
 * does nothing. It scrolls itself and wants a bounded height.
 */
@Composable
fun MonitorScreen() {
    val context = LocalContext.current
    DisposableEffect(Unit) {
        MonitorState.acquire(context)
        onDispose { MonitorState.release(context) }
    }
    val all by MonitorState.samples.collectAsState()
    val refusal by MonitorState.refusal.collectAsState()
    val stopped by MonitorState.stoppedByUser.collectAsState()
    var window by rememberSaveable { mutableIntStateOf(WINDOWS[0]) }

    // Android refused the foreground service: sample here instead, for as long as the screen is shown.
    LaunchedEffect(refusal != null) {
        if (refusal == null) return@LaunchedEffect
        val sampler = Sampler(context)
        while (true) {
            val sample = try {
                withContext(Dispatchers.Default) { sampler.sample() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (sample != null) MonitorState.push(sample)
            delay(1000)
        }
    }

    val scheme = MaterialTheme.colorScheme
    val view = View(all.takeLast(window), window, listOf(scheme.primary, scheme.tertiary, scheme.secondary, scheme.error))

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.monitor_title), style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.monitor_window), style = MaterialTheme.typography.labelLarge)
                    for (seconds in WINDOWS) {
                        TextButton(onClick = { window = seconds }) {
                            Text(
                                stringResource(R.string.monitor_seconds, seconds),
                                fontWeight = if (seconds == window) FontWeight.Bold else FontWeight.Normal,
                                color = if (seconds == window) scheme.primary else scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                refusal?.let { Text(stringResource(R.string.monitor_refused, it), style = MaterialTheme.typography.bodySmall, color = scheme.error) }
                if (stopped && refusal == null) {
                    Text(stringResource(R.string.monitor_stopped), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { MonitorState.restart(context) }) { Text(stringResource(R.string.monitor_start)) }
                }
            }
        }
        cpuGroup(view)
        memoryGroup(view)
    }
}

private fun List<Sample>.line(read: (Sample) -> Number?): List<Float?> = map { read(it)?.toFloat() }

private fun number(value: Float, unit: String, decimals: Int = 1): String = String.format(Locale.ROOT, "%.${decimals}f %s", value, unit)

/**
 * One metric: title, current value, a graph, and the window's minimum and maximum. When no series
 * has a value, the reason from the newest sample is shown in place of the graph.
 */
@Composable
private fun Metric(
    title: String,
    view: View,
    key: String,
    series: List<List<Float?>>,
    format: (Float) -> String,
    current: String? = null,
    fromZero: Boolean = true,
    fixedRange: ClosedFloatingPointRange<Float>? = null,
    colors: List<Color> = view.colors,
    thin: Boolean = false,
) {
    val values = series.flatten()
    val range = fixedRange ?: MonitorLogic.axisRange(values, fromZero)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        if (range == null) {
            Text(
                view.samples.lastOrNull()?.reasons?.get(key) ?: stringResource(R.string.monitor_reason_no_reading),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val now = current ?: series.firstOrNull()?.lastOrNull { it != null }?.let(format).orEmpty()
            Text(now, style = MaterialTheme.typography.titleMedium)
            LineGraph(
                series, range, view.window, "$title, $now", colors,
                strokeWidth = if (thin) 1.dp else 1.5.dp,
            )
            Text(
                stringResource(R.string.monitor_min_max, format(values.filterNotNull().min()), format(values.filterNotNull().max()), view.window),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    HorizontalDivider()
}

private fun LazyListScope.cpuGroup(view: View) {
    item {
        val last = view.samples.lastOrNull()
        val cores = last?.coreKhz?.size ?: 0
        // Each core against its own maximum, so a little core at its top speed reads the same as a big one.
        val perCore = List(cores) { i ->
            val seen = view.samples.maxOfOrNull { it.coreKhz.getOrNull(i) ?: 0L }
            view.samples.line { s -> MonitorLogic.fractionOf(s.coreKhz.getOrNull(i), s.coreMaxKhz.getOrNull(i) ?: seen) }
        }
        val readable = last?.coreKhz?.count { it != null } ?: 0
        val fastest = last?.coreKhz?.filterNotNull()?.maxOrNull()
        Metric(
            stringResource(R.string.monitor_cpu_freq), view, SampleKey.CORES, perCore,
            format = { number(it * 100, "% of max", 0) },
            current = fastest?.let { stringResource(R.string.monitor_cpu_freq_now, CpuLogic.mhz(it), readable, cores) },
            fixedRange = 0f..1.05f, colors = view.ramp(cores), thin = true,
        )
    }
    item {
        Metric(
            stringResource(R.string.monitor_cpu_self), view, SampleKey.SELF_LOAD,
            listOf(view.samples.line { it.selfLoad?.times(100) }), { number(it, "% of one core") },
        )
    }
    item {
        Metric(
            stringResource(R.string.monitor_cpu_system), view, SampleKey.SYSTEM_LOAD,
            listOf(view.samples.line { it.systemLoad?.times(100) }), { number(it, "%") },
        )
    }
}

private fun LazyListScope.memoryGroup(view: View) {
    item {
        val last = view.samples.lastOrNull()
        val total = last?.ramTotal
        Metric(
            stringResource(R.string.monitor_ram), view, SampleKey.RAM,
            listOf(view.samples.line { it.ramUsed }), { MemoryLogic.humanBytes(it.toLong()) },
            current = if (total != null && last.ramUsed != null && last.ramAvailable != null) {
                stringResource(
                    R.string.monitor_ram_now, MemoryLogic.humanBytes(last.ramUsed), MemoryLogic.humanBytes(total),
                    MemoryLogic.humanBytes(last.ramAvailable),
                )
            } else null,
            fixedRange = total?.let { 0f..it.toFloat() },
        )
    }
    item {
        val total = view.samples.lastOrNull()?.swapTotal
        // A device with no swap has nothing to draw; the reason says so.
        val used = if (total == null || total == 0L) view.samples.line { null } else view.samples.line { it.swapUsed }
        Metric(
            stringResource(R.string.monitor_swap), view, SampleKey.SWAP, listOf(used), { MemoryLogic.humanBytes(it.toLong()) },
            current = total?.takeIf { it > 0 }?.let { stringResource(R.string.monitor_swap_now, MemoryLogic.humanBytes(it)) },
            fixedRange = total?.takeIf { it > 0 }?.let { 0f..it.toFloat() },
        )
    }
}
