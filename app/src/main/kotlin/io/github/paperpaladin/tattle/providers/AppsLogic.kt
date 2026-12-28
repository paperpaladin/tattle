// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale

// Pure logic for the apps tab: plain data classes for one package, flag decoding, histograms, name tables, the
// framework classifier and the text of each per-package row. No Context and no system call, so all of it is unit
// tested. Constants are inlined by the compiler, so a value that an older Android does not know still decodes.

/** What was counted in a package's manifest. Null counts mean the component flags were not read. */
data class AppsComponents(
    val activities: Int, val activitiesExported: Int,
    val services: Int, val servicesExported: Int,
    val receivers: Int, val receiversExported: Int,
    val providers: Int, val providersExported: Int,
)

data class AppsSigning(
    val sha256: List<String>,
    val multipleSigners: Boolean,
    val hasHistory: Boolean,
    val historyLength: Int,
    val subject: String?,
)

/** Install source. On Android 10 and earlier only [installing] exists, from getInstallerPackageName. */
data class AppsInstall(
    val initiating: String?,
    val installing: String?,
    val originating: String?,
    val updateOwner: String?,
    val packageSource: Int?,
)

/**
 * One installed package as the apps tab uses it. A null in the last six properties means that read was not made
 * or failed (the per-package binder call failed or the time budget was spent), which is different from an empty value.
 */
data class AppsPackage(
    val packageName: String,
    val label: String?,
    val versionName: String?,
    val versionCode: Long,
    val uid: Int,
    val enabled: Boolean,
    val enabledSetting: Int?,
    val category: Int,
    val targetSdk: Int,
    val minSdk: Int,
    val compileSdk: Int,
    val flags: Int,
    val firstInstall: Long,
    val lastUpdate: Long,
    val processName: String?,
    val sharedUserId: String?,
    val baseApk: String?,
    val splitNames: List<String>,
    val splitApks: List<String>,
    val nativeLibDir: String?,
    val archived: Boolean,
    val instant: Boolean,
    val requested: List<String>? = null,
    val requestedGranted: List<Boolean>? = null,
    val declaredPermissions: Int? = null,
    val components: AppsComponents? = null,
    val signing: AppsSigning? = null,
    val install: AppsInstall? = null,
) {
    fun has(flag: Int) = flags and flag != 0
    val isSystem get() = has(ApplicationInfo.FLAG_SYSTEM)
    val isUpdatedSystem get() = has(ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)
}

// ---- Flags ----

/** Every flag the sdk row shows, in order, with whether it is set. */
fun appsFlagList(flags: Int): List<Pair<String, Boolean>> = listOf(
    "system" to (flags and ApplicationInfo.FLAG_SYSTEM != 0),
    "updated system app" to (flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0),
    "debuggable" to (flags and ApplicationInfo.FLAG_DEBUGGABLE != 0),
    "test only" to (flags and ApplicationInfo.FLAG_TEST_ONLY != 0),
    "large heap" to (flags and ApplicationInfo.FLAG_LARGE_HEAP != 0),
    "backup allowed" to (flags and ApplicationInfo.FLAG_ALLOW_BACKUP != 0),
    "cleartext traffic allowed" to (flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC != 0),
    "has code" to (flags and ApplicationInfo.FLAG_HAS_CODE != 0),
    "on external storage" to (flags and ApplicationInfo.FLAG_EXTERNAL_STORAGE != 0),
    "stopped" to (flags and ApplicationInfo.FLAG_STOPPED != 0),
    "suspended" to (flags and ApplicationInfo.FLAG_SUSPENDED != 0),
    "installed for this user" to (flags and ApplicationInfo.FLAG_INSTALLED != 0),
)

fun appsFlagText(flags: Int): String = appsFlagList(flags).joinToString(", ") { (n, on) -> "$n ${if (on) "yes" else "no"}" }

// ---- Name tables ----

private fun appsUnknown(n: Int) = "unknown ($n)"

