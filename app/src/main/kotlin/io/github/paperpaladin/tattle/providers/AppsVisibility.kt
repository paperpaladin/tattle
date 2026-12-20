// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

/**
 * What an app WITHOUT QUERY_ALL_PACKAGES would see. This app holds the permission, so the filtered list cannot be
 * observed from here. The rows give what can be known: the documented automatic rules, and, for the three intent
 * patterns apps most often declare in <queries>, how many packages answer them. Those counts are what an app that
 * declares that one intent would be shown, no more. Documentation followed: developer.android.com/training/package-visibility
 * (automatic visibility, declaring with <queries>, the use cases page). The documented automatic set is the app itself,
 * some system packages, the installer of the app, packages that provide a content provider or service the app is
 * already bound to, and apps that have interacted with it (for example by startActivityForResult).
 */
internal fun appsVisibilityFields(context: Context, loadResult: Result<AppsLoad>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val pm = context.packageManager
    val rows = mutableListOf<Field>()
    rows += field("apps.visibility.visible_here", s(R.string.apps_vis_here), "PackageManager.getInstalledPackages()", appsListAccess, appsListStability) {
        FieldValue.Ok(loadResult.getOrThrow().packages.size.toString(), "packages")
    }
    rows += field("apps.visibility.self", s(R.string.apps_vis_self), "PackageManager.getPackageInfo(own package)") {
        context.packageName + " (always visible to itself)"
    }
    rows += field("apps.visibility.installer", s(R.string.apps_vis_installer), "PackageManager.getInstallSourceInfo(own package), getPackageInfo(installer)") {
        val installer = if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(context.packageName).installingPackageName
        else @Suppress("DEPRECATION") pm.getInstallerPackageName(context.packageName)
        if (installer == null) FieldValue.Unavailable(s(R.string.apps_vis_no_installer)) else "$installer (the installer of an app is visible to it)"
    }
    rows += field("apps.visibility.system_flagged", s(R.string.apps_vis_system), "ApplicationInfo.FLAG_SYSTEM", appsListAccess, appsListStability) {
        val n = loadResult.getOrThrow().packages.count { it.isSystem || it.isUpdatedSystem }
        FieldValue.Ok(n.toString(), "system packages; the automatic set is a smaller list that Android does not publish in full")
    }
    rows += field("apps.visibility.interacted", s(R.string.apps_vis_interacted), "no API") {
        FieldValue.Unavailable(s(R.string.apps_vis_interacted_reason))
    }
    fun intentRow(key: String, label: Int, intent: Intent) {
        rows += field("apps.visibility.query_$key", s(label), "PackageManager.queryIntentActivities(${intent.action}, MATCH_ALL)", appsListAccess) {
            val found = appsQueryActivities(pm, intent)
            val packages = found.map { it.activityInfo.packageName }.distinct()
            FieldValue.Ok("${packages.size} packages (${found.size} activities)", "what an app declaring this intent in <queries> could see")
        }
    }
    intentRow("launcher", R.string.apps_vis_launcher, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
    intentRow(
        "browser", R.string.apps_vis_browser,
        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
    )
    intentRow("share_text", R.string.apps_vis_share_text, Intent(Intent.ACTION_SEND).setType("text/plain"))
    intentRow("share_image", R.string.apps_vis_share_image, Intent(Intent.ACTION_SEND).setType("image/*"))
    rows += field("apps.visibility.limit", s(R.string.apps_vis_limit), "this app holds QUERY_ALL_PACKAGES") { s(R.string.apps_vis_limit_text) }
    return rows
}

@Suppress("DEPRECATION")
private fun appsQueryActivities(pm: PackageManager, intent: Intent) =
    if (Build.VERSION.SDK_INT >= 33) pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
    else pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
