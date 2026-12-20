// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.app.ActivityManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.field

/**
 * This app's own process facts, which need no permission and no special access. Three of the requested items already
 * have a row elsewhere and are not repeated: isBackgroundRestricted is user.process.background_restricted (UserState.kt),
 * isIgnoringBatteryOptimizations is in PowerRows.kt, and getMyMemoryState is memory.process.state (MemoryProcess.kt).
 * The inventory called the fingerprint ones fp.self.*; they are named fp.app.* in this repository and cover only
 * the install facts, so nothing there overlaps these rows.
 *
 * getRunningAppProcesses and getRunningServices return only this app's own entries since Android 5.1 and 8.0, which is
 * the point of showing them: an ordinary app cannot list what else is running.
 */
@Suppress("DEPRECATION")
internal fun appsSelfFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val am = context.getSystemService(ActivityManager::class.java)
    val usm = context.getSystemService(UsageStatsManager::class.java)
    val rows = mutableListOf<Field>()
    rows += field("apps.self.standby_bucket", s(R.string.apps_self_bucket), "UsageStatsManager.getAppStandbyBucket()", minSdk = 28) {
        usm.appStandbyBucket.let { "${appsStandbyBucketName(it)} ($it)" }
    }
    rows += field("apps.self.inactive", s(R.string.apps_self_inactive), "UsageStatsManager.isAppInactive(own package)", minSdk = 23) {
        usm.isAppInactive(context.packageName)
    }
    rows += field("apps.self.own_events", s(R.string.apps_self_events), "UsageStatsManager.queryEventsForSelf(), last 24 hours", minSdk = 28) {
        val now = System.currentTimeMillis()
        val events = usm.queryEventsForSelf(now - 24L * 3600_000, now)
        val e = UsageEvents.Event()
        var n = 0
        while (events.hasNextEvent()) { events.getNextEvent(e); n++ }
        "$n events"
    }
    rows += field("apps.self.exit_reasons", s(R.string.apps_self_exits), "ActivityManager.getHistoricalProcessExitReasons(null, 0, 5)", minSdk = 30) {
        am.getHistoricalProcessExitReasons(null, 0, 5).joinToString(" | ") {
            "${appsExitReasonName(it.reason)}, importance ${appsImportanceName(it.importance)}, pss ${it.pss} kB, rss ${it.rss} kB, " +
                "${appsDate(it.timestamp)}, status ${it.status}, process ${it.processName}" +
                (it.description?.let { d -> ", \"$d\"" } ?: "")
        }.ifEmpty { "none recorded" }
    }
    rows += field("apps.self.low_memory_kill_report", s(R.string.apps_self_lmk), "ActivityManager.isLowMemoryKillReportSupported()", minSdk = 30) {
        ActivityManager.isLowMemoryKillReportSupported()
    }
    rows += field("apps.self.running_processes", s(R.string.apps_self_processes), "ActivityManager.getRunningAppProcesses()") {
        am.runningAppProcesses.orEmpty().let { l -> "${l.size}: " + l.joinToString(", ") { it.processName } }
    }
    rows += field("apps.self.running_services", s(R.string.apps_self_services), "ActivityManager.getRunningServices(Int.MAX_VALUE)") {
        am.getRunningServices(Int.MAX_VALUE).let { l -> "${l.size}: " + l.joinToString(", ") { it.service.className } }
    }
    rows += field("apps.self.app_tasks", s(R.string.apps_self_tasks), "ActivityManager.getAppTasks()") { am.appTasks.size }
    return rows
}