fun appsCategoryName(category: Int): String = when (category) {
    ApplicationInfo.CATEGORY_UNDEFINED -> "undefined"
    ApplicationInfo.CATEGORY_GAME -> "game"
    ApplicationInfo.CATEGORY_AUDIO -> "audio"
    ApplicationInfo.CATEGORY_VIDEO -> "video"
    ApplicationInfo.CATEGORY_IMAGE -> "image"
    ApplicationInfo.CATEGORY_SOCIAL -> "social"
    ApplicationInfo.CATEGORY_NEWS -> "news"
    ApplicationInfo.CATEGORY_MAPS -> "maps"
    ApplicationInfo.CATEGORY_PRODUCTIVITY -> "productivity"
    ApplicationInfo.CATEGORY_ACCESSIBILITY -> "accessibility"
    else -> appsUnknown(category)
}

fun appsEnabledName(setting: Int): String = when (setting) {
    PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> "default"
    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> "enabled"
    PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> "disabled"
    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER -> "disabled by the user"
    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> "disabled until used"
    else -> appsUnknown(setting)
}

/** InstallSourceInfo.getPackageSource() (API 33). */
fun appsPackageSourceName(source: Int): String = when (source) {
    PackageInstaller.PACKAGE_SOURCE_UNSPECIFIED -> "unspecified"
    PackageInstaller.PACKAGE_SOURCE_OTHER -> "other"
    PackageInstaller.PACKAGE_SOURCE_STORE -> "store"
    PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE -> "local file"
    PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE -> "downloaded file"
    else -> appsUnknown(source)
}


/**
 * UsageStatsManager standby buckets. The public constants are 10, 20, 30, 40 and 45 (restricted, API 30). The system
 * also reports 5 (exempted) and 50 (never used), which are hidden constants, so those two are named from the platform
 * source and not from the public reference.
 */
fun appsStandbyBucketName(bucket: Int): String = when (bucket) {
    5 -> "exempted"
    10 -> "active"
    20 -> "working set"
    30 -> "frequent"
    40 -> "rare"
    45 -> "restricted"
    50 -> "never used"
    else -> appsUnknown(bucket)
}

fun appsExitReasonName(reason: Int): String = when (reason) {
    ApplicationExitInfo.REASON_UNKNOWN -> "unknown"
    ApplicationExitInfo.REASON_EXIT_SELF -> "exited by itself"
    ApplicationExitInfo.REASON_SIGNALED -> "killed by a signal"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "killed for low memory"
    ApplicationExitInfo.REASON_CRASH -> "crash"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
    ApplicationExitInfo.REASON_ANR -> "not responding"
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to start"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission change"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive resource use"
    ApplicationExitInfo.REASON_USER_REQUESTED -> "user requested"
    ApplicationExitInfo.REASON_USER_STOPPED -> "user stopped"
    ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "dependency died"
    ApplicationExitInfo.REASON_OTHER -> "other"
    ApplicationExitInfo.REASON_FREEZER -> "frozen"
    ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "package state change"
    ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "package updated"
    ApplicationExitInfo.REASON_MEMORY_LIMITER -> "memory limit reached"
    ApplicationExitInfo.REASON_ANOMALY -> "anomaly"
    else -> appsUnknown(reason)
}

fun appsImportanceName(importance: Int): String = when (importance) {
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "foreground"
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "foreground service"
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_TOP_SLEEPING -> "top, sleeping"
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "visible"
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "perceptible"
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_CANT_SAVE_STATE -> "cannot save state"
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "service"
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED -> "cached"
    ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE -> "gone"
    else -> appsUnknown(importance)
}

// ---- Formatting ----

/** A moment as UTC to the second, or "not recorded" for zero. */
fun appsDate(millis: Long): String =
    if (millis <= 0) "not recorded" else Instant.ofEpochMilli(millis).truncatedTo(ChronoUnit.SECONDS).toString()

