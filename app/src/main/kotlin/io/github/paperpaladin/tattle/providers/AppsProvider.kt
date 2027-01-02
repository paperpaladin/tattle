// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

/**
 * The apps tab (inventory tab 16): summary counts and histograms, nine joined rows per installed package, what an app
 * without QUERY_ALL_PACKAGES would see, framework detection, the tracker-list decision, usage access rows and this app's
 * own process facts. A phone with 400 packages gives about 3 700 rows, nearly all of them the per-package ones.
 *
 * Where the documentation and the inventory disagree, the documentation is followed:
 * - getAppStandbyBucket(String) for other apps is a system API, so the public route for other apps is isAppInactive(String).
 * - ApplicationInfo.compileSdkVersion is public from API 31 only.
 * - Installed instant apps are normally not visible to a full app, so that count is usually zero.
 * - Archived apps (35) are listed only with MATCH_ARCHIVED_PACKAGES, which the list call here passes on 35 and later.
 * - The Play target-level floor is a store policy that moves each year, so it is one constant (AppsSummary.kt).
 *
 * Tracker detection is not included: see apps.trackers.status.
 */
fun appsTabFields(context: Context): List<Field> {
    val load = runCatching { appsLoad(context) }
    val scans = runCatching { appsScanFiles(load.getOrThrow().packages) }
    val rows = mutableListOf<Field>()
    rows += appsGroup(context, "apps.summary") { appsSummaryFields(context, load, scans) }
    rows += appsGroup(context, "apps.visibility") { appsVisibilityFields(context, load) }
    rows += appsGroup(context, "apps.trackers") { appsTrackerFields(context) }
    rows += appsGroup(context, "apps.usage") { appsUsageFields(context, load) }
    rows += appsGroup(context, "apps.self") { appsSelfFields(context) }
    rows += appsGroup(context, "apps.audit") { appsAuditRows(context) }
    // The per-package rows come last: they are the long part. A failed load leaves one Blocked row in their place.
    rows += appsGroup(context, "app") {
        val l = load.getOrNull()
        if (l == null) {
            listOf(field("app.list", context.getString(R.string.apps_list), "PackageManager.getInstalledPackages()", appsListAccess, appsListStability, true) {
                load.getOrThrow()
                FieldValue.Unavailable(context.getString(R.string.na_no_packages))
            })
        } else {
            appsPackageFields(context, l, scans.getOrDefault(emptyMap()))
        }
    }
    return rows
}

// A group that throws while it is being built costs only that group.
private fun appsGroup(context: Context, id: String, build: () -> List<Field>): List<Field> = try {
    build()
} catch (t: Throwable) {
    listOf(Field("$id.failed", context.getString(R.string.apps_group_failed, id), FieldValue.Blocked(t.toString()), id))
}

private fun appsTrackerFields(context: Context): List<Field> = listOf(
    field("apps.trackers.status", context.getString(R.string.apps_trackers), "none: no tracker list is bundled") {
        FieldValue.Unavailable(context.getString(R.string.apps_trackers_reason))
    },
)
