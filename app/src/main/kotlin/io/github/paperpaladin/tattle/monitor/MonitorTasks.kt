// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.MemoryLogic
import io.github.paperpaladin.tattle.providers.appsUsageGranted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private const val REFRESH_MILLIS = 5000L
private const val RECENT_MILLIS = 10 * 60 * 1000L
private const val RECENT_LIMIT = 25

private class OwnProcess(val name: String, val pid: Int, val importance: Int, val pssKb: Int?)

private class RecentApp(val label: String, val lastUsed: Long)

/** One refresh of the panel. A part that failed holds its error text instead of data. */
private class TasksData(
    val processes: List<OwnProcess>, val processError: String?,
    val threads: Int?, val threadError: String?,
    val usageGranted: Boolean?, val recent: List<RecentApp>, val usageError: String?,
)

private fun failure(e: Exception) = "${e.javaClass.simpleName}: ${e.message}"

private fun loadTasks(context: Context): TasksData {
    var processes = emptyList<OwnProcess>()
    var processError: String? = null
    try {
        val am = context.getSystemService(ActivityManager::class.java)
        // Since Android 5.1 this lists only this app's own processes.
        val running = am.runningAppProcesses.orEmpty()
        val pss = if (running.isEmpty()) emptyArray() else am.getProcessMemoryInfo(running.map { it.pid }.toIntArray())
        processes = running.mapIndexed { i, p -> OwnProcess(p.processName, p.pid, p.importance, pss.getOrNull(i)?.totalPss) }
    } catch (e: Exception) {
        processError = failure(e)
    }
    var threads: Int? = null
    var threadError: String? = null
    try {
        threads = MonitorLogic.threadCount(File("/proc/self/status").readText())
        if (threads == null) threadError = context.getString(R.string.monitor_reason_parse)
    } catch (e: Exception) {
        threadError = failure(e)
    }
    var granted: Boolean? = null
    var recent = emptyList<RecentApp>()
    var usageError: String? = null
    try {
        granted = appsUsageGranted(context)
        if (granted) {
            val now = System.currentTimeMillis()
            val pm = context.packageManager
            recent = context.getSystemService(UsageStatsManager::class.java)
                .queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - RECENT_MILLIS, now)
                .filter { it.lastTimeUsed >= now - RECENT_MILLIS }
                .sortedByDescending { it.lastTimeUsed }
                .take(RECENT_LIMIT)
                .map { stats ->
                    val label = try {
                        pm.getApplicationLabel(pm.getApplicationInfo(stats.packageName, 0)).toString()
                    } catch (e: Exception) {
                        stats.packageName
                    }
                    RecentApp(label, stats.lastTimeUsed)
                }
        }
    } catch (e: Exception) {
        usageError = failure(e)
    }
    return TasksData(processes, processError, threads, threadError, granted, recent, usageError)
}

@Composable
private fun importanceName(importance: Int): String = when (importance) {
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> stringResource(R.string.monitor_imp_foreground)
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> stringResource(R.string.monitor_imp_foreground_service)
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> stringResource(R.string.monitor_imp_visible)
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> stringResource(R.string.monitor_imp_perceptible)
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> stringResource(R.string.monitor_imp_service)
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED -> stringResource(R.string.monitor_imp_cached)
    else -> stringResource(R.string.monitor_imp_other)
} + " ($importance)"

/** This app's own processes, an honest note about everyone else's, and recently used apps when Usage access is on. */
@Composable
internal fun TasksPanel() {
    val context = LocalContext.current
    var data by remember { mutableStateOf<TasksData?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Only while the screen is shown: nothing reads the list in the background.
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                data = withContext(Dispatchers.IO) { loadTasks(context) }
                delay(REFRESH_MILLIS)
            }
        }
    }
    val body = MaterialTheme.typography.bodyMedium
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(stringResource(R.string.monitor_tasks), style = MaterialTheme.typography.titleLarge)
        val d = data ?: return@Column Text(stringResource(R.string.monitor_reason_no_reading), style = body, color = muted)

        Text(stringResource(R.string.monitor_tasks_own), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
        d.processError?.let { Text(it, style = body, color = muted) }
        d.processes.forEach { p ->
            val pss = p.pssKb?.let { MemoryLogic.humanBytes(it * 1024L) } ?: stringResource(R.string.monitor_tasks_unknown)
            Text(stringResource(R.string.monitor_tasks_process, p.name, p.pid, importanceName(p.importance), pss), style = body)
        }
        Text(
            d.threads?.let { stringResource(R.string.monitor_tasks_threads, it) } ?: d.threadError.orEmpty(),
            style = body,
        )

        Text(stringResource(R.string.monitor_tasks_others), style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.padding(top = 8.dp))

        Text(stringResource(R.string.monitor_tasks_recent), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
        when {
            d.usageError != null -> Text(d.usageError, style = body, color = muted)
            d.usageGranted != true -> Text(stringResource(R.string.monitor_tasks_usage_off), style = body, color = muted)
            d.recent.isEmpty() -> Text(stringResource(R.string.monitor_tasks_none), style = body)
            else -> {
                val time = DateFormat.getTimeInstance(DateFormat.MEDIUM)
                d.recent.forEach { Text(stringResource(R.string.monitor_tasks_recent_row, it.label, time.format(Date(it.lastUsed))), style = body) }
            }
        }
    }
}