fun appsSize(bytes: Long): String = when {
    bytes < 1000 -> "$bytes B"
    bytes < 1_000_000 -> String.format(Locale.ROOT, "%.1f kB", bytes / 1e3)
    bytes < 1_000_000_000 -> String.format(Locale.ROOT, "%.1f MB", bytes / 1e6)
    else -> String.format(Locale.ROOT, "%.2f GB", bytes / 1e9)
}

/** "android.permission.CAMERA" becomes "CAMERA". Other namespaces keep their full name, since a short form would be ambiguous. */
fun appsShortPermission(name: String): String = name.removePrefix("android.permission.")

// ---- Histograms and counts ----

/** Counts the entries and lists them most common first, then by name. At most [limit] are named, the rest are summed. */
fun appsHistogram(items: List<String>, limit: Int = 40): String {
    val counts = items.groupingBy { it }.eachCount().entries.sortedWith(compareBy({ -it.value }, { it.key }))
    if (counts.isEmpty()) return "none"
    val shown = counts.take(limit).joinToString(", ") { "${it.key}: ${it.value}" }
    val rest = counts.drop(limit)
    return if (rest.isEmpty()) shown else "$shown, and ${rest.size} more entries covering ${rest.sumOf { it.value }} packages"
}

/**
 * How many packages target each API level, highest first, and how many target below [floor]. The floor is a
 * parameter because it is a store policy (Google Play's target API requirement), not a platform fact.
 */
fun appsTargetHistogram(targets: List<Int>, floor: Int): String {
    if (targets.isEmpty()) return "none"
    val byLevel = targets.groupingBy { it }.eachCount().toSortedMap(reverseOrder())
    val below = targets.count { it < floor }
    return byLevel.entries.joinToString(", ") { "API ${it.key}: ${it.value}" } + "; below API $floor: $below"
}

const val APPS_SIDELOADED = "sideloaded or unknown"
const val APPS_BUILT_IN = "built in"

/** The installing package of each app, with null named as sideloaded or unknown. */
fun appsInstallSourceHistogram(installers: List<String?>): String =
    appsHistogram(installers.map { it?.takeIf { n -> n.isNotBlank() } ?: APPS_SIDELOADED })

data class AppsCounts(
    val total: Int, val user: Int, val system: Int, val updatedSystem: Int,
    val enabled: Int, val disabled: Int, val debuggable: Int, val testOnly: Int,
    val allowBackup: Int, val cleartext: Int, val largeHeap: Int,
    val splitApks: Int, val instant: Int, val archived: Int, val stopped: Int,
    val sharedUserIds: Int, val distinctSharedUserIds: Int,
)

fun appsCounts(packages: List<AppsPackage>): AppsCounts {
    fun n(flag: Int) = packages.count { it.has(flag) }
    val shared = packages.mapNotNull { it.sharedUserId }
    return AppsCounts(
        total = packages.size,
        user = packages.count { !it.isSystem && !it.isUpdatedSystem },
        system = packages.count { it.isSystem },
        updatedSystem = packages.count { it.isUpdatedSystem },
        enabled = packages.count { it.enabled },
        disabled = packages.count { !it.enabled },
        debuggable = n(ApplicationInfo.FLAG_DEBUGGABLE),
        testOnly = n(ApplicationInfo.FLAG_TEST_ONLY),
        allowBackup = n(ApplicationInfo.FLAG_ALLOW_BACKUP),
        cleartext = n(ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC),
        largeHeap = n(ApplicationInfo.FLAG_LARGE_HEAP),
        splitApks = packages.count { it.splitApks.isNotEmpty() },
        instant = packages.count { it.instant },
        archived = packages.count { it.archived },
        stopped = n(ApplicationInfo.FLAG_STOPPED),
        sharedUserIds = shared.size,
        distinctSharedUserIds = shared.distinct().size,
    )
}

data class AppsPermissionStat(val name: String, val requested: Int, val granted: Int)

