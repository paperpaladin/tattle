// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Paint
import android.icu.lang.UCharacter
import android.icu.util.LocaleData
import android.icu.util.VersionInfo
import android.os.Build
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.system.Os
import android.system.OsConstants
import android.webkit.WebSettings
import android.webkit.WebView
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.io.File
import java.time.Instant
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Tab 2, system and software. Nothing here needs a permission. The API levels were checked
 * against the developer.android.com reference and the SDK's api-versions.xml in December 2026.
 */
fun systemFields(context: Context): List<Field> {
    // One getprop run serves every property row. If it fails, each row shows that failure.
    val props = runCatching { SystemParsers.parseGetprop(systemExec("getprop")) }
    return versionFields(context, props) +
        kernelFields(context) +
        runtimeFields(context) +
        webViewFields(context) +
        systemSecurityFields(context) +
        partitionFields(context, props) +
        uptimeFields(context) +
        rootFields(context, props) +
        systemPackageFields(context) +
        systemFileFields(context)
}

internal fun systemExec(vararg command: String): String {
    val process = ProcessBuilder(*command).redirectErrorStream(true).start()
    val output = process.inputStream.bufferedReader().use { it.readText() }
    // The error text is merged into the output, so a failed command's message would otherwise read as its answer,
    // for example getenforce's "Permission denied" shown as the SELinux mode.
    val code = process.waitFor()
    if (code != 0) throw java.io.IOException("${command.joinToString(" ")} exited with $code: ${output.trim().take(200)}")
    return output
}

internal fun entryCount(context: Context, n: Int): String = context.resources.getQuantityString(R.plurals.entry_count, n, n)

// getprop leaves out a property that SELinux hides from apps, so "not set" and "hidden" look the same.
private fun propField(id: String, label: String, key: String, props: Result<Map<String, String>>): Field =
    field(id, label, "getprop $key") {
        props.getOrThrow()[key] ?: FieldValue.Unavailable("not set, or hidden from apps")
    }

private const val MODULE_METADATA = "com.google.android.modulemetadata"

private fun versionFields(context: Context, props: Result<Map<String, String>>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val pm = context.packageManager
    return listOf(
        field("system.version.release", s(R.string.sys_android_version), "Build.VERSION.RELEASE") { Build.VERSION.RELEASE },
        field("system.version.sdk", s(R.string.sys_api_level), "Build.VERSION.SDK_INT") { Build.VERSION.SDK_INT },
        field("system.version.security_patch", s(R.string.sys_patch_os), "Build.VERSION.SECURITY_PATCH") {
            Build.VERSION.SECURITY_PATCH
        },
        propField("system.version.vendor_security_patch", s(R.string.sys_patch_vendor), "ro.vendor.build.security_patch", props),
        // There is no documented property for the boot image patch level. It comes from key
        // attestation, which the attestation rows read. This row lists every property whose
        // name ends in security_patch, so an OEM-specific boot property shows up if one exists.
        field("system.version.security_patch_props", s(R.string.sys_patch_props), "getprop | grep security_patch") {
            props.getOrThrow().filterKeys { it.endsWith("security_patch") }.map { "${it.key}=${it.value}" }.sorted()
        },
        // Package visibility: an app that targets API 30 or later only sees this package with
        // a <queries> entry or QUERY_ALL_PACKAGES. Without either, a hidden package and an
        // absent one both throw NameNotFoundException.
        field(
            "system.play_system_update", s(R.string.sys_play_system_update),
            "PackageManager.getPackageInfo(\"$MODULE_METADATA\").versionName",
        ) {
            try {
                pm.getPackageInfo(MODULE_METADATA, 0).versionName
            } catch (e: PackageManager.NameNotFoundException) {
                FieldValue.Unavailable(context.getString(R.string.na_not_present_or_not_visible, e))
            }
        },
    )
}

