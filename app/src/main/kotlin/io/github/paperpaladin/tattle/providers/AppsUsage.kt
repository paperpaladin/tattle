// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.os.storage.StorageManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

/**
 * Usage access is special access, not a runtime permission: the user turns it on in Settings, "Usage access", and an
 * app that declares PACKAGE_USAGE_STATS can then read what the other apps do. Without it each row below is
 * Unavailable with that reason (FieldValue.NeedsPermission is for runtime permissions only). The check is
 * AppOpsManager OPSTR_GET_USAGE_STATS for this app; the permission line in the manifest is what makes the app appear in
 * that Settings list at all. The Settings screen is Settings.ACTION_USAGE_ACCESS_SETTINGS.
 *
 * The audit rows 68, 69 and 70 add per-app storage sizes, per-app network use and the event statistics; they need the
 * same access. UsageStatsManager.getAppStandbyBucket(String) for other apps is a system API, so the public route for
 * other apps is isAppInactive(String), shown for the busiest apps.
 */
private const val DAY_MS = 24L * 3600 * 1000
private const val TOP = 20
private const val STORAGE_BUDGET_MS = 3000L
private val usageAccess = Access.SpecialAccess("Usage access")

internal fun appsUsageGranted(context: Context): Boolean {
    val ops = context.getSystemService(AppOpsManager::class.java)
    val mode = if (Build.VERSION.SDK_INT >= 29) {
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    } else {
        @Suppress("DEPRECATION")
        ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

@SuppressLint("NewApi") // each row passes its API level as minSdk to field()
internal fun appsUsageFields(context: Context, loadResult: Result<AppsLoad>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val granted = runCatching { appsUsageGranted(context) }
    val reason = s(R.string.apps_usage_reason)
    val usm = context.getSystemService(UsageStatsManager::class.java)
    val rows = mutableListOf<Field>()
    fun row(key: String, label: Int, source: String, minSdk: Int = 0, read: () -> Any?) {
        rows += field("apps.usage.$key", s(label), source, usageAccess, sensitive = true, minSdk = minSdk) {
            if (granted.getOrThrow()) read() else FieldValue.Unavailable(reason)
        }
    }
    rows += field("apps.usage.access", s(R.string.apps_usage_access), "AppOpsManager.unsafeCheckOpNoThrow(OPSTR_GET_USAGE_STATS)", usageAccess) {
        if (granted.getOrThrow()) "granted" else "not granted"
    }
    fun foreground(days: Int) = {
        val now = System.currentTimeMillis()
        val stats = usm.queryAndAggregateUsageStats(now - days * DAY_MS, now)
        appsTop(stats.map { (k, v) -> k to v.totalTimeInForeground }, TOP, ::appsDuration)
    }
    row("foreground_24h", R.string.apps_usage_fg_24h, "UsageStatsManager.queryAndAggregateUsageStats(), totalTimeInForeground", read = foreground(1))
    row("foreground_7d", R.string.apps_usage_fg_7d, "UsageStatsManager.queryAndAggregateUsageStats(), totalTimeInForeground", read = foreground(7))
    row("last_used", R.string.apps_usage_last_used, "UsageStats.getLastTimeUsed(), last 7 days") {
        val now = System.currentTimeMillis()
        val stats = usm.queryAndAggregateUsageStats(now - 7 * DAY_MS, now)
        val latest = stats.filter { it.value.lastTimeUsed > 0 }.entries.sortedByDescending { it.value.lastTimeUsed }.take(TOP)
        if (latest.isEmpty()) "none" else latest.joinToString(", ") { "${it.key} ${appsDate(it.value.lastTimeUsed)}" }
    }
    row("event_stats", R.string.apps_usage_events, "UsageStatsManager.queryEventStats(INTERVAL_DAILY), 7 days", minSdk = 28) {
        val now = System.currentTimeMillis()
        val stats = usm.queryEventStats(UsageStatsManager.INTERVAL_DAILY, now - 7 * DAY_MS, now)
        fun total(type: Int) = stats.filter { it.eventType == type }.sumOf { it.count }
        "screen turned interactive ${total(UsageEvents.Event.SCREEN_INTERACTIVE)} times, " +
            "keyguard shown ${total(UsageEvents.Event.KEYGUARD_SHOWN)} times, in the last 7 days"
    }
    row("standby", R.string.apps_usage_standby, "UsageStatsManager.isAppInactive(String), busiest 20 apps of the last 7 days", minSdk = 23) {
        val now = System.currentTimeMillis()
        val busiest = usm.queryAndAggregateUsageStats(now - 7 * DAY_MS, now).entries
            .sortedByDescending { it.value.totalTimeInForeground }.take(TOP).map { it.key }
        if (busiest.isEmpty()) "none" else busiest.joinToString(", ") { "$it ${if (usm.isAppInactive(it)) "inactive" else "active"}" }
    }
    row("foreground_now", R.string.apps_usage_now, "UsageStatsManager.queryEvents(), last 2 hours, ACTIVITY_RESUMED and ACTIVITY_PAUSED") {
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(now - 2 * 3600_000L, now)
        val e = UsageEvents.Event()
        var pkg: String? = null
        var at = 0L
        var paused = false
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                pkg = e.packageName; at = e.timeStamp; paused = false
            } else if (e.eventType == UsageEvents.Event.ACTIVITY_PAUSED && e.packageName == pkg) {
                paused = true
            }
        }
        if (pkg == null) "no activity in the last 2 hours" else "$pkg, resumed ${appsDate(at)}" + if (paused) ", paused since" else ", not paused since"
    }
    row("storage", R.string.apps_usage_storage, "StorageStatsManager.queryStatsForPackage(), appBytes + dataBytes + cacheBytes", minSdk = 26) {
        val load = loadResult.getOrThrow()
        val ssm = context.getSystemService(StorageStatsManager::class.java)
        val user = Process.myUserHandle()
        val started = SystemClock.elapsedRealtime()
        var skipped = 0
        val sizes = ArrayList<Pair<String, Long>>()
        for (p in load.packages) {
            if (SystemClock.elapsedRealtime() - started > STORAGE_BUDGET_MS) { skipped++; continue }
            runCatching { ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, p.packageName, user) }.getOrNull()
                ?.let { sizes += p.packageName to (it.appBytes + it.dataBytes + it.cacheBytes) }
        }
        appsTop(sizes, TOP, ::appsSize) + if (skipped > 0) " ($skipped packages not queried, time budget $STORAGE_BUDGET_MS ms spent)" else ""
    }
    for ((key, type, label) in listOf(
        Triple("network_wifi", ConnectivityManager.TYPE_WIFI, R.string.apps_usage_net_wifi),
        Triple("network_mobile", ConnectivityManager.TYPE_MOBILE, R.string.apps_usage_net_mobile),
    )) {
        row(key, label, "NetworkStatsManager.querySummary(), rxBytes + txBytes per uid, last 7 days", minSdk = 23) {
            val now = System.currentTimeMillis()
            val nsm = context.getSystemService(NetworkStatsManager::class.java)
            val perUid = HashMap<Int, Long>()
            val stats = nsm.querySummary(type, null, now - 7 * DAY_MS, now)
            try {
                val b = NetworkStats.Bucket()
                while (stats.hasNextBucket()) {
                    stats.getNextBucket(b)
                    perUid.merge(b.uid, b.rxBytes + b.txBytes, Long::plus)
                }
            } finally {
                stats.close()
            }
            val names = loadResult.getOrNull()?.packages.orEmpty().groupBy { it.uid }.mapValues { (_, v) -> v.joinToString("+") { it.packageName } }
            appsTop(perUid.map { (uid, bytes) -> (names[uid] ?: "uid $uid") to bytes }, TOP, ::appsSize)
        }
    }
    return rows
}
