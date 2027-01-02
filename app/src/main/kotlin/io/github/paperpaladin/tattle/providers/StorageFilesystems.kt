// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

/**
 * Filesystem types from /proc/self/mounts. The system tab shows the file as raw text; these
 * rows answer "which filesystem holds this directory". The file lists the mounts of this
 * app's own mount namespace, which is not every mount on the device.
 */
internal fun filesystemFields(context: Context, mounts: Result<List<MemoryLogic.Mount>>): List<Field> {
    val src = "/proc/self/mounts"
    @Suppress("DEPRECATION") // getExternalStorageDirectory(): deprecated since API 29, the path is still returned.
    val paths = listOf(
        "root" to "/",
        "system" to Environment.getRootDirectory().path,
        "vendor" to "/vendor",
        "data" to Environment.getDataDirectory().path,
        "app_data" to context.dataDir.path,
        "external" to Environment.getExternalStorageDirectory().path,
        "cache" to Environment.getDownloadCacheDirectory().path,
        "metadata" to "/metadata",
    )
    return paths.map { (name, path) ->
        field("storage.fs.$name", context.getString(R.string.sto_fs_of, path), src) {
            val mount = MemoryLogic.mountFor(mounts.getOrThrow(), path)
                ?: return@field FieldValue.Unavailable(context.getString(R.string.na_no_mount_in_the_file))
            "${mount.fsType} (${mount.device} on ${mount.mountPoint})"
        }
    } + listOf(
        field("storage.fs.types", context.getString(R.string.sto_fs_types), src) { MemoryLogic.fsTypeCounts(mounts.getOrThrow()) },
        field("storage.fs.mount_count", context.getString(R.string.sto_fs_mount_count), src) { mounts.getOrThrow().size },
    )
}

// getprop leaves out a property that SELinux hides from apps, so "not set" and "hidden" look the same.
private fun prop(context: Context, props: Result<Map<String, String>>, key: String): Any =
    props.getOrThrow()[key] ?: FieldValue.Unavailable(context.getString(R.string.na_not_set_or_hidden_from))

/**
 * Encryption. The device tab already lists ro.crypto.state and ro.crypto.type among the
 * properties; here they are read together with the DevicePolicyManager status.
 */
internal fun encryptionFields(context: Context, props: Result<Map<String, String>>): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        // API 11, and the app does not have to be a device administrator. Per-user (5) is
        // file-based encryption. Constant values are from the SDK. targetSdk-dependent, from
        // memory and not found in the reference: the platform reports plain "active" in place
        // of the two newer codes to apps that target a level before the code was added (23, 24).
        field("storage.encryption.status", s(R.string.sto_enc_status), "DevicePolicyManager.getStorageEncryptionStatus()") {
            MemoryLogic.encryptionStatusName(context.getSystemService(DevicePolicyManager::class.java).storageEncryptionStatus)
        },
        field("storage.encryption.type", s(R.string.sto_enc_type), "getprop ro.crypto.state, ro.crypto.type") {
            val map = props.getOrThrow()
            MemoryLogic.encryptionType(map["ro.crypto.state"], map["ro.crypto.type"])
                ?: FieldValue.Unavailable(context.getString(R.string.na_ro_crypto_state_is_not))
        },
        field("storage.encryption.state_prop", s(R.string.sto_enc_state_prop), "getprop ro.crypto.state") { prop(context, props, "ro.crypto.state") },
        field("storage.encryption.type_prop", s(R.string.sto_enc_type_prop), "getprop ro.crypto.type") { prop(context, props, "ro.crypto.type") },
        // Metadata encryption covers what file-based encryption leaves readable: names, sizes and layout.
        field("storage.encryption.metadata", s(R.string.sto_enc_metadata), "getprop ro.crypto.metadata.enabled") {
            prop(context, props, "ro.crypto.metadata.enabled")
        },
        // Not in the inventory. API 24: whether data under this one directory is encrypted at rest.
        field("storage.encryption.app_data", s(R.string.sto_enc_app_data), "StorageManager.isEncrypted(Context.getDataDir())") {
            context.getSystemService(StorageManager::class.java).isEncrypted(context.dataDir)
        },
        // Not in the inventory. API 30: whether the device supports filesystem checkpoints.
        field("storage.checkpoint", s(R.string.sto_checkpoint), "StorageManager.isCheckpointSupported()", minSdk = 30) {
            context.getSystemService(StorageManager::class.java).isCheckpointSupported
        },
    )
}