/** For each dangerous permission: how many packages request it and how many hold it. Most requested first. */
fun appsPermissionStats(packages: List<AppsPackage>, isDangerous: (String) -> Boolean): List<AppsPermissionStat> {
    val requested = HashMap<String, Int>()
    val granted = HashMap<String, Int>()
    for (p in packages) {
        val names = p.requested ?: continue
        val flags = p.requestedGranted
        names.forEachIndexed { i, name ->
            if (!isDangerous(name)) return@forEachIndexed
            requested.merge(name, 1, Int::plus)
            if (flags != null && flags.getOrNull(i) == true) granted.merge(name, 1, Int::plus)
        }
    }
    return requested.map { (n, r) -> AppsPermissionStat(n, r, granted[n] ?: 0) }
        .sortedWith(compareBy({ -it.requested }, { it.name }))
}

fun appsPermissionStatsText(stats: List<AppsPermissionStat>, limit: Int = 20): String =
    if (stats.isEmpty()) "none" else stats.take(limit).joinToString(", ") {
        "${appsShortPermission(it.name)} requested by ${it.requested}, held by ${it.granted}"
    }

// ---- Framework classifier ----

const val APPS_FLUTTER = "Flutter"
const val APPS_REACT_NATIVE = "React Native"
const val APPS_UNITY = "Unity"
const val APPS_XAMARIN = "Xamarin or .NET MAUI"
const val APPS_CORDOVA = "Cordova"
const val APPS_CAPACITOR = "Capacitor"
const val APPS_KOTLIN = "Kotlin"
const val APPS_COMPOSE = "Jetpack Compose"
const val APPS_GODOT = "Godot"
const val APPS_UNREAL = "Unreal Engine"
const val APPS_QT = "Qt"
const val APPS_NODE = "embedded Node.js or Chromium (Electron-like)"
const val APPS_NATIVESCRIPT = "NativeScript"
const val APPS_EXPO = "Expo"

/**
 * Names the frameworks that the given file names point to. The names are library file names, with or without their
 * directory, and APK entry names. Only names are examined, never contents. R8 and resource shrinking remove some
 * markers, so a missing name is not proof that a framework is absent. Matching is case-insensitive.
 *
 * Electron itself does not run on Android, so the Electron-like row means the closest real equivalents: an embedded
 * Node.js (nodejs-mobile, libnode.so) or an embedded Chromium (CEF, libcef.so).
 */
fun appsClassifyFrameworks(names: Collection<String>): List<String> {
    val found = LinkedHashSet<String>()
    for (raw in names) {
        val n = raw.lowercase(Locale.ROOT)
        val base = n.substringAfterLast('/')
        when {
            base == "libflutter.so" || base == "libapp.so" || n.startsWith("assets/flutter_assets/") -> found += APPS_FLUTTER
            base == "libreactnativejni.so" || base == "libhermes.so" || base == "libjsc.so" || base == "libreactnative.so" ||
                n == "assets/index.android.bundle" -> found += APPS_REACT_NATIVE
            base == "libunity.so" || base == "libil2cpp.so" || n.startsWith("assets/bin/data/") -> found += APPS_UNITY
            base == "libmonodroid.so" || base == "libmonosgen-2.0.so" || base == "libxamarin-app.so" ||
                n.startsWith("assemblies/") -> found += APPS_XAMARIN
            n.startsWith("assets/www/") -> found += APPS_CORDOVA
            base == "capacitor.config.json" || n.startsWith("assets/public/") -> found += APPS_CAPACITOR
            base == "libgodot_android.so" || base == "libgodot.so" -> found += APPS_GODOT
            base == "libunreal.so" || base == "libue4.so" || base == "libue5.so" -> found += APPS_UNREAL
            base.startsWith("libqt5") || base.startsWith("libqt6") -> found += APPS_QT
            base == "libnode.so" || base == "libcef.so" -> found += APPS_NODE
            base == "libnativescript.so" -> found += APPS_NATIVESCRIPT
        }
        // These can match on top of one of the rows above, so they are tested on their own.
        if (n.startsWith("kotlin/") || n.endsWith(".kotlin_module")) found += APPS_KOTLIN
        if (n.startsWith("meta-inf/") && n.contains("androidx.compose")) found += APPS_COMPOSE
        if (n.contains("expo-modules") || n.contains("expo.modules")) found += APPS_EXPO
    }
    return found.toList()
}