private fun kernelFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val uname = runCatching { Os.uname() }
    return listOf(
        field("kernel.uname.sysname", s(R.string.sys_uname_sysname), "Os.uname().sysname") { uname.getOrThrow().sysname },
        field("kernel.uname.nodename", s(R.string.sys_uname_nodename), "Os.uname().nodename", sensitive = true) { uname.getOrThrow().nodename },
        field("kernel.uname.release", s(R.string.sys_uname_release), "Os.uname().release") { uname.getOrThrow().release },
        field("kernel.uname.version", s(R.string.sys_uname_version), "Os.uname().version") { uname.getOrThrow().version },
        field("kernel.uname.machine", s(R.string.sys_uname_machine), "Os.uname().machine") { uname.getOrThrow().machine },
        field("kernel.os_version", s(R.string.sys_os_version), "System.getProperty(\"os.version\")") {
            System.getProperty("os.version")
        },
        field("kernel.page_size", s(R.string.sys_page_size), "Os.sysconf(_SC_PAGESIZE)") {
            SystemParsers.pageSizeText(Os.sysconf(OsConstants._SC_PAGESIZE))
        },
        field("kernel.clk_tck", s(R.string.sys_clk_tck), "Os.sysconf(_SC_CLK_TCK)") { Os.sysconf(OsConstants._SC_CLK_TCK) },
    )
}

private fun runtimeFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    var properties = emptyList<Pair<String, String>>()
    val summary = field("runtime.properties", s(R.string.sys_java_properties), "System.getProperties()") {
        val all = System.getProperties()
        properties = all.stringPropertyNames().sorted().map { it to all.getProperty(it).orEmpty() }
        entryCount(context, properties.size)
    }
    return listOf(summary) +
        properties.map { (key, value) ->
            // line.separator is a bare newline, so control characters are shown escaped.
            field("runtime.property.$key", key, "System.getProperty(\"$key\")") {
                value.replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")
            }
        } +
        listOf(
            field("runtime.icu", s(R.string.sys_icu), "android.icu.util.VersionInfo.ICU_VERSION") { VersionInfo.ICU_VERSION },
            field("runtime.unicode", s(R.string.sys_unicode), "android.icu.lang.UCharacter.getUnicodeVersion()") {
                UCharacter.getUnicodeVersion()
            },
            field("runtime.cldr", s(R.string.sys_cldr), "android.icu.util.LocaleData.getCLDRVersion()", minSdk = 28) {
                LocaleData.getCLDRVersion()
            },
            field("runtime.tzdata", s(R.string.sys_tzdata), "android.icu.util.TimeZone.getTZDataVersion()") {
                android.icu.util.TimeZone.getTZDataVersion()
            },
            // hasGlyph answers for the default typeface. One sample emoji stands for each Emoji version.
            field("runtime.emoji", s(R.string.sys_emoji), "Paint.hasGlyph()") {
                val paint = Paint()
                SystemParsers.emojiLevel { paint.hasGlyph(it) }
            },
        )
}

private fun webViewFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    // Does not load WebView. Returns the package that would be used, or null if there is none.
    val pkg = runCatching { WebView.getCurrentWebViewPackage() }
    return listOf(
        field("webview.package", s(R.string.sys_webview_package), "WebView.getCurrentWebViewPackage().packageName") {
            pkg.getOrThrow()?.packageName ?: FieldValue.Unavailable(context.getString(R.string.na_no_webview_package))
        },
        field("webview.version", s(R.string.sys_webview_version), "WebView.getCurrentWebViewPackage().versionName") {
            pkg.getOrThrow()?.versionName ?: FieldValue.Unavailable(context.getString(R.string.na_no_webview_package))
        },
        // The reference states no thread requirement, but this call loads the WebView provider
        // into the process, which can take seconds, and off the main thread Chromium may wait
        // for the main looper. On the main thread it is called directly. On any other thread
        // it runs on a worker with a 10 second limit, so a stall is shown as a timeout.
        field("webview.user_agent", s(R.string.sys_webview_user_agent), "WebSettings.getDefaultUserAgent()") {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                WebSettings.getDefaultUserAgent(context)
            } else {
                val worker = Executors.newSingleThreadExecutor()
                try {
                    worker.submit(Callable { WebSettings.getDefaultUserAgent(context) }).get(10, TimeUnit.SECONDS)
                } finally {
                    worker.shutdownNow()
                }
            }
        },
    )
}

