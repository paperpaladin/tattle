// SPDX-License-Identifier: GPL-3.0-or-later
// DEPRECATION: getInstallerPackageName() and getExternalStorageDirectory() are the calls on older releases.
// InlinedApi: the newer permission names are plain strings.
@file:Suppress("DEPRECATION", "InlinedApi")

package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.Process
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.time.Instant
import java.util.UUID

// Identifiers an app can make for itself, and what an app can tell about its own install and
// the process it runs in. Tattle stores nothing: each probe below creates its test object,
// reads it back and deletes it within the same read.

private const val PROBE_ALIAS = "tattle_fingerprint_probe"
private const val PROBE_FILE = "tattle_fingerprint_probe.tmp"

internal fun instanceFields(context: Context): List<Field> = selfMadeFields(context) + ownInstallFields(context) + processFields(context)

/** Writes a random value to a file, reads it back and deletes the file. Throws if any step fails. */
private fun fileProbe(directory: File?): String {
    val file = File(directory ?: error("no such directory on this device"), PROBE_FILE)
    val written = UUID.randomUUID().toString()
    try {
        file.writeText(written)
        check(file.readText() == written) { "the value read back differs" }
    } finally {
        file.delete()
    }
    return "possible: a test file was written, read back and deleted in ${file.parent}"
}

private fun selfMadeFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        // A key pair in the Android Keystore belongs to this app's UID. It cannot be exported,
        // and its public key works as an ID. The key is expected to last until the app is uninstalled.
        field(
            "fp.instance.keystore_key", s(R.string.fp_instance_keystore),
            "KeyPairGenerator.getInstance(\"EC\", \"AndroidKeyStore\"), then KeyStore.deleteEntry()", stability = Stability.PER_INSTALL,
        ) {
            withTimeout(5) {
                val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                try {
                    val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                    generator.initialize(
                        KeyGenParameterSpec.Builder(PROBE_ALIAS, KeyProperties.PURPOSE_SIGN).setDigests(KeyProperties.DIGEST_SHA256).build(),
                    )
                    val id = sha256Hex(generator.generateKeyPair().public.encoded)
                    "possible: a test key was made and deleted. Its public key hash was $id, and a kept key would give the same hash until uninstall"
                } finally {
                    if (store.containsAlias(PROBE_ALIAS)) store.deleteEntry(PROBE_ALIAS)
                }
            }
        },
        // What the Android identifier guidance recommends: a random ID in the app's private files.
        field(
            "fp.instance.private_file", s(R.string.fp_instance_private_file), "UUID.randomUUID() in a file under Context.getFilesDir()",
            stability = Stability.PER_INSTALL,
        ) { fileProbe(context.filesDir) },
        // On shared storage, but inside the app's own directory, which is removed on uninstall.
        field(
            "fp.instance.external_app_file", s(R.string.fp_instance_external_file),
            "UUID.randomUUID() in a file under Context.getExternalFilesDir(null)", stability = Stability.PER_INSTALL,
        ) { fileProbe(context.getExternalFilesDir(null)) },
        // The old way to survive an uninstall: a file at the top of shared storage. It needed
        // WRITE_EXTERNAL_STORAGE up to Android 10. With scoped storage (targetSdk 30 or later on
        // Android 11 or later) only all-files access allows it, so here the write is expected to fail.
        field(
            "fp.instance.shared_storage_file", s(R.string.fp_instance_shared_file),
            "UUID.randomUUID() in a file under Environment.getExternalStorageDirectory()",
            if (Build.VERSION.SDK_INT >= 30) Access.SpecialAccess(Manifest.permission.MANAGE_EXTERNAL_STORAGE)
            else Access.RuntimePermission(Manifest.permission.WRITE_EXTERNAL_STORAGE),
            Stability.UNTIL_FACTORY_RESET,
        ) { fileProbe(Environment.getExternalStorageDirectory()) },
        // Not attempted: it would put a real file among the user's downloads or pictures, and
        // the delete could fail. A file added through MediaStore needs no permission to write,
        // stays after an uninstall, and can be read again after a reinstall once the user grants
        // media access.
        field(
            "fp.instance.media_store_file", s(R.string.fp_instance_media_file), "ContentResolver.insert(MediaStore.Images or MediaStore.Downloads)",
            Access.RuntimePermission(MemoryLogic.mediaPermission(MemoryLogic.MediaKind.IMAGES, Build.VERSION.SDK_INT)), Stability.UNTIL_FACTORY_RESET,
        ) { FieldValue.Unavailable(s(R.string.fp_instance_media_reason)) },
    )
}

