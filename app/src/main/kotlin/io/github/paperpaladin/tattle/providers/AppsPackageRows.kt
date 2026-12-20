// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field
import java.io.File

/**
 * Nine joined rows for each package, app.<package>.<name>, every one marked sensitive: the list of what a person has
 * installed is personal data. The package name is unique and uses only letters, digits, dots and underscores, so it is
 * safe in an id. The ids sit under "app", so the UI's groupFields puts every package in one group (see the report).
 */
internal fun appsPackageFields(context: Context, load: AppsLoad, scans: Map<String, AppsFileScan>): List<Field> {
    val sdk = Build.VERSION.SDK_INT
    val sourceApi = if (sdk >= 30) "PackageManager.getInstallSourceInfo()" else "PackageManager.getInstallerPackageName()"
    val signingApi = if (sdk >= 28) "PackageInfo.signingInfo (GET_SIGNING_CERTIFICATES)" else "PackageInfo.signatures (GET_SIGNATURES)"
    val rows = ArrayList<Field>(load.packages.size * 9)
    for (p in load.packages) {
        fun row(name: String, label: Int, source: String, text: () -> String) {
            rows += field("app.${p.packageName}.$name", context.getString(label, p.packageName), source, appsListAccess, appsListStability, sensitive = true) {
                FieldValue.Ok(text())
            }
        }
        val scan = scans[p.packageName]
        row("identity", R.string.app_row_identity, "ApplicationInfo.loadLabel(), PackageInfo.versionName, longVersionCode, ApplicationInfo.uid, category") {
            appsIdentityText(p)
        }
        row("sdk", R.string.app_row_sdk, "ApplicationInfo.targetSdkVersion, minSdkVersion, compileSdkVersion (31), flags") { appsSdkText(p) }
        row("times", R.string.app_row_times, "PackageInfo.firstInstallTime, lastUpdateTime") { appsTimesText(p) }
        row("source", R.string.app_row_source, sourceApi) { appsSourceText(p.install, sdk) }
        row("signing", R.string.app_row_signing, signingApi) { appsSigningText(p.signing) }
        row("files", R.string.app_row_files, "ApplicationInfo.sourceDir, splitSourceDirs, nativeLibraryDir, File.length(), File.list()") {
            val base = p.baseApk?.let { File(it).length() }?.takeIf { it > 0 }
            val splits = p.splitApks.map { File(it).length() }.takeIf { l -> l.isNotEmpty() && l.all { it > 0 } }?.sum()
            appsFilesText(p, scan, base, splits)
        }
        row("framework", R.string.app_row_framework, "ZipFile entry names of the base APK and the nativeLibraryDir listing, names only") {
            appsFrameworkText(scan)
        }
        row("permissions", R.string.app_row_permissions, "PackageInfo.requestedPermissions, requestedPermissionsFlags, permissions") {
            appsPermissionsText(p, load::isDangerous)
        }
        row("components", R.string.app_row_components, "PackageInfo.activities, services, receivers, providers; sharedUserId; ApplicationInfo.processName") {
            appsComponentsText(p)
        }
    }
    return rows
}
