// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import android.os.Build
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.monitor.LineGraph
import io.github.paperpaladin.tattle.monitor.MonitorLogic
import io.github.paperpaladin.tattle.monitor.Sample
import io.github.paperpaladin.tattle.monitor.Sampler
import io.github.paperpaladin.tattle.widget.SmallData
import io.github.paperpaladin.tattle.widget.WidgetReads
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/** One minute of readings, one a second. */
private const val WINDOW = 60

/**
 * The first page: the phone's name, then live cards for the processor, battery, memory, storage and
 * network. It reads once a second while it is on screen and stops when it is not, so it needs no
 * service and shows no notification. A card opens the section or tool behind it.
 */
@Composable
internal fun Dashboard(onOpen: (String) -> Unit) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var samples by remember { mutableStateOf(emptyList<Sample>()) }
    var slow by remember { mutableStateOf<SmallData?>(null) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            withContext(Dispatchers.Default) {
                val sampler = Sampler(context)
                var tick = 0
                while (true) {
                    // Storage and the charging state do not move by the second: they are read every tenth time.
                    if (tick++ % 10 == 0) slow = WidgetReads.small(context)
                    // Each read inside catches its own failure. This is for one that does not, on a phone not yet seen:
                    // the page then keeps its last readings and does not take the app down.
                    try {
                        samples = (samples + sampler.sample()).takeLast(WINDOW)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("Tattle", "dashboard sample failed", e)
                    }
                    delay(1000)
                }
            }
        }
    }
    val now = samples.lastOrNull()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CpuCard(samples, now) { onOpen("cpu") }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BatteryCard(now, slow, Modifier.weight(1f).fillMaxHeight()) { onOpen("battery") }
            MemoryCard(samples, now, Modifier.weight(1f).fillMaxHeight()) { onOpen("memory") }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StorageCard(slow, Modifier.weight(1f).fillMaxHeight()) { onOpen("memory") }
            NetworkCard(samples, now, Modifier.weight(1f).fillMaxHeight()) { onOpen("network") }
        }
        WideCard(R.drawable.ic_monitoring, stringResource(R.string.monitor_title), stringResource(R.string.tool_monitor_hint)) { onOpen(TOOL_MONITOR) }
    }
}

@Composable
internal fun DeviceHeader(onOpen: (String) -> Unit) {
    val name = remember { listOf(Build.MANUFACTURER, Build.MODEL).joinToString(" ") { it.replaceFirstChar(Char::uppercase) } }
    Surface(onClick = { onOpen("device") }, shape = CardShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_smartphone), null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Column(Modifier.padding(start = 16.dp)) {
                Text(name, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    stringResource(R.string.dash_android, Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    stringResource(R.string.dash_patch, Build.VERSION.SECURITY_PATCH),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

/** The frame every dashboard card shares: an icon and a title, then the card's own content. */
@Composable
private fun DashCard(icon: Int, title: String, modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(onClick = onClick, shape = CardShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(icon), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp))
            }
            content()
        }
    }
}

@Composable
private fun Big(text: String) = Text(text, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 4.dp))

