// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.content.pm.Signature
import android.os.Build
import android.os.SystemClock
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/** The installed packages as plain data, with how many were read in full. */
class AppsLoad(
    val packages: List<AppsPackage>,
    /** Packages whose per-package read (permissions, signing, components, install source) was made. */
    val detailed: Int,
    /** Packages whose component counts were not carried by the binder (too large) or were skipped for time. */
    val withoutComponents: Int,
    val dangerous: Set<String>,
    val millis: Long,
) {
    fun isDangerous(permission: String) = permission in dangerous
}

/** Total time for the per-package reads. Past it the rest of the list keeps only what the list call returned. */
internal const val APPS_DETAIL_BUDGET_MS = 6000L

private const val SIGNING_FLAG_FALLBACK = 0x40 // PackageManager.GET_SIGNATURES, for the branch below API 28

/**
 * Two steps, so that no single binder reply carries every component of every app (the transaction limit is 1 MB):
 * getInstalledPackages(0) for the list, then one getPackageInfo(package, flags) per package. The per-package call
 * asks for permissions, signing certificates and all four component types together; if that throws (the cause is
 * usually a TransactionTooLargeException) it is repeated without the component flags and the counts are shown as not
 * read. getInstallSourceInfo, isInstantApp and getApplicationEnabledSetting are one call per package each.
 *
 * Every per-package step is inside its own try, so one package that cannot be read costs only its own rows.
 * Archived apps (35) are listed through MATCH_ARCHIVED_PACKAGES, so the total includes them.
 */
@SuppressLint("QueryPermissionsNeeded")
internal fun appsLoad(context: Context): AppsLoad {
    val started = SystemClock.elapsedRealtime()
    val pm = context.packageManager
    val sdk = Build.VERSION.SDK_INT
    val listed = appsInstalledPackages(pm, if (Build.VERSION.SDK_INT >= 35) PackageManager.MATCH_ARCHIVED_PACKAGES.toLong() else 0L)
    val signingFlag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else SIGNING_FLAG_FALLBACK
    val detailFlags = PackageManager.GET_PERMISSIONS or signingFlag
    val componentFlags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
        PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
    val detailedCount = AtomicInteger()
    val noComponentsCount = AtomicInteger()
    val packages = appsParallelMap(listed) { info ->
        val inBudget = SystemClock.elapsedRealtime() - started < APPS_DETAIL_BUDGET_MS
        var full: PackageInfo? = null
        var componentsRead = false
        if (inBudget) {
            full = runCatching { appsPackageInfo(pm, info.packageName, detailFlags or componentFlags, sdk) }.getOrNull()
            componentsRead = full != null
            if (full == null) full = runCatching { appsPackageInfo(pm, info.packageName, detailFlags, sdk) }.getOrNull()
        }
        if (full != null) detailedCount.incrementAndGet()
        if (!componentsRead) noComponentsCount.incrementAndGet()
        appsPackage(pm, info, full, componentsRead, inBudget, sdk)
    }
    val dangerous = appsDangerousPermissions(pm, packages)
    return AppsLoad(packages, detailedCount.get(), noComponentsCount.get(), dangerous, SystemClock.elapsedRealtime() - started)
}

/**
 * [transform] over [items] on a few threads, results in the order of [items]. Each call waits on the package
 * manager's binder, so a few at once is faster than one after another, and the time budgets still apply.
 */
internal fun <T, R> appsParallelMap(items: List<T>, threads: Int = 4, transform: (T) -> R): List<R> {
    val pool = Executors.newFixedThreadPool(threads)
    try {
        return items.map { item -> pool.submit(Callable { transform(item) }) }.map { it.get() }
    } finally {
        // Not shutdown(): after a failure or an interrupt the queued reads would still run to their end.
        pool.shutdownNow()
    }
}

@Suppress("DEPRECATION")
private fun appsInstalledPackages(pm: PackageManager, flags: Long): List<PackageInfo> =
    if (Build.VERSION.SDK_INT >= 33) pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags))
    else pm.getInstalledPackages(flags.toInt())

@Suppress("DEPRECATION")
private fun appsPackageInfo(pm: PackageManager, name: String, flags: Int, sdk: Int): PackageInfo =
    if (Build.VERSION.SDK_INT >= 33) pm.getPackageInfo(name, PackageManager.PackageInfoFlags.of(flags.toLong())) else pm.getPackageInfo(name, flags)

