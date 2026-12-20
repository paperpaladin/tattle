// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.field

/** Environment and Context: where storage is, and how much of it this app is allowed to see. None is in the inventory. */
internal fun environmentFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        field("storage.env.state", s(R.string.sto_env_state), "Environment.getExternalStorageState()") {
            Environment.getExternalStorageState()
        },
        field("storage.env.emulated", s(R.string.sto_env_emulated), "Environment.isExternalStorageEmulated()") {
            Environment.isExternalStorageEmulated()
        },
        field("storage.env.removable", s(R.string.sto_env_removable), "Environment.isExternalStorageRemovable()") {
            Environment.isExternalStorageRemovable()
        },
        // targetSdk-dependent: only an app that targets 29 or lower can have the legacy view
        // (at 29 by setting requestLegacyExternalStorage). This app targets a later level, so
        // false is expected: it sees shared storage through the scoped view.
        field("storage.env.legacy", s(R.string.sto_env_legacy), "Environment.isExternalStorageLegacy()", minSdk = 29) {
            Environment.isExternalStorageLegacy()
        },
        // "All files access" (MANAGE_EXTERNAL_STORAGE), which the user grants in Settings. This app does not ask for it.
        field("storage.env.manager", s(R.string.sto_env_manager), "Environment.isExternalStorageManager()", minSdk = 30) {
            Environment.isExternalStorageManager()
        },
        field("storage.env.data_dir", s(R.string.sto_env_data_dir), "Environment.getDataDirectory()") { Environment.getDataDirectory().path },
        field("storage.env.root_dir", s(R.string.sto_env_root_dir), "Environment.getRootDirectory()") { Environment.getRootDirectory().path },
        field("storage.env.external_dir", s(R.string.sto_env_external_dir), "Environment.getExternalStorageDirectory()") {
            @Suppress("DEPRECATION") // Deprecated since API 29; the path is still returned.
            Environment.getExternalStorageDirectory().path
        },
        field("storage.env.storage_dir", s(R.string.sto_env_storage_dir), "Environment.getStorageDirectory()", minSdk = 30) {
            Environment.getStorageDirectory().path
        },
        field("storage.env.download_cache_dir", s(R.string.sto_env_download_cache_dir), "Environment.getDownloadCacheDirectory()") {
            Environment.getDownloadCacheDirectory().path
        },
        // The path holds the Android user number, and the volume UUID when the app is on adopted storage.
        field("storage.app.data_dir", s(R.string.sto_app_data_dir), "Context.getDataDir()") { context.dataDir.path },
        // One directory per mounted shared volume, usable with no permission. A card's entry
        // holds its volume UUID. An entry is null while its volume is not mounted.
        field("storage.app.external_files_dirs", s(R.string.sto_app_external_files), "Context.getExternalFilesDirs(null)", sensitive = true) {
            context.getExternalFilesDirs(null).map { it?.path ?: "null" }
        },
        field("storage.app.external_cache_dirs", s(R.string.sto_app_external_cache), "Context.getExternalCacheDirs()", sensitive = true) {
            context.externalCacheDirs.map { it?.path ?: "null" }
        },
        field("storage.app.obb_dirs", s(R.string.sto_app_obb), "Context.getObbDirs()", sensitive = true) {
            context.obbDirs.map { it?.path ?: "null" }
        },
        // The volume this app is installed on. It differs from UUID_DEFAULT when the app was moved to adopted storage.
        field("storage.app.storage_uuid", s(R.string.sto_app_storage_uuid), "ApplicationInfo.storageUuid") {
            val uuid = context.applicationInfo.storageUuid
            if (uuid == StorageManager.UUID_DEFAULT) "$uuid (UUID_DEFAULT, internal storage)" else "$uuid (not internal storage)"
        },
    )
}