private fun ownInstallFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val pm = context.packageManager
    val info = runCatching { pm.getPackageInfo(context.packageName, 0) }
    return listOf(
        // The path holds the Android user number: /data/user/0 for the owner, another number
        // for a work profile, a second user or a cloned app.
        field("fp.app.files_dir", s(R.string.fp_app_files_dir), "Context.getFilesDir()", stability = Stability.PER_INSTALL) {
            context.filesDir.absolutePath
        },
        field("fp.app.uid", s(R.string.fp_app_uid), "Process.myUid()", stability = Stability.PER_INSTALL) {
            val uid = Process.myUid()
            "$uid (user ${uid / 100000}, app ${uid % 100000})"
        },
        // To the millisecond, this marks one install. It changes on reinstall.
        field(
            "fp.app.first_install_time", s(R.string.fp_app_first_install), "PackageManager.getPackageInfo(own package).firstInstallTime",
            stability = Stability.PER_INSTALL, sensitive = true,
        ) { info.getOrThrow().firstInstallTime.let { "${Instant.ofEpochMilli(it)} ($it ms)" } },
        field("fp.app.last_update_time", s(R.string.fp_app_last_update), "PackageManager.getPackageInfo(own package).lastUpdateTime") {
            info.getOrThrow().lastUpdateTime.let { "${Instant.ofEpochMilli(it)} ($it ms)" }
        },
        // Null when installed with adb or a file manager that does not name itself.
        field(
            "fp.app.installer", s(R.string.fp_app_installer),
            if (Build.VERSION.SDK_INT >= 30) "PackageManager.getInstallSourceInfo(own package)" else "PackageManager.getInstallerPackageName(own package)",
            stability = Stability.PER_INSTALL,
        ) {
            val installer = if (Build.VERSION.SDK_INT >= 30) {
                pm.getInstallSourceInfo(context.packageName).installingPackageName
            } else {
                pm.getInstallerPackageName(context.packageName)
            }
            installer ?: FieldValue.Unavailable(s(R.string.fp_app_no_installer))
        },
    )
}

private val HOOK_CLASSES = listOf(
    "de.robv.android.xposed.XposedBridge", "de.robv.android.xposed.IXposedHookLoadPackage",
    "org.lsposed.lspd.core.Main", "org.meowcat.edxposed.xposedbridge.EdXposedBridge",
)
private val HOOK_LIBRARIES = listOf("frida", "xposed", "lspd", "lsposed", "substrate", "riru", "zygisk")

// Device nodes and files of the stock Android emulator. device.emulator_signals checks Build values and properties.
private val EMULATOR_FILES = listOf(
    "/dev/socket/qemud", "/dev/qemu_pipe", "/dev/goldfish_pipe", "/sys/qemu_trace", "/system/bin/qemu-props",
    "/system/lib/libc_malloc_debug_qemu.so",
)

/** What risk-scoring SDKs check about the process they run in. Informational, like the root rows. */
private fun processFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        // TracerPid is the process tracing this one with ptrace, or 0. Native checks read it to spot a debugger.
        field("fp.env.debugger", s(R.string.fp_env_debugger), "Debug.isDebuggerConnected(), /proc/self/status TracerPid") {
            val tracer = File("/proc/self/status").useLines { lines -> lines.firstOrNull { it.startsWith("TracerPid:") } }
            "Java debugger attached: ${Debug.isDebuggerConnected()}; ${tracer?.replace(Regex("\\s+"), " ") ?: "no TracerPid line"}"
        },
        // A hooking framework loads its classes or libraries into every app it changes. A clean
        // result proves little, since such tools can hide from the process they are in.
        field("fp.env.hook_signals", s(R.string.fp_env_hooks), "Class.forName() for Xposed and LSPosed classes, /proc/self/maps") {
            val classes = HOOK_CLASSES.filter { runCatching { Class.forName(it, false, context.classLoader) }.isSuccess }
            val libraries = File("/proc/self/maps").useLines { lines ->
                lines.mapNotNull { line -> HOOK_LIBRARIES.firstOrNull { line.contains(it, ignoreCase = true) }?.let { line.substringAfterLast(' ') } }
                    .distinct().take(10).toList()
            }
            (classes + libraries).ifEmpty { listOf(s(R.string.fp_none_found)) }
        },
        field("fp.env.emulator_files", s(R.string.fp_env_emulator_files), "File.exists() for ${EMULATOR_FILES.joinToString(", ")}") {
            EMULATOR_FILES.filter { File(it).exists() }.ifEmpty { listOf(s(R.string.fp_none_found)) }
        },
        // HarmonyOS keeps the Android Build values, so SDKs ask Huawei's own class by reflection.
        field("fp.env.harmony_os", s(R.string.fp_env_harmony), "com.huawei.system.BuildEx.getOsBrand(), by reflection") {
            try {
                val buildEx = Class.forName("com.huawei.system.BuildEx")
                buildEx.getMethod("getOsBrand").invoke(buildEx)
            } catch (e: ClassNotFoundException) {
                FieldValue.Unavailable(s(R.string.fp_env_not_huawei))
            }
        },
    )
}
