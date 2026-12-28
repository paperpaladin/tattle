// SPDX-License-Identifier: GPL-3.0-or-later
@file:Suppress("DEPRECATION")

package io.github.paperpaladin.tattle.providers

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.SearchManager
import android.app.sdksandbox.SdkSandboxManager
import android.app.usage.UsageStatsManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.media.session.MediaSessionManager
import android.os.Debug
import android.os.Process
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Audit rows 36, 48, 70, 77, 78, 79 and 83 (docs/audit-status.md). One line adds this to appsTabFields(), after
// the apps.self group:
//     rows += appsGroup(context, "apps.audit") { appsAuditRows(context) }
//
// The app-op modes are of this app's own uid and package. The usage access rows reuse appsUsageGranted() and
// show the same reason when it is not granted. The notification listener rows are attempts that are expected to
// be refused. MemoryBudgetManager, which the audit lists under process facts, is not in the SDK's
// api-versions.xml, so no read exists for it.

// Ops that older releases do not know: asking for one there throws "Unknown operation string".
private val appOpMinSdk = mapOf(
    "android:manage_external_storage" to 30, "android:manage_media" to 31,
    "android:schedule_exact_alarm" to 31, "android:use_full_screen_intent" to 34,
)

private val appOps = listOf(
    "android:system_alert_window" to "OPSTR_SYSTEM_ALERT_WINDOW",
    "android:write_settings" to "OPSTR_WRITE_SETTINGS",
    "android:picture_in_picture" to "OPSTR_PICTURE_IN_PICTURE",
    "android:manage_external_storage" to "\"android:manage_external_storage\"",
    "android:request_install_packages" to "\"android:request_install_packages\"",
    "android:schedule_exact_alarm" to "\"android:schedule_exact_alarm\"",
    "android:access_notifications" to "\"android:access_notifications\"",
    "android:use_full_screen_intent" to "\"android:use_full_screen_intent\"",
    "android:manage_media" to "\"android:manage_media\"",
)

internal fun appsAuditRows(context: Context): List<Field> {
    fun s(id: Int, vararg args: Any) = context.getString(id, *args)
    val usage = Access.SpecialAccess("Usage access")
    val listener = Access.SpecialAccess("Notification listener access")
    val rows = mutableListOf<Field>()

    rows += field("apps.audit.start_reasons", s(R.string.audit_start_reasons), "ActivityManager.getHistoricalProcessStartReasons(5), API 35", sensitive = true, minSdk = 35) {
        context.getSystemService(ActivityManager::class.java).getHistoricalProcessStartReasons(5).map {
            "reason ${it.reason}, start type ${it.startType}, force stopped ${it.wasForceStopped()}"
        }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
    }
    rows += field("apps.audit.usage_configurations", s(R.string.audit_usage_configs), "UsageStatsManager.queryConfigurations(INTERVAL_DAILY, now - 7 days, now)", usage, sensitive = true) {
        if (!appsUsageGranted(context)) return@field FieldValue.Unavailable(s(R.string.apps_usage_reason))
        val now = System.currentTimeMillis()
        val stats = context.getSystemService(UsageStatsManager::class.java)
            .queryConfigurations(UsageStatsManager.INTERVAL_DAILY, now - 7L * 24 * 3600 * 1000, now)
        stats.map { it.configuration.locales.toLanguageTags() }.distinct().ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
    }

    val ops = context.getSystemService(AppOpsManager::class.java)
    for ((op, constant) in appOps) {
        rows += field("apps.audit.appop.${op.removePrefix("android:")}", s(R.string.audit_appop, op), "AppOpsManager.checkOpNoThrow($constant, myUid, packageName)", stability = Stability.USER_CHANGEABLE, minSdk = appOpMinSdk[op] ?: 0) {
            auditAppOpModeName(ops.checkOpNoThrow(op, Process.myUid(), context.packageName))
        }
    }

    rows += field("apps.audit.widget_providers", s(R.string.audit_widget_providers), "AppWidgetManager.getInstalledProviders()", stability = Stability.USER_CHANGEABLE, sensitive = true) {
        val providers = AppWidgetManager.getInstance(context).installedProviders
        "${auditCount(providers.size, "provider")} from ${auditCount(providers.map { it.provider.packageName }.distinct().size, "app")}"
    }
    rows += field("apps.audit.global_search", s(R.string.audit_global_search), "SearchManager.getSearchablesInGlobalSearch()", stability = Stability.USER_CHANGEABLE, sensitive = true) {
        context.getSystemService(SearchManager::class.java).searchablesInGlobalSearch.map { it.searchActivity.packageName }.distinct()
            .ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
    }
    rows += field("apps.audit.package_stopped", s(R.string.audit_stopped), "PackageManager.isPackageStopped(own package), API 35", minSdk = 35) {
        context.packageManager.isPackageStopped(context.packageName)
    }
    rows += field("apps.audit.app_archivable", s(R.string.audit_archivable), "PackageManager.isAppArchivable(own package), API 35", minSdk = 35) {
        context.packageManager.isAppArchivable(context.packageName)
    }

    rows += field("apps.audit.media_sessions", s(R.string.audit_media_sessions), "MediaSessionManager.getActiveSessions(null)", listener, sensitive = true) {
        context.getSystemService(MediaSessionManager::class.java).getActiveSessions(null)
            .map { "${it.packageName}: ${it.metadata?.description?.title ?: "no title"}" }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
    }
    rows += field("apps.audit.active_notifications", s(R.string.audit_notifications), "NotificationListenerService.getActiveNotifications()", listener, sensitive = true) {
        FieldValue.Unavailable(s(R.string.audit_notifications_reason))
    }

    rows += field("apps.audit.process.start_elapsed", s(R.string.audit_proc_start), "Process.getStartElapsedRealtime(), API 24", minSdk = 24) { Process.getStartElapsedRealtime() }
    rows += field("apps.audit.process.start_requested", s(R.string.audit_proc_requested), "Process.getStartRequestedElapsedRealtime(), API 33", minSdk = 33) { Process.getStartRequestedElapsedRealtime() }
    rows += field("apps.audit.process.exclusive_cores", s(R.string.audit_proc_cores), "Process.getExclusiveCores(), API 24", stability = Stability.PERMANENT_HARDWARE, minSdk = 24) {
        Process.getExclusiveCores().toList().ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
    }
    rows += field("apps.audit.process.is_isolated", s(R.string.audit_proc_isolated), "Process.isIsolated(), API 28", minSdk = 28) { Process.isIsolated() }
    rows += field("apps.audit.process.is_sdk_sandbox", s(R.string.audit_proc_sandbox), "Process.isSdkSandbox(), API 33", minSdk = 33) { Process.isSdkSandbox() }
    rows += field("apps.audit.process.runtime_stats", s(R.string.audit_proc_runtime), "Debug.getRuntimeStats(), API 23", minSdk = 23) {
        Debug.getRuntimeStats().entries.sortedBy { it.key }.joinToString(", ") { "${it.key} ${it.value}" }
    }
    rows += field("apps.audit.process.sdk_sandbox_state", s(R.string.audit_proc_sandbox_state), "SdkSandboxManager.getSdkSandboxState(), API 33, deprecated in API 37", minSdk = 33) {
        when (val state = SdkSandboxManager.getSdkSandboxState()) {
            SdkSandboxManager.SDK_SANDBOX_STATE_DISABLED -> "disabled (0)"
            SdkSandboxManager.SDK_SANDBOX_STATE_ENABLED_PROCESS_ISOLATION -> "enabled, process isolation (2)"
            else -> "unknown ($state)"
        }
    }
    return rows
}
