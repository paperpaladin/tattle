// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.storage.StorageManager
import android.provider.MediaStore
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

/**
 * StorageManager.getStorageVolumes() (API 24), one group of rows per volume, with no
 * permission. The inventory lists the MediaStore volume name without a level: it is API 30,
 * as is getDirectory(); getStorageUuid() is API 31.
 */
internal fun volumeFields(context: Context): List<Field> {
    fun s(id: Int, n: Int) = context.getString(id, n)
    val storage = context.getSystemService(StorageManager::class.java)
    val volumes = runCatching { storage.storageVolumes }
    val list = "StorageManager.getStorageVolumes()"
    val count = field("storage.volumes", context.getString(R.string.sto_volumes), list) { volumes.getOrThrow().size }
    return listOf(count) + volumes.getOrDefault(emptyList()).flatMapIndexed { i, volume ->
        val src = "$list[$i], StorageVolume."
        val n = i + 1
        listOf(
            field("storage.volume.$i.description", s(R.string.sto_vol_description, n), src + "getDescription()") {
                volume.getDescription(context)
            },
            // For an SD card or USB drive this is the filesystem's own serial ("1A2B-3C4D" on
            // FAT), the same in every app and on every device the card is put in, until the card
            // is reformatted. UNTIL_FACTORY_RESET is the nearest Stability value.
            field(
                "storage.volume.$i.uuid", s(R.string.sto_vol_uuid, n), src + "getUuid()",
                stability = Stability.UNTIL_FACTORY_RESET, sensitive = true,
            ) { volume.uuid ?: FieldValue.Unavailable(context.getString(R.string.na_null_this_volume_reports_no)) },
            field(
                "storage.volume.$i.storage_uuid", s(R.string.sto_vol_storage_uuid, n), src + "getStorageUuid()",
                stability = Stability.UNTIL_FACTORY_RESET, sensitive = true, minSdk = 31,
            ) { volume.storageUuid ?: FieldValue.Unavailable(context.getString(R.string.na_null_the_uuid_cannot_be)) },
            field("storage.volume.$i.primary", s(R.string.sto_vol_primary, n), src + "isPrimary()") { volume.isPrimary },
            field("storage.volume.$i.removable", s(R.string.sto_vol_removable, n), src + "isRemovable()") { volume.isRemovable },
            field("storage.volume.$i.emulated", s(R.string.sto_vol_emulated, n), src + "isEmulated()") { volume.isEmulated },
            field("storage.volume.$i.state", s(R.string.sto_vol_state, n), src + "getState()") { volume.state },
            field("storage.volume.$i.media_store_name", s(R.string.sto_vol_media_name, n), src + "getMediaStoreVolumeName()", sensitive = true, minSdk = 30) {
                volume.mediaStoreVolumeName ?: FieldValue.Unavailable(context.getString(R.string.na_null_mediastore_does_not_index))
            },
            // The path holds the volume UUID when the volume is a card or drive.
            field("storage.volume.$i.directory", s(R.string.sto_vol_directory, n), src + "getDirectory()", sensitive = true, minSdk = 30) {
                volume.directory?.path ?: FieldValue.Unavailable(context.getString(R.string.na_null_the_volume_is_not))
            },
        )
    } + listOf(
        // Not in the inventory. The names are "external_primary" and, for a card, its lower-case UUID.
        field(
            "storage.mediastore.volumes", context.getString(R.string.sto_media_volumes), "MediaStore.getExternalVolumeNames()",
            stability = Stability.UNTIL_FACTORY_RESET, sensitive = true, minSdk = 29,
        ) { MediaStore.getExternalVolumeNames(context).sorted() },
        // Not in the inventory. The reference calls this an opaque string that changes when the
        // media database changes substantially. Until then it is the same for every app, so it
        // is treated as an identifier. What the string contains was not checked.
        field(
            // Observed on the Android 16 emulator: the value changed across an uninstall and reinstall.
            // For targetSdk 36 and later the platform gives each app its own, so it is per install.
            "storage.mediastore.version", context.getString(R.string.sto_media_version), "MediaStore.getVersion(Context), per app for targetSdk 36+",
            stability = Stability.PER_INSTALL, sensitive = true,
        ) { MediaStore.getVersion(context) },
    )
}