/** ABI names from entries like "lib/arm64-v8a/libx.so", and from split names such as "config.arm64_v8a". */
fun appsAbisFromNames(entryNames: Collection<String>): List<String> {
    val abis = sortedSetOf<String>()
    for (n in entryNames) {
        if (!n.startsWith("lib/")) continue
        val rest = n.removePrefix("lib/")
        if (rest.count { it == '/' } >= 1) abis += rest.substringBefore('/')
    }
    return abis.toList()
}

private val appsSplitAbis = mapOf(
    "arm64_v8a" to "arm64-v8a", "armeabi_v7a" to "armeabi-v7a", "x86_64" to "x86_64", "x86" to "x86", "armeabi" to "armeabi",
)

fun appsAbisFromSplitNames(splitNames: Collection<String>): List<String> =
    splitNames.mapNotNull { s -> appsSplitAbis[s.removePrefix("config.")] }.distinct().sorted()

/** What the file scan of one package found. [skipped] is the reason nothing was examined, or null. */
data class AppsFileScan(
    val skipped: String? = null,
    val libDirEntries: List<String>? = null,
    val libDirError: String? = null,
    val abis: List<String> = emptyList(),
    val frameworks: List<String> = emptyList(),
    val entriesSeen: Int = 0,
    val truncated: Boolean = false,
    val zipError: String? = null,
)

/** The framework row, including what was and was not looked at. */
fun appsFrameworkText(scan: AppsFileScan?): String {
    if (scan == null) return "not examined"
    scan.skipped?.let { return it }
    val found = if (scan.frameworks.isEmpty()) "none recognised" else scan.frameworks.joinToString(", ")
    val notes = buildList {
        if (scan.truncated) add("stopped after ${scan.entriesSeen} entries or the time limit, so the list may be incomplete")
        scan.zipError?.let { add("APK entries not read: $it") }
        if (scan.zipError == null) add("${scan.entriesSeen} entry names read")
    }
    return "$found (${notes.joinToString("; ")})"
}

// ---- Row texts ----

fun appsIdentityText(p: AppsPackage): String = listOf(
    "label ${p.label ?: "not read, time budget spent"}",
    "package ${p.packageName}",
    "version ${p.versionName ?: "none"} (code ${p.versionCode})",
    "uid ${p.uid}",
    "state ${if (p.enabled) "enabled" else "disabled"}" + (p.enabledSetting?.let { " (setting: ${appsEnabledName(it)})" } ?: ""),
    "category ${appsCategoryName(p.category)}",
).joinToString("; ")

fun appsSdkText(p: AppsPackage): String {
    val compile = if (p.compileSdk > 0) p.compileSdk.toString() else "not published by this app or not public before API 31"
    return "target ${p.targetSdk}, min ${p.minSdk}, compile $compile; " + appsFlagText(p.flags) + "; archived ${if (p.archived) "yes" else "no"}"
}

fun appsTimesText(p: AppsPackage): String = "first installed ${appsDate(p.firstInstall)}; last updated ${appsDate(p.lastUpdate)}"

fun appsSourceText(i: AppsInstall?, sdk: Int): String {
    if (i == null) return "not read"
    fun n(v: String?) = v ?: "none"
    return if (sdk >= 30) {
        "initiating ${n(i.initiating)}; installing ${n(i.installing)}; originating ${n(i.originating)}" +
            (if (sdk >= 34) "; update owner ${n(i.updateOwner)}" else "; update owner needs Android 14") +
            (if (sdk >= 33) "; package source ${i.packageSource?.let(::appsPackageSourceName) ?: "not read"}" else "; package source needs Android 13")
    } else {
        "installer ${n(i.installing)} (getInstallerPackageName; the three-way split needs Android 11)"
    }
}