private fun partitionFields(context: Context, props: Result<Map<String, String>>): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        propField("partitions.treble", s(R.string.sys_treble), "ro.treble.enabled", props),
        propField("partitions.vndk", s(R.string.sys_vndk), "ro.vndk.version", props),
        propField("partitions.ab_update", s(R.string.sys_ab_update), "ro.build.ab_update", props),
        propField("partitions.slot_suffix", s(R.string.sys_slot_suffix), "ro.boot.slot_suffix", props),
        propField("partitions.virtual_ab", s(R.string.sys_virtual_ab), "ro.virtual_ab.enabled", props),
        propField("partitions.dynamic", s(R.string.sys_dynamic_partitions), "ro.boot.dynamic_partitions", props),
        // Two GSI hints. The first is set while a Dynamic System Update image is running.
        // The second shows a system image built for a different device than the vendor image,
        // which is what a flashed generic system image looks like.
        propField("partitions.gsi_running", s(R.string.sys_gsi_running), "ro.gsid.image_running", props),
        field(
            "partitions.system_vs_vendor", s(R.string.sys_system_vs_vendor),
            "getprop ro.product.system.device, ro.product.vendor.device",
        ) {
            val map = props.getOrThrow()
            "system=${map["ro.product.system.device"] ?: "not set"}, vendor=${map["ro.product.vendor.device"] ?: "not set"}"
        },
        propField("partitions.zygote", s(R.string.sys_zygote), "ro.zygote", props),
        field("partitions.abis_32", s(R.string.sys_abis_32), "Build.SUPPORTED_32_BIT_ABIS") {
            Build.SUPPORTED_32_BIT_ABIS.let { if (it.isEmpty()) "none, 32-bit apps cannot run" else it.joinToString(", ") }
        },
        field("partitions.process_64", s(R.string.sys_process_64), "Process.is64Bit()") { Process.is64Bit() },
    )
}

private fun uptimeFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val elapsed = SystemClock.elapsedRealtime()
    val awake = SystemClock.uptimeMillis()
    fun duration(ms: Long) = "${SystemParsers.formatDuration(ms)} ($ms ms)"
    return listOf(
        field("uptime.elapsed", s(R.string.sys_uptime_elapsed), "SystemClock.elapsedRealtime()") { duration(elapsed) },
        field("uptime.awake", s(R.string.sys_uptime_awake), "SystemClock.uptimeMillis()") { duration(awake) },
        field(
            "uptime.deep_sleep", s(R.string.sys_uptime_deep_sleep),
            "SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()",
        ) { duration(SystemParsers.deepSleepMillis(elapsed, awake)) },
        // Boot time to the millisecond is the same for every app until the next reboot.
        field(
            "uptime.boot_time", s(R.string.sys_boot_time),
            "System.currentTimeMillis() - SystemClock.elapsedRealtime()", stability = Stability.PER_BOOT,
        ) { Instant.ofEpochMilli(SystemParsers.bootTimeMillis(System.currentTimeMillis(), elapsed)) },
        field(
            // A counter that rises on every boot, so it is the same only within one boot.
            "uptime.boot_count", s(R.string.sys_boot_count), "Settings.Global.BOOT_COUNT",
            stability = Stability.PER_BOOT,
        ) { Settings.Global.getString(context.contentResolver, Settings.Global.BOOT_COUNT) },
        field("uptime.proc_uptime", s(R.string.sys_proc_uptime), "/proc/uptime") {
            val text = File("/proc/uptime").readText().trim()
            SystemParsers.parseProcUptime(text)?.let { (up, idle) -> "up $up s, idle $idle s summed over all cores" } ?: text
        },
        field(
            "uptime.boot_id", s(R.string.sys_boot_id), "/proc/sys/kernel/random/boot_id",
            stability = Stability.PER_BOOT, sensitive = true,
        ) { File("/proc/sys/kernel/random/boot_id").readText().trim() },
    )
}

private val SU_DIRECTORIES = listOf(
    "/system/bin", "/system/xbin", "/system/sbin", "/sbin", "/su/bin", "/vendor/bin", "/product/bin",
    "/system/bin/.ext", "/data/local", "/data/local/bin", "/data/local/xbin", "/debug_ramdisk",
)

