// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

import androidx.compose.ui.semantics.heading
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import android.app.NotificationManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import io.github.paperpaladin.tattle.providers.BatteryLogic
import io.github.paperpaladin.tattle.providers.CpuLogic
import io.github.paperpaladin.tattle.providers.MemoryLogic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.roundToInt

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
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Held while the screen is shown. When the app goes to the background it is kept only if the ongoing
    // notification, with its Stop action, can be seen: on Android 13 and later without the notification
    // permission, or with this app's notifications off, sampling would carry on with no sign of it.
    DisposableEffect(lifecycle) {
        var held = false
        fun hold(on: Boolean) {
            if (on == held) return
            held = on
            if (on) MonitorState.acquire(context) else MonitorState.release(context)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> hold(true)
                Lifecycle.Event.ON_STOP -> if (!context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) hold(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            hold(false)
        }
    }
    val all by MonitorState.samples.collectAsState()
    val refusal by MonitorState.refusal.collectAsState()
    val stopped by MonitorState.stoppedByUser.collectAsState()
    var window by rememberSaveable { mutableIntStateOf(WINDOWS[0]) }

    // Android refused the foreground service: sample here instead, for as long as the screen is shown.
    LaunchedEffect(refusal != null) {
        if (refusal == null) return@LaunchedEffect
        val sampler = Sampler(context)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) {
            val sample = try {
                withContext(Dispatchers.Default) { sampler.sample() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (sample != null) MonitorState.push(sample)
            delay(1000)
        } }
    }

    val scheme = MaterialTheme.colorScheme
    val view = View(all.takeLast(window), window, listOf(scheme.primary, scheme.tertiary, scheme.secondary, scheme.error))

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                FlowRow(verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.monitor_window), style = MaterialTheme.typography.labelLarge)
                    for (seconds in WINDOWS) {
                        // Bold and colour show the chosen window; selected says so to a screen reader.
                        TextButton(onClick = { window = seconds }, modifier = Modifier.semantics { selected = seconds == window }) {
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
        batteryGroup(view)
        thermalGroup(view)
        networkGroup(view)
        deviceGroup(view)
        item { TasksPanel() }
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
    legend: List<String> = emptyList(),
) {
    val values = series.flatten()
    // No reading at all means unavailable, even for a graph with a fixed range.
    val present = values.filterNotNull()
    val range = if (present.isEmpty()) null else fixedRange ?: MonitorLogic.axisRange(values, fromZero)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge)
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
            if (legend.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    legend.forEachIndexed { i, name -> Text(name, style = MaterialTheme.typography.bodySmall, color = colors[i % colors.size]) }
                }
            }
            Text(
                stringResource(R.string.monitor_min_max, format(present.min()), format(present.max()), view.window),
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
            current = total?.takeIf { it > 0 }?.let { size ->
                view.samples.lastOrNull()?.swapUsed?.let { stringResource(R.string.monitor_swap_now, MemoryLogic.humanBytes(it), MemoryLogic.humanBytes(size)) }
            },
            fixedRange = total?.takeIf { it > 0 }?.let { 0f..it.toFloat() },
        )
    }
}

private fun LazyListScope.batteryGroup(view: View) {
    item {
        val last = view.samples.lastOrNull()
        val state = when (last?.charging) {
            true -> stringResource(R.string.monitor_charging)
            false -> stringResource(R.string.monitor_discharging)
            null -> stringResource(R.string.monitor_charge_unknown)
        }
        val percent = last?.batteryPercent?.let { number(it.toFloat(), "%", 0) } ?: "?"
        Metric(
            stringResource(R.string.monitor_power), view, SampleKey.POWER, listOf(view.samples.line { it.powerW }),
            { number(it, "W", 2) }, fromZero = false,
            current = last?.powerW?.let { stringResource(R.string.monitor_power_now, number(it.toFloat(), "W", 2), percent, state) },
        )
    }
    item {
        val raw = view.samples.lastOrNull()?.currentRaw
        Metric(
            stringResource(R.string.monitor_current), view, SampleKey.CURRENT, listOf(view.samples.line { it.currentMa }),
            { number(it, "mA", 0) }, fromZero = false,
            current = view.samples.lastOrNull()?.currentMa?.let {
                stringResource(R.string.monitor_current_now, number(it.toFloat(), "mA", 0), raw ?: 0)
            },
        )
    }
    item {
        Metric(
            stringResource(R.string.monitor_voltage), view, SampleKey.VOLTAGE, listOf(view.samples.line { it.voltageMv?.div(1000f) }),
            { number(it, "V", 3) }, fromZero = false,
        )
    }
    item {
        Metric(
            stringResource(R.string.monitor_battery_temp), view, SampleKey.BATTERY_TEMP, listOf(view.samples.line { it.batteryC }),
            { number(it, "°C") }, fromZero = false,
        )
    }
}