fun appsSigningText(s: AppsSigning?): String {
    if (s == null) return "not read"
    val certs = if (s.sha256.isEmpty()) "no certificate returned" else "SHA-256 ${s.sha256.joinToString(", ")}"
    return "$certs; multiple signers ${if (s.multipleSigners) "yes" else "no"}; " +
        (if (s.hasHistory) "rotation history of ${s.historyLength} certificates" else "no rotation history") +
        "; subject ${s.subject ?: "not read"}"
}

fun appsFilesText(p: AppsPackage, scan: AppsFileScan?, baseSize: Long?, splitTotal: Long?): String {
    val base = (p.baseApk ?: "none") + (baseSize?.let { " (${appsSize(it)})" } ?: " (size not readable)")
    val splits = if (p.splitApks.isEmpty()) "no split APKs" else
        "${p.splitApks.size} split APKs (${p.splitNames.joinToString(", ").ifEmpty { "names not given" }}), total " +
            (splitTotal?.let(::appsSize) ?: "size not readable")
    val lib = p.nativeLibDir ?: "none"
    val libs = when {
        scan?.libDirEntries != null -> if (scan.libDirEntries.isEmpty()) "empty (libraries are read from the APK)" else scan.libDirEntries.joinToString(", ")
        scan?.libDirError != null -> "not readable: ${scan.libDirError}"
        else -> "not examined"
    }
    val abis = (scan?.abis.orEmpty() + appsAbisFromSplitNames(p.splitNames)).distinct().sorted()
    return "base APK $base; $splits; native library directory $lib, contents $libs; " +
        "ABIs ${abis.joinToString(", ").ifEmpty { "none found" }}; data directory is private to the app and was not read"
}

fun appsPermissionsText(p: AppsPackage, isDangerous: (String) -> Boolean): String {
    val req = p.requested ?: return "not read"
    val flags = p.requestedGranted.orEmpty()
    val granted = req.indices.count { flags.getOrNull(it) == true }
    val dangerousHeld = req.filterIndexed { i, n -> flags.getOrNull(i) == true && isDangerous(n) }.map(::appsShortPermission)
    return "requested ${req.size}; granted $granted; dangerous held ${dangerousHeld.joinToString(", ").ifEmpty { "none" }}; " +
        "declared by this app ${p.declaredPermissions ?: "not read"}"
}

fun appsComponentsText(p: AppsPackage): String {
    val c = p.components
    val counts = if (c == null) "components: not read, too large or time budget spent" else
        "activities ${c.activities} (${c.activitiesExported} exported), services ${c.services} (${c.servicesExported} exported), " +
            "receivers ${c.receivers} (${c.receiversExported} exported), providers ${c.providers} (${c.providersExported} exported)"
    val proc = p.processName?.takeIf { it != p.packageName }?.let { "; process $it" } ?: ""
    return "$counts; shared user id ${p.sharedUserId ?: "none"}$proc"
}

// ---- Usage ----

/** "1 h 20 min", "5 min" or "40 s". */
fun appsDuration(millis: Long): String {
    val s = millis / 1000
    return when {
        s >= 3600 -> "${s / 3600} h ${(s % 3600) / 60} min"
        s >= 60 -> "${s / 60} min"
        else -> "$s s"
    }
}

/** The [limit] largest positive values, largest first, each as "name value". Ties are ordered by name. */
fun appsTop(entries: List<Pair<String, Long>>, limit: Int = 20, format: (Long) -> String): String {
    val top = entries.filter { it.second > 0 }.sortedWith(compareBy({ -it.second }, { it.first })).take(limit)
    return if (top.isEmpty()) "none" else top.joinToString(", ") { "${it.first} ${format(it.second)}" }
}