private fun appsPackage(pm: PackageManager, info: PackageInfo, full: PackageInfo?, componentsRead: Boolean, inBudget: Boolean, sdk: Int): AppsPackage {
    val app: ApplicationInfo = info.applicationInfo ?: ApplicationInfo().also { it.packageName = info.packageName }
    val name = info.packageName
    // Loading a label opens the other app's resources, which is the slow part, so it shares the time budget.
    val label = if (inBudget) runCatching { app.loadLabel(pm).toString() }.getOrNull() else null
    val requested = full?.requestedPermissions?.toList() ?: if (full != null) emptyList() else null
    val granted = full?.requestedPermissionsFlags?.map { it and PackageInfo.REQUESTED_PERMISSION_GRANTED != 0 }
    return AppsPackage(
        packageName = name,
        label = label,
        versionName = info.versionName,
        versionCode = appsVersionCode(info, sdk),
        uid = app.uid,
        enabled = app.enabled,
        enabledSetting = if (inBudget) runCatching { pm.getApplicationEnabledSetting(name) }.getOrNull() else null,
        category = app.category,
        targetSdk = app.targetSdkVersion,
        minSdk = app.minSdkVersion,
        compileSdk = if (Build.VERSION.SDK_INT >= 31) app.compileSdkVersion else 0,
        flags = app.flags,
        firstInstall = info.firstInstallTime,
        lastUpdate = info.lastUpdateTime,
        processName = app.processName,
        sharedUserId = info.sharedUserId,
        baseApk = app.sourceDir,
        splitNames = info.splitNames?.toList().orEmpty(),
        splitApks = app.splitSourceDirs?.toList().orEmpty(),
        nativeLibDir = app.nativeLibraryDir,
        archived = Build.VERSION.SDK_INT >= 35 && app.isArchived,
        instant = inBudget && runCatching { pm.isInstantApp(name) }.getOrDefault(false),
        requested = requested,
        requestedGranted = granted ?: if (full != null) emptyList() else null,
        declaredPermissions = full?.let { it.permissions?.size ?: 0 },
        components = if (componentsRead && full != null) appsComponents(full) else null,
        signing = full?.let { runCatching { appsSigning(it, sdk) }.getOrNull() },
        install = if (inBudget) appsInstall(pm, name, sdk) else null,
    )
}

private fun appsComponents(p: PackageInfo): AppsComponents {
    fun count(list: Array<out android.content.pm.ComponentInfo>?) = (list?.size ?: 0) to (list?.count { it.exported } ?: 0)
    val a = count(p.activities)
    val s = count(p.services)
    val r = count(p.receivers)
    val c = count(p.providers)
    return AppsComponents(a.first, a.second, s.first, s.second, r.first, r.second, c.first, c.second)
}

private fun appsInstall(pm: PackageManager, name: String, sdk: Int): AppsInstall? = runCatching {
    if (Build.VERSION.SDK_INT >= 30) {
        val i = pm.getInstallSourceInfo(name)
        AppsInstall(
            i.initiatingPackageName, i.installingPackageName, i.originatingPackageName,
            if (Build.VERSION.SDK_INT >= 34) i.updateOwnerPackageName else null,
            if (Build.VERSION.SDK_INT >= 33) i.packageSource else null,
        )
    } else {
        @Suppress("DEPRECATION")
        AppsInstall(null, pm.getInstallerPackageName(name), null, null, null)
    }
}.getOrNull()

private val subjectByHash = java.util.concurrent.ConcurrentHashMap<String, String>()

/** SHA-256 of each signing certificate, and the subject of the first. The certificate bytes never leave this function. */
@Suppress("DEPRECATION")
private fun appsSigning(p: PackageInfo, sdk: Int): AppsSigning {
    val signers: List<Signature>
    var multiple = false
    var history = 0
    if (Build.VERSION.SDK_INT >= 28) {
        val s = p.signingInfo
        signers = s?.apkContentsSigners?.toList().orEmpty()
        multiple = s?.hasMultipleSigners() == true
        history = if (s?.hasPastSigningCertificates() == true) s.signingCertificateHistory?.size ?: 0 else 0
    } else {
        signers = p.signatures?.toList().orEmpty()
        multiple = signers.size > 1
    }
    val hashes = signers.map { sig -> MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) } }
    // Most system apps share one of a few signing certificates, so each is parsed once, keyed by its hash.
    val subject = signers.firstOrNull()?.let { sig ->
        subjectByHash.computeIfAbsent(hashes.first()) {
            runCatching {
                val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(sig.toByteArray())) as X509Certificate
                cert.subjectX500Principal.name
            }.getOrDefault("")
        }.ifEmpty { null }
    }
    return AppsSigning(hashes, multiple, history > 1, history, subject)
}

/**
 * The permissions that any package requests and whose protection base level is dangerous. Only framework names are
 * looked up, and each distinct name once. A name that cannot be resolved is treated as not dangerous.
 */
@Suppress("DEPRECATION")
private fun appsDangerousPermissions(pm: PackageManager, packages: List<AppsPackage>): Set<String> {
    val names = packages.flatMap { it.requested.orEmpty() }.filter { it.startsWith("android.permission.") }.toSet()
    return names.filter { n ->
        runCatching { pm.getPermissionInfo(n, 0).protectionLevel and PermissionInfo.PROTECTION_MASK_BASE == PermissionInfo.PROTECTION_DANGEROUS }
            .getOrDefault(false)
    }.toSet()
}

@Suppress("DEPRECATION")
private fun appsVersionCode(info: PackageInfo, sdk: Int): Long = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
