// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * The Google Play target API requirement for new apps and updates from 31 August 2026 is Android 16, API 36
 * (support.google.com/googleplay/android-developer/answer/11926878, read for this tab; a store policy, not a platform fact).
 */
internal const val APPS_PLAY_TARGET_FLOOR = 36

/** Package visibility starts with Android 11. Before it, any app can list every installed app with no permission. */
internal val appsListAccess: Access =
    if (android.os.Build.VERSION.SDK_INT >= 30) Access.NormalPermission(Manifest.permission.QUERY_ALL_PACKAGES) else Access.None
internal val appsListStability = Stability.USER_CHANGEABLE

private const val APPS_LIST_SOURCE = "PackageManager.getInstalledPackages(), ApplicationInfo.flags"

/** Counts, histograms and the whole-list hashes. Each row reads from the same load, so a failed load shows on each. */
internal fun appsSummaryFields(context: Context, loadResult: Result<AppsLoad>, scans: Result<Map<String, AppsFileScan>>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val rows = mutableListOf<Field>()
    fun count(key: String, label: Int, source: String = APPS_LIST_SOURCE, pick: (AppsCounts) -> Int) {
        rows += field("apps.summary.$key", s(label), source, appsListAccess, appsListStability) {
            FieldValue.Ok(pick(appsCounts(loadResult.getOrThrow().packages)).toString(), "packages")
        }
    }
    count("total", R.string.apps_total) { it.total }
    count("user", R.string.apps_user) { it.user }
    count("system", R.string.apps_system) { it.system }
    count("updated_system", R.string.apps_updated_system) { it.updatedSystem }
    count("enabled", R.string.apps_enabled) { it.enabled }
    count("disabled", R.string.apps_disabled) { it.disabled }
    count("debuggable", R.string.apps_debuggable) { it.debuggable }
    count("test_only", R.string.apps_test_only) { it.testOnly }
    count("allow_backup", R.string.apps_allow_backup) { it.allowBackup }
    count("cleartext", R.string.apps_cleartext) { it.cleartext }
    count("large_heap", R.string.apps_large_heap) { it.largeHeap }
    count("split_apks", R.string.apps_split_apks, "ApplicationInfo.splitSourceDirs") { it.splitApks }
    count("instant", R.string.apps_instant, "PackageManager.isInstantApp(String)") { it.instant }
    count("archived", R.string.apps_archived, "PackageInfo.isArchived (API 35, MATCH_ARCHIVED_PACKAGES)") { it.archived }
    count("stopped", R.string.apps_stopped, "ApplicationInfo.FLAG_STOPPED") { it.stopped }
    count("shared_uid", R.string.apps_shared_uid, "PackageInfo.sharedUserId") { it.sharedUserIds }
    rows += field("apps.summary.shared_uid_distinct", s(R.string.apps_shared_uid_distinct), "PackageInfo.sharedUserId", appsListAccess, appsListStability) {
        FieldValue.Ok(appsCounts(loadResult.getOrThrow().packages).distinctSharedUserIds.toString(), "shared user IDs")
    }
    rows += field("apps.summary.target_sdk", s(R.string.apps_target_sdk), "ApplicationInfo.targetSdkVersion", appsListAccess, appsListStability) {
        appsTargetHistogram(loadResult.getOrThrow().packages.map { it.targetSdk }, APPS_PLAY_TARGET_FLOOR)
    }
    rows += field(
        "apps.summary.install_source", s(R.string.apps_install_source),
        "PackageManager.getInstallSourceInfo().getInstallingPackageName() (30), getInstallerPackageName() before", appsListAccess, appsListStability,
    ) {
        val packages = loadResult.getOrThrow().packages
        // A package whose install source could not be read is left out, not counted as sideloaded. A system app
        // with no installer came with the phone, and was counted as sideloaded: 150 or more on a stock phone.
        appsInstallSourceHistogram(
            packages.filter { it.install != null }.map { p ->
                p.install?.installing?.takeIf { it.isNotBlank() } ?: if (p.isSystem) APPS_BUILT_IN else null
            },
        )
    }
    rows += field("apps.summary.frameworks", s(R.string.apps_frameworks), "ZipFile entry names and nativeLibraryDir listing", appsListAccess, appsListStability) {
        val packages = loadResult.getOrThrow().packages
        val found = scans.getOrThrow()
        appsHistogram(
            packages.flatMap { p ->
                val scan = found[p.packageName]
                when {
                    scan == null || scan.skipped != null -> listOf("not examined")
                    scan.frameworks.isEmpty() -> listOf("none recognised")
                    else -> scan.frameworks
                }
            },
        )
    }
    rows += field("apps.summary.dangerous_permissions", s(R.string.apps_dangerous), "PackageInfo.requestedPermissions, requestedPermissionsFlags, PermissionInfo.protectionLevel", appsListAccess, appsListStability) {
        val load = loadResult.getOrThrow()
        appsPermissionStatsText(appsPermissionStats(load.packages, load::isDangerous))
    }
    rows += field("apps.summary.install_sessions", s(R.string.apps_install_sessions), "PackageInstaller.getAllSessions()", appsListAccess) {
        FieldValue.Ok(context.packageManager.packageInstaller.allSessions.size.toString(), "sessions")
    }
    rows += field("apps.summary.coverage", s(R.string.apps_coverage), "this app's own read budgets") {
        val load = loadResult.getOrThrow()
        val sc = scans.getOrNull()
        val examined = sc?.values?.count { it.skipped == null } ?: 0
        val timeSkipped = sc?.values?.count { it.skipped != null } ?: 0
        val zipErrors = sc?.values?.count { it.zipError != null } ?: 0
        "per-package reads for ${load.detailed} of ${load.packages.size} packages in ${load.millis} ms (budget $APPS_DETAIL_BUDGET_MS ms); " +
            "component counts missing for ${load.withoutComponents}; framework scan examined $examined, skipped $timeSkipped " +
            "(budget $APPS_SCAN_TOTAL_MS ms, $APPS_SCAN_PER_PACKAGE_MS ms and $APPS_SCAN_MAX_ENTRIES entries per package), " +
            "APK entries unreadable for $zipErrors"
    }
    rows += field(
        "apps.summary.hash_names", s(R.string.apps_hash_names), APPS_LIST_SOURCE, appsListAccess, appsListStability, sensitive = true,
    ) { FingerprintHash.listSummary(context, loadResult.getOrThrow().packages.map { it.packageName }) }
    rows += field(
        "apps.summary.hash_versions", s(R.string.apps_hash_versions), "PackageInfo.longVersionCode, firstInstallTime", appsListAccess, appsListStability,
        sensitive = true,
    ) {
        FingerprintHash.listSummary(context, loadResult.getOrThrow().packages.map { "${it.packageName}|${it.versionCode}|${it.firstInstall}" })
    }
    return rows
}
