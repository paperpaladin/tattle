// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import java.util.Locale
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.CpuCore
import io.github.paperpaladin.tattle.providers.CpuLogic
import io.github.paperpaladin.tattle.providers.cpuCoreIndexes
import io.github.paperpaladin.tattle.providers.cpuReadCores
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * This chip's cores as the kernel groups them: one box per cluster, slowest first, a square per core and the
 * cluster's top speed. The same reads as the Clusters row, so the two always agree. A core the kernel has
 * switched off is drawn as an outline. Nothing is drawn when the kernel gives no top speeds.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CpuClusterDiagram() {
    val data by produceState<Pair<List<List<CpuCore>>, Set<Int>>?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val cores = cpuReadCores(cpuCoreIndexes())
                // Without a top speed the boxes would only repeat the core numbers, so nothing is drawn.
                if (cores.all { it.maxKhz == null }) null
                else CpuLogic.clusters(cores) to runCatching {
                    CpuLogic.parseCpuList(File("/sys/devices/system/cpu/online").readText()).toSet()
                }.getOrDefault(cores.map { it.index }.toSet())
            }.getOrNull()
        }
    }
    data?.let { (clusters, online) -> ClusterBoxes(clusters, online) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClusterBoxes(clusters: List<List<CpuCore>>, online: Set<Int>) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        // Equal heights; widths follow the core count, but a one-core group keeps room for its speed.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            clusters.forEach { cluster ->
                val speed = cluster[0].maxKhz?.let { stringResource(R.string.cpu_diagram_speed, String.format(Locale.ROOT, "%.1f", it / 1_000_000.0)) }
                    ?: stringResource(R.string.cpu_diagram_speed_unknown)
                val first = cluster.minOf { it.index }
                val last = cluster.maxOf { it.index }
                val cores = if (first == last) "cpu$first" else "cpu$first–$last"
                Column(
                    Modifier.weight(cluster.size.coerceAtLeast(2).toFloat()).fillMaxHeight()
                        .border(1.5.dp, scheme.primary, RoundedCornerShape(12.dp))
                        .padding(8.dp)
                        .semantics(mergeDescendants = true) { contentDescription = "$cores, ${cluster.size}, $speed" },
                ) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        cluster.sortedBy { it.index }.forEach { core ->
                            val on = core.index in online
                            Box(
                                Modifier.size(14.dp).border(1.5.dp, scheme.primary, RoundedCornerShape(3.dp))
                                    .then(if (on) Modifier.background(scheme.primary, RoundedCornerShape(3.dp)) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {}
                        }
                    }
                    Text(cores, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                    Text(speed, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
        Text(
            stringResource(R.string.cpu_diagram_note),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