private val MAGISK_PATHS = listOf(
    "/sbin/.magisk", "/debug_ramdisk/.magisk", "/system/bin/magisk", "/init.magisk.rc", "/cache/.disable_magisk",
    "/data/adb/magisk", "/data/adb/modules", "/data/adb/ksu", "/data/adb/ap",
)

private const val MAGISK_PACKAGE = "com.topjohnwu.magisk"

/**
 * Root and modification signals. They are informational. A missing signal is not proof of an
 * unmodified device, because File.exists() is false for a path this app may not see, and root
 * tools can hide from an ordinary app. The bootloader state here is from properties only.
 * The attested state is read with key attestation in the attestation rows.
 */
private fun rootFields(context: Context, props: Result<Map<String, String>>): List<Field> {
    fun s(id: Int) = context.getString(id)
    val suDirs = (System.getenv("PATH").orEmpty().split(':') + SU_DIRECTORIES).filter { it.isNotEmpty() }.distinct()
    val su = runCatching { suDirs.map { "$it/su" }.filter { File(it).exists() } }
    val magiskFiles = runCatching { MAGISK_PATHS.filter { File(it).exists() } }
    val mounts = runCatching { SystemParsers.rootMounts(File("/proc/self/mounts").readText()) }
    val enforce = runCatching { File("/sys/fs/selinux/enforce").readText().trim() }
    fun found(items: List<String>, checked: String) =
        if (items.isEmpty()) "none found ($checked)" else items.joinToString("\n")

    return listOf(
        field("root.summary", s(R.string.sys_root_summary), "the rows below, combined") {
            val signals = SystemParsers.rootSignals(
                su.getOrDefault(emptyList()),
                magiskFiles.getOrDefault(emptyList()) + mounts.getOrDefault(emptyList()),
                Build.TAGS,
                props.getOrDefault(emptyMap()),
                enforce.getOrNull(),
            )
            if (signals.isEmpty()) "none of the checked signals found" else signals.joinToString("\n")
        },
        field("root.su", s(R.string.sys_root_su), "File.exists() for su in ${suDirs.joinToString(":")}") {
            found(su.getOrThrow(), "${suDirs.size} directories checked")
        },
        field("root.magisk_files", s(R.string.sys_root_magisk_files), "File.exists() for ${MAGISK_PATHS.joinToString(", ")}") {
            found(magiskFiles.getOrThrow(), "${MAGISK_PATHS.size} paths checked")
        },
        field("root.magisk_mounts", s(R.string.sys_root_magisk_mounts), "/proc/self/mounts") {
            found(mounts.getOrThrow(), "no mount mentions Magisk or KernelSU")
        },
        // The Magisk app can be installed under a random package name, and package visibility
        // (targetSdk 30 or later) hides it without QUERY_ALL_PACKAGES, so "not found" is weak.
        field("root.magisk_package", s(R.string.sys_root_magisk_package), "PackageManager.getPackageInfo(\"$MAGISK_PACKAGE\")") {
            try {
                "installed, version ${context.packageManager.getPackageInfo(MAGISK_PACKAGE, 0).versionName}"
            } catch (e: PackageManager.NameNotFoundException) {
                "not found, or not visible to this app"
            }
        },
        field("root.build_tags", s(R.string.sys_root_build_tags), "Build.TAGS") { Build.TAGS },
        propField("root.debuggable", s(R.string.sys_root_debuggable), "ro.debuggable", props),
        propField("root.secure", s(R.string.sys_root_secure), "ro.secure", props),
        propField("root.verified_boot_state", s(R.string.sys_root_verified_boot), "ro.boot.verifiedbootstate", props),
        propField("root.flash_locked", s(R.string.sys_root_flash_locked), "ro.boot.flash.locked", props),
        propField("root.vbmeta_device_state", s(R.string.sys_root_vbmeta_state), "ro.boot.vbmeta.device_state", props),
        field("root.selinux_enforce", s(R.string.sys_root_selinux_file), "/sys/fs/selinux/enforce") {
            when (val value = enforce.getOrThrow()) {
                "1" -> "1 (enforcing)"
                "0" -> "0 (permissive)"
                else -> value
            }
        },
        field("root.selinux_getenforce", s(R.string.sys_root_selinux_command), "getenforce") {
            systemExec("getenforce").trim()
        },
    )
}