@Composable
private fun Small(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Bar(fraction: Float?) {
    if (fraction != null) LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
}

@Composable
private fun Graph(values: List<Float?>, range: ClosedFloatingPointRange<Float>?, label: String) {
    if (range != null) {
        LineGraph(listOf(values), range, WINDOW, label, listOf(MaterialTheme.colorScheme.primary), Modifier.padding(top = 8.dp), height = 48.dp)
    }
}

@Composable
private fun CpuCard(samples: List<Sample>, now: Sample?, onClick: () -> Unit) {
    // Android refuses apps the system-wide load, so the graph is how fast the cores are clocked.
    // An emulator reports 1 and 2 kHz as stand-ins. Anything under 1 MHz is taken as no reading.
    fun khz(s: Sample, core: Int): Long? = s.coreKhz[core]?.takeIf { it >= 1000 }
    fun share(s: Sample, core: Int): Float? = MonitorLogic.fractionOf(khz(s, core), s.coreMaxKhz.getOrNull(core))?.coerceAtMost(1f)
    fun clock(s: Sample): Float? = s.coreKhz.indices.mapNotNull { share(s, it) }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
    val line = samples.map(::clock)
    val current = now?.let(::clock)
    DashCard(R.drawable.ic_memory, stringResource(R.string.dash_cpu), Modifier.fillMaxWidth(), onClick) {
        if (now == null) {
            Small(stringResource(R.string.dash_waiting))
        } else if (current == null) {
            Big(pluralStringResource(R.plurals.dash_cpu_cores, now.coreKhz.size, now.coreKhz.size))
            // The exception behind a missing clock is in the CPU section and the live monitors, not on the first page.
            Small(stringResource(R.string.dash_cpu_no_clock))
        } else {
            val text = pluralStringResource(R.plurals.dash_cpu_clock, now.coreKhz.size, now.coreKhz.size)
            Big("${(current * 100).toInt()}%")
            Small(text)
            Graph(line, 0f..1f, "${stringResource(R.string.dash_cpu)}, ${(current * 100).toInt()}% $text")
            // One cell a core: its clock now, and a bar of that against its own top speed.
            now.coreKhz.indices.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { i ->
                        Column(Modifier.weight(1f)) {
                            Text(
                                khz(now, i)?.let { stringResource(R.string.dash_cpu_mhz, (it / 1000).toInt()) } ?: "–",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                            LinearProgressIndicator(
                                progress = { share(now, i)?.coerceIn(0f, 1f) ?: 0f },
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            )
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun BatteryCard(now: Sample?, slow: SmallData?, modifier: Modifier, onClick: () -> Unit) {
    DashCard(R.drawable.ic_battery_full, stringResource(R.string.dash_battery), modifier, onClick) {
        val percent = now?.batteryPercent
        Big(percent?.let { "${it.toInt()}%" } ?: "–")
        Bar(percent?.let { (it / 100).toFloat() })
        slow?.let { Small(it.state) }
        val detail = listOfNotNull(
            now?.batteryC?.let { String.format(Locale.ROOT, "%.1f °C", it) },
            now?.powerW?.let { String.format(Locale.ROOT, "%+.1f W", it) },
        ).joinToString("  ")
        if (detail.isNotEmpty()) Small(detail)
    }
}

private fun gib(bytes: Long): String = String.format(Locale.ROOT, "%.1f GiB", bytes / 1073741824.0)

@Composable
private fun MemoryCard(samples: List<Sample>, now: Sample?, modifier: Modifier, onClick: () -> Unit) {
    DashCard(R.drawable.ic_developer_board, stringResource(R.string.dash_memory), modifier, onClick) {
        val used = now?.ramUsed
        val total = now?.ramTotal
        Big(used?.let(::gib) ?: "–")
        Bar(MonitorLogic.fractionOf(used, total))
        if (total != null) Small(stringResource(R.string.dash_memory_of, gib(total)))
        if (used != null && total != null) {
            Graph(samples.map { it.ramUsed?.toFloat() }, 0f..total.toFloat(), "${stringResource(R.string.dash_memory)}, ${gib(used)}")
        }
    }
}

@Composable
private fun StorageCard(slow: SmallData?, modifier: Modifier, onClick: () -> Unit) {
    DashCard(R.drawable.ic_sd_card, stringResource(R.string.dash_storage), modifier, onClick) {
        // The widget's text is "free / total".
        val text = slow?.storage
        Big(text?.substringBefore(" / ") ?: "–")
        Bar(slow?.storageUsedFraction)
        if (text != null && " / " in text) Small(stringResource(R.string.dash_storage_free, text.substringAfter(" / ")))
    }
}

/** Bytes a second in the largest unit that keeps the number above one. */
internal fun rate(bytesPerSecond: Double): String = when {
    bytesPerSecond >= 1e6 -> String.format(Locale.ROOT, "%.1f MB/s", bytesPerSecond / 1e6)
    bytesPerSecond >= 1e3 -> String.format(Locale.ROOT, "%.0f kB/s", bytesPerSecond / 1e3)
    else -> String.format(Locale.ROOT, "%.0f B/s", bytesPerSecond)
}

@Composable
private fun NetworkCard(samples: List<Sample>, now: Sample?, modifier: Modifier, onClick: () -> Unit) {
    DashCard(R.drawable.ic_wifi, stringResource(R.string.dash_network), modifier, onClick) {
        val down = now?.rxBps
        Big(down?.let(::rate) ?: "–")
        if (down != null) Small(stringResource(R.string.dash_network_down))
        now?.txBps?.let { Small(stringResource(R.string.dash_network_up, rate(it))) }
        val line = samples.map { it.rxBps?.toFloat() }
        Graph(line, MonitorLogic.axisRange(line, fromZero = true), "${stringResource(R.string.dash_network)}, ${down?.let(::rate).orEmpty()}")
    }
}
