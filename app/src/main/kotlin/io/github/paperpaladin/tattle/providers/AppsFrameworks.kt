// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.os.SystemClock
import java.io.File
import java.util.zip.ZipFile

/** Time for the whole framework scan. Packages not reached when it runs out are shown as not examined. */
internal const val APPS_SCAN_TOTAL_MS = 5000L

/** Time for one package. It is checked every few hundred entries, so opening a very large APK can still overrun it. */
internal const val APPS_SCAN_PER_PACKAGE_MS = 150L

/** An APK larger than this is not opened. */
internal const val APPS_SCAN_MAX_APK_BYTES = 300L * 1024 * 1024

/** Entry names read from one APK, at most. */
internal const val APPS_SCAN_MAX_ENTRIES = 30_000

private const val APPS_SCAN_MAX_LIB_NAMES = 40

/**
 * Reads file names only: the entries of each readable base APK (java.util.zip.ZipFile, closed after use, nothing
 * extracted and no entry opened) and the listing of the native library directory. Other apps' files under /data/app are
 * often readable but the system may refuse, which is recorded per package. User apps are scanned first, since they say
 * more about the person than the preinstalled ones, then the rest in package order.
 */
internal fun appsScanFiles(packages: List<AppsPackage>): Map<String, AppsFileScan> {
    val started = SystemClock.elapsedRealtime()
    val ordered = packages.sortedWith(compareBy({ it.isSystem || it.isUpdatedSystem }, { it.packageName }))
    val scans = appsParallelMap(ordered) { p ->
        if (SystemClock.elapsedRealtime() - started >= APPS_SCAN_TOTAL_MS) {
            AppsFileScan(skipped = "not examined, time budget spent")
        } else {
            try {
                appsScanOne(p)
            } catch (t: Throwable) {
                AppsFileScan(skipped = "not examined: $t")
            }
        }
    }
    return ordered.indices.associate { ordered[it].packageName to scans[it] }
}

private fun appsScanOne(p: AppsPackage): AppsFileScan {
    val deadline = SystemClock.elapsedRealtime() + APPS_SCAN_PER_PACKAGE_MS
    val names = ArrayList<String>()
    var libEntries: List<String>? = null
    var libError: String? = null
    p.nativeLibDir?.let { dir ->
        try {
            val listing = File(dir).list()
            if (listing == null) libError = "directory not listable" else libEntries = listing.sorted().take(APPS_SCAN_MAX_LIB_NAMES).also { names += it }
        } catch (t: Throwable) {
            libError = t.toString()
        }
    }
    var zipError: String? = null
    var truncated = false
    val apk = p.baseApk?.let(::File)
    if (apk == null) {
        zipError = "no base APK path"
    } else if (apk.length() > APPS_SCAN_MAX_APK_BYTES) {
        zipError = "APK over ${APPS_SCAN_MAX_APK_BYTES / (1024 * 1024)} MiB, not opened"
    } else {
        try {
            ZipFile(apk).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    names += entries.nextElement().name
                    if (names.size >= APPS_SCAN_MAX_ENTRIES) {
                        truncated = true
                        break
                    }
                    if (names.size % 256 == 0 && SystemClock.elapsedRealtime() >= deadline) {
                        truncated = true
                        break
                    }
                }
            }
        } catch (t: Throwable) {
            zipError = t.toString()
        }
    }
    return AppsFileScan(
        libDirEntries = libEntries,
        libDirError = libError,
        abis = appsAbisFromNames(names),
        frameworks = appsClassifyFrameworks(names),
        entriesSeen = names.size,
        truncated = truncated,
        zipError = zipError,
    )
}