private fun LazyListScope.thermalGroup(view: View) {
    item {
        val last = view.samples.lastOrNull()
        // ponytail: zones are matched across samples by name, so two zones with one name draw as one line.
        val names = last?.zones?.map { it.name }?.distinct().orEmpty()
        val hottest = last?.zones?.maxByOrNull { it.celsius }
        Metric(
            stringResource(R.string.monitor_zones), view, SampleKey.ZONES,
            names.map { name -> view.samples.line { s -> s.zones.firstOrNull { it.name == name }?.celsius } },
            { number(it, "°C") }, fromZero = false, colors = view.ramp(names.size), thin = true,
            current = hottest?.let { stringResource(R.string.monitor_zones_now, it.name, number(it.celsius.toFloat(), "°C"), last.zones.size) },
        )
    }
    item {
        Metric(
            stringResource(R.string.monitor_thermal_status), view, SampleKey.THERMAL_STATUS,
            listOf(view.samples.line { it.thermalStatus }), { BatteryLogic.thermalStatusName(it.roundToInt()) },
            fixedRange = 0f..6f,
        )
    }
    item {
        Metric(
            stringResource(R.string.monitor_headroom), view, SampleKey.HEADROOM, listOf(view.samples.line { it.thermalHeadroom }),
            { number(it, "of the severe throttling point", 2) },
        )
    }
}

private fun LazyListScope.networkGroup(view: View) {
    val bytes = { v: Float -> MemoryLogic.humanBytes(v.toLong()) + "/s" }
    item {
        val last = view.samples.lastOrNull()
        Metric(
            stringResource(R.string.monitor_net), view, SampleKey.NET,
            listOf(view.samples.line { it.rxBps }, view.samples.line { it.txBps }), bytes,
            legend = listOf(stringResource(R.string.monitor_receive), stringResource(R.string.monitor_send)),
            current = if (last?.rxBps != null && last.txBps != null) {
                stringResource(R.string.monitor_net_now, bytes(last.rxBps.toFloat()), bytes(last.txBps.toFloat()))
            } else null,
        )
    }
    item {
        val last = view.samples.lastOrNull()
        Metric(
            stringResource(R.string.monitor_mobile), view, SampleKey.MOBILE,
            listOf(view.samples.line { it.mobileRxBps }, view.samples.line { it.mobileTxBps }), bytes,
            legend = listOf(stringResource(R.string.monitor_receive), stringResource(R.string.monitor_send)),
            current = if (last?.mobileRxBps != null && last.mobileTxBps != null) {
                stringResource(R.string.monitor_net_now, bytes(last.mobileRxBps.toFloat()), bytes(last.mobileTxBps.toFloat()))
            } else null,
        )
    }
}

private fun LazyListScope.deviceGroup(view: View) {
    item {
        Metric(
            stringResource(R.string.monitor_gpu), view, SampleKey.GPU, listOf(view.samples.line { it.gpuHz?.div(1_000_000.0) }),
            { number(it, "MHz", 0) },
        )
    }
    item {
        Metric(
            stringResource(R.string.monitor_refresh), view, SampleKey.REFRESH, listOf(view.samples.line { it.refreshHz }),
            { number(it, "Hz", 0) }, fromZero = false,
        )
    }
}
