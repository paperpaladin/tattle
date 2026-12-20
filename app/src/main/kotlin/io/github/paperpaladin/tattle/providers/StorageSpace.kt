// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/** StatFs for the data, system, shared and cache directories. statfs(2) needs no permission. */
internal fun statFsFields(context: Context): List<Field> {
    // getExternalStorageDirectory() is deprecated since API 29 because an app targeting 29 or
    // later can no longer list or open files under it. The path itself is still returned.
    @Suppress("DEPRECATION")
    val targets = listOf(
        "data" to Environment.getDataDirectory(),
        "system" to Environment.getRootDirectory(),
        "external" to Environment.getExternalStorageDirectory(),
        "cache" to Environment.getDownloadCacheDirectory(),
    )
    return targets.flatMap { (name, dir) ->
        val path = dir.path
        val stat = runCatching { StatFs(path) }
        val src = "StatFs(\"$path\")."
        listOf(
            // A partition's size is fixed for a model and storage variant, and does not change
            // with use, so it is a standard fingerprint input.
            field(
                "storage.statfs.$name.total", context.getString(R.string.sto_statfs_total, path), src + "getTotalBytes()",
                stability = Stability.PERMANENT_HARDWARE,
            ) { bytesValue(stat.getOrThrow().totalBytes) },
            // Available is what an app can use. Free also counts blocks reserved for the system.
            field("storage.statfs.$name.available", context.getString(R.string.sto_statfs_available, path), src + "getAvailableBytes()") {
                bytesValue(stat.getOrThrow().availableBytes)
            },
            field("storage.statfs.$name.free", context.getString(R.string.sto_statfs_free, path), src + "getFreeBytes()") {
                bytesValue(stat.getOrThrow().freeBytes)
            },
            field("storage.statfs.$name.block_size", context.getString(R.string.sto_statfs_block_size, path), src + "getBlockSizeLong()") {
                FieldValue.Ok(stat.getOrThrow().blockSizeLong.toString(), "bytes")
            },
        )
    }
}

private const val USAGE_STATS = "android.permission.PACKAGE_USAGE_STATS"

/**
 * StorageStatsManager and StorageManager for the internal volume, all API 26. The reference
 * for StorageStatsManager says: "no permissions are required when calling these APIs for your
 * own package or UID. However, requesting details for any other package requires the
 * PACKAGE_USAGE_STATS permission". The user grants that one in Settings as usage access.
 */
internal fun storageStatsFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val stats = context.getSystemService(StorageStatsManager::class.java)
    val storage = context.getSystemService(StorageManager::class.java)
    val uuid = StorageManager.UUID_DEFAULT
    val own = runCatching { stats.queryStatsForUid(uuid, Process.myUid()) }
    val ownSrc = "StorageStatsManager.queryStatsForUid(UUID_DEFAULT, Process.myUid())."
    return listOf(
        // "The total storage size advertised in a retail environment": the 64, 128 or 256 GB
        // variant of the model, which narrows down the handset.
        field(
            "storage.stats.total", s(R.string.sto_stats_total), "StorageStatsManager.getTotalBytes(StorageManager.UUID_DEFAULT)",
            stability = Stability.PERMANENT_HARDWARE,
        ) { bytesValue(stats.getTotalBytes(uuid)) },
        // Counts cached data the system could delete as free, so it is larger than StatFs says.
        field("storage.stats.free", s(R.string.sto_stats_free), "StorageStatsManager.getFreeBytes(StorageManager.UUID_DEFAULT)") {
            bytesValue(stats.getFreeBytes(uuid))
        },
        field("storage.allocatable", s(R.string.sto_allocatable), "StorageManager.getAllocatableBytes(StorageManager.UUID_DEFAULT)") {
            bytesValue(storage.getAllocatableBytes(uuid))
        },
        // Not in the inventory: how much cache this app may keep before the system trims it, and how much it holds.
        field("storage.cache_quota", s(R.string.sto_cache_quota), "StorageManager.getCacheQuotaBytes(StorageManager.UUID_DEFAULT)") {
            bytesValue(storage.getCacheQuotaBytes(uuid))
        },
        field("storage.cache_size", s(R.string.sto_cache_size), "StorageManager.getCacheSizeBytes(StorageManager.UUID_DEFAULT)") {
            bytesValue(storage.getCacheSizeBytes(uuid))
        },
        // Not in the inventory: this app's own footprint, which needs no permission.
        field("storage.stats.own.app", s(R.string.sto_own_app), ownSrc + "getAppBytes()") { bytesValue(own.getOrThrow().appBytes) },
        field("storage.stats.own.data", s(R.string.sto_own_data), ownSrc + "getDataBytes()") { bytesValue(own.getOrThrow().dataBytes) },
        field("storage.stats.own.cache", s(R.string.sto_own_cache), ownSrc + "getCacheBytes()") { bytesValue(own.getOrThrow().cacheBytes) },
        field("storage.stats.own.external_cache", s(R.string.sto_own_external_cache), ownSrc + "getExternalCacheBytes()", minSdk = 31) {
            bytesValue(own.getOrThrow().externalCacheBytes)
        },
        // Everything every app of this user stores, and the split of shared storage by kind of
        // file. Both need usage access, so an app without it is refused here.
        field(
            "storage.stats.user", s(R.string.sto_stats_user), "StorageStatsManager.queryStatsForUser(UUID_DEFAULT, Process.myUserHandle())",
            access = Access.SpecialAccess(USAGE_STATS),
        ) {
            val user = stats.queryStatsForUser(uuid, Process.myUserHandle())
            "apps ${MemoryLogic.humanBytes(user.appBytes)}; data ${MemoryLogic.humanBytes(user.dataBytes)}; " +
                "cache ${MemoryLogic.humanBytes(user.cacheBytes)}"
        },
        field(
            "storage.stats.shared", s(R.string.sto_stats_shared),
            "StorageStatsManager.queryExternalStatsForUser(UUID_DEFAULT, Process.myUserHandle())",
            access = Access.SpecialAccess(USAGE_STATS),
        ) {
            val shared = stats.queryExternalStatsForUser(uuid, Process.myUserHandle())
            "total ${MemoryLogic.humanBytes(shared.totalBytes)}; images ${MemoryLogic.humanBytes(shared.imageBytes)}; " +
                "video ${MemoryLogic.humanBytes(shared.videoBytes)}; audio ${MemoryLogic.humanBytes(shared.audioBytes)}; " +
                "app data ${MemoryLogic.humanBytes(shared.appBytes)}"
        },
    )
}
