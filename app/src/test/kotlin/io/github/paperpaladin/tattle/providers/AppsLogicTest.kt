// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.app.ApplicationExitInfo
import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppsLogicTest {
    private fun pkg(
        name: String = "a.b",
        flags: Int = ApplicationInfo.FLAG_INSTALLED,
        target: Int = 35,
        enabled: Boolean = true,
        shared: String? = null,
        requested: List<String>? = null,
        granted: List<Boolean>? = null,
        splits: List<String> = emptyList(),
    ) = AppsPackage(
        packageName = name, label = "A", versionName = "1.0", versionCode = 7, uid = 10123, enabled = enabled, enabledSetting = 0,
        category = ApplicationInfo.CATEGORY_UNDEFINED, targetSdk = target, minSdk = 26, compileSdk = 35, flags = flags,
        firstInstall = 0, lastUpdate = 1_700_000_000_000, processName = name, sharedUserId = shared, baseApk = "/data/app/x/base.apk",
        splitNames = splits, splitApks = splits.map { "/data/app/x/split_$it.apk" }, nativeLibDir = "/data/app/x/lib/arm64",
        archived = false, instant = false, requested = requested, requestedGranted = granted,
    )

    @Test fun flagsAreDecoded() {
        val flags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_DEBUGGABLE or ApplicationInfo.FLAG_ALLOW_BACKUP
        val on = appsFlagList(flags).filter { it.second }.map { it.first }
        assertEquals(listOf("system", "debuggable", "backup allowed"), on)
        assertTrue(appsFlagText(0).contains("system no"))
    }

    @Test fun countsFromPlainData() {
        val list = listOf(
            pkg("a", flags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_STOPPED),
            pkg("b", flags = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP, enabled = false),
            pkg("c", flags = ApplicationInfo.FLAG_DEBUGGABLE, shared = "x.shared", splits = listOf("config.arm64_v8a")),
            pkg("d", shared = "x.shared"),
        )
        val c = appsCounts(list)
        assertEquals(4, c.total)
        assertEquals(2, c.user)
        assertEquals(2, c.system)
        assertEquals(1, c.updatedSystem)
        assertEquals(3, c.enabled)
        assertEquals(1, c.disabled)
        assertEquals(1, c.debuggable)
        assertEquals(1, c.stopped)
        assertEquals(1, c.splitApks)
        assertEquals(2, c.sharedUserIds)
        assertEquals(1, c.distinctSharedUserIds)
    }

    @Test fun targetHistogram() {
        assertEquals("API 35: 2, API 33: 1, API 23: 1; below API 35: 2", appsTargetHistogram(listOf(35, 33, 35, 23), 35))
        assertEquals("none", appsTargetHistogram(emptyList(), 35))
    }

    @Test fun installSourceHistogram() {
        val text = appsInstallSourceHistogram(listOf("com.android.vending", null, "org.fdroid.fdroid", "com.android.vending", ""))
        assertEquals("com.android.vending: 2, sideloaded or unknown: 2, org.fdroid.fdroid: 1", text)
    }

    @Test fun histogramCapsTheNamedEntries() {
        val text = appsHistogram(listOf("a", "a", "b", "c"), limit = 1)
        assertEquals("a: 2, and 2 more entries covering 2 packages", text)
    }

    @Test fun permissionStats() {
        val dangerous = setOf("android.permission.CAMERA", "android.permission.RECORD_AUDIO")
        val list = listOf(
            pkg("a", requested = listOf("android.permission.CAMERA", "android.permission.INTERNET"), granted = listOf(true, true)),
            pkg("b", requested = listOf("android.permission.CAMERA", "android.permission.RECORD_AUDIO"), granted = listOf(false, true)),
            pkg("c", requested = null),
        )
        val stats = appsPermissionStats(list) { it in dangerous }
        assertEquals(
            listOf(AppsPermissionStat("android.permission.CAMERA", 2, 1), AppsPermissionStat("android.permission.RECORD_AUDIO", 1, 1)),
            stats,
        )
        assertEquals("CAMERA requested by 2, held by 1", appsPermissionStatsText(stats, 1))
        assertEquals("none", appsPermissionStatsText(emptyList()))
    }

    @Test fun shortPermissionNames() {
        assertEquals("CAMERA", appsShortPermission("android.permission.CAMERA"))
        assertEquals("com.google.android.gms.permission.AD_ID", appsShortPermission("com.google.android.gms.permission.AD_ID"))
    }

    @Test fun permissionRow() {
        val p = pkg(
            requested = listOf("android.permission.CAMERA", "android.permission.INTERNET", "android.permission.RECORD_AUDIO"),
            granted = listOf(true, true, false),
        )
        val text = appsPermissionsText(p) { it.endsWith("CAMERA") || it.endsWith("RECORD_AUDIO") }
        assertEquals("requested 3; granted 2; dangerous held CAMERA; declared by this app not read", text)
        assertEquals("not read", appsPermissionsText(pkg(requested = null)) { false })
    }

    @Test fun nameTables() {
        assertEquals("store", appsPackageSourceName(2))
        assertEquals("unknown (9)", appsPackageSourceName(9))
        assertEquals("active", appsStandbyBucketName(10))
        assertEquals("restricted", appsStandbyBucketName(45))
        assertEquals("never used", appsStandbyBucketName(50))
        assertEquals("crash", appsExitReasonName(ApplicationExitInfo.REASON_CRASH))
        assertEquals("killed for low memory", appsExitReasonName(ApplicationExitInfo.REASON_LOW_MEMORY))
        assertEquals("unknown (999)", appsExitReasonName(999))
        assertEquals("game", appsCategoryName(ApplicationInfo.CATEGORY_GAME))
        assertEquals("undefined", appsCategoryName(-1))
        assertEquals("cached", appsImportanceName(400))
    }

    @Test fun frameworkClassifier() {
        assertEquals(listOf(APPS_FLUTTER), appsClassifyFrameworks(listOf("lib/arm64-v8a/libflutter.so", "lib/arm64-v8a/libapp.so")))
        assertEquals(listOf(APPS_REACT_NATIVE), appsClassifyFrameworks(listOf("lib/x86/libhermes.so", "assets/index.android.bundle")))
        assertEquals(listOf(APPS_UNITY), appsClassifyFrameworks(listOf("libil2cpp.so")))
        assertEquals(listOf(APPS_XAMARIN), appsClassifyFrameworks(listOf("assemblies/Mono.Android.dll")))
        assertEquals(listOf(APPS_CORDOVA), appsClassifyFrameworks(listOf("assets/www/index.html")))
        assertEquals(listOf(APPS_CAPACITOR), appsClassifyFrameworks(listOf("assets/capacitor.config.json")))
        assertEquals(listOf(APPS_GODOT), appsClassifyFrameworks(listOf("lib/arm64-v8a/libgodot_android.so")))
        assertEquals(listOf(APPS_UNREAL), appsClassifyFrameworks(listOf("lib/arm64-v8a/libUnreal.so")))
        assertEquals(listOf(APPS_QT), appsClassifyFrameworks(listOf("lib/arm64-v8a/libQt6Core_arm64-v8a.so")))
        assertEquals(listOf(APPS_NODE), appsClassifyFrameworks(listOf("lib/arm64-v8a/libnode.so")))
        assertEquals(listOf(APPS_NATIVESCRIPT), appsClassifyFrameworks(listOf("lib/arm64-v8a/libNativeScript.so")))
        assertEquals(
            listOf(APPS_KOTLIN, APPS_COMPOSE),
            appsClassifyFrameworks(listOf("kotlin/kotlin.kotlin_builtins", "META-INF/androidx.compose.runtime_runtime.version")),
        )
        assertEquals(listOf(APPS_KOTLIN), appsClassifyFrameworks(listOf("META-INF/app_release.kotlin_module")))
        assertEquals(listOf(APPS_EXPO), appsClassifyFrameworks(listOf("META-INF/expo-modules-core_release.version")))
    }

    @Test fun classifierIgnoresOrdinaryNames() {
        val names = listOf("classes.dex", "AndroidManifest.xml", "res/layout/a.xml", "lib/arm64-v8a/libfoo.so")
        assertTrue(appsClassifyFrameworks(names).isEmpty())
    }

    @Test fun abis() {
        val names = listOf("lib/x86/a.so", "lib/arm64-v8a/b.so", "lib/arm64-v8a/c.so", "lib/readme")
        assertEquals(listOf("arm64-v8a", "x86"), appsAbisFromNames(names))
        assertEquals(listOf("arm64-v8a"), appsAbisFromSplitNames(listOf("config.arm64_v8a", "config.en")))
    }

    @Test fun frameworkText() {
        assertEquals("not examined, time budget spent", appsFrameworkText(AppsFileScan(skipped = "not examined, time budget spent")))
        assertEquals("none recognised (12 entry names read)", appsFrameworkText(AppsFileScan(entriesSeen = 12)))
        val cut = appsFrameworkText(AppsFileScan(frameworks = listOf(APPS_FLUTTER), entriesSeen = 5, truncated = true))
        assertTrue(cut.contains("incomplete"))
    }

    @Test fun sourceText() {
        val i = AppsInstall("com.a", "com.android.vending", null, "com.android.vending", 2)
        assertEquals(
            "initiating com.a; installing com.android.vending; originating none; update owner com.android.vending; package source store",
            appsSourceText(i, 34),
        )
        assertEquals("installer com.android.vending (getInstallerPackageName; the three-way split needs Android 11)", appsSourceText(i, 29))
        assertEquals("not read", appsSourceText(null, 34))
    }

    @Test fun rowsHandleMissingReads() {
        val p = pkg()
        assertTrue(appsComponentsText(p).startsWith("components: not read"))
        assertEquals("not read", appsSigningText(null))
        assertEquals("first installed not recorded; last updated 2023-11-14T22:13:20Z", appsTimesText(p))
        assertTrue(appsFilesText(p, null, null, null).contains("data directory is private"))
        assertFalse(appsIdentityText(p).contains("time budget"))
    }

    @Test fun durationsAndTop() {
        assertEquals("1 h 20 min", appsDuration(4_800_000))
        assertEquals("5 min", appsDuration(300_000))
        assertEquals("40 s", appsDuration(40_000))
        val entries = listOf("b" to 5L, "a" to 5L, "c" to 9L, "z" to 0L)
        assertEquals("c 9 s, a 5 s", appsTop(entries, 2) { "$it s" })
        assertEquals("none", appsTop(emptyList()) { "$it" })
    }

    @Test fun sizes() {
        assertEquals("999 B", appsSize(999))
        assertEquals("12.3 MB", appsSize(12_300_000))
    }

    @Test
    fun parallelMapKeepsTheOrderOfTheInput() {
        val items = (1..50).toList()
        assertEquals(items.map { it * 2 }, appsParallelMap(items) { Thread.sleep((50 - it).toLong() % 3); it * 2 })
    }

    @Test
    fun parallelMapStopsTheQueuedReadsWhenOneFails() {
        val ran = java.util.concurrent.atomic.AtomicInteger()
        val failed = runCatching {
            appsParallelMap((0..99).toList(), threads = 1) { if (it == 0) error("boom") else { ran.incrementAndGet(); Thread.sleep(20) } }
        }.isFailure
        Thread.sleep(300)
        assertEquals(true, failed)
        assertEquals(true, ran.get() <= 2)
    }
}
