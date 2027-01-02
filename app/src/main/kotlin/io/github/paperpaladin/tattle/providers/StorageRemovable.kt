// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.os.storage.StorageManager
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

/**
 * Adoptable storage and USB mass storage. There is no public API that names an adopted
 * volume, so these rows show the signs an app can see.
 */
internal fun removableStorageFields(context: Context, mounts: Result<List<MemoryLogic.Mount>>): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        // From memory of AOSP's vold and not in the reference: an adopted (private) volume is
        // mounted under /mnt/expand, and a portable card or USB drive under /mnt/media_rw.
        // Whether an app's mount namespace shows either is part of what this row finds out.
        field("storage.adoptable.mounts", s(R.string.sto_adoptable_mounts), "/proc/self/mounts, mount points under /mnt/expand", sensitive = true) {
            mounts.getOrThrow().filter { it.mountPoint.startsWith("/mnt/expand/") }
                .map { "${it.mountPoint} (${it.fsType})" }.ifEmpty { return@field FieldValue.Unavailable(context.getString(R.string.na_none_visible_to_this_app)) }
        },
        field("storage.portable.mounts", s(R.string.sto_portable_mounts), "/proc/self/mounts, mount points under /mnt/media_rw", sensitive = true) {
            mounts.getOrThrow().filter { it.mountPoint.startsWith("/mnt/media_rw/") }
                .map { "${it.mountPoint} (${it.fsType})" }.ifEmpty { return@field FieldValue.Unavailable(context.getString(R.string.na_none_visible_to_this_app)) }
        },
        // A removable, non-emulated volume is a card or a USB drive in use as portable storage.
        field("storage.portable.volumes", s(R.string.sto_portable_volumes), "StorageManager.getStorageVolumes(), isRemovable() and not isEmulated()") {
            context.getSystemService(StorageManager::class.java).storageVolumes
                .filter { it.isRemovable && !it.isEmulated }
                .map { "${it.getDescription(context)} (${it.state})" }
                .ifEmpty { return@field FieldValue.Unavailable(context.getString(R.string.na_no_removable_volume)) }
        },
        field("storage.usb.host", s(R.string.sto_usb_host), "PackageManager.hasSystemFeature(FEATURE_USB_HOST)") {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        },
        // Listing attached USB devices and their interface classes needs no permission. Opening
        // one does, and so does reading its serial number for an app that targets 29 or later,
        // so the serial is not read here.
        field("storage.usb.mass_storage", s(R.string.sto_usb_mass_storage), "UsbManager.getDeviceList(), UsbInterface.getInterfaceClass() == USB_CLASS_MASS_STORAGE") {
            val usb = context.getSystemService(UsbManager::class.java)
                ?: return@field FieldValue.Unavailable(context.getString(R.string.na_no_usbmanager_on_this_device))
            usb.deviceList.values
                .filter { device -> (0 until device.interfaceCount).any { device.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE } }
                .map { "${it.productName ?: it.deviceName} (vendor ${it.vendorId}, product ${it.productId})" }
                .ifEmpty { return@field FieldValue.Unavailable(context.getString(R.string.na_no_usb_mass_storage_device)) }
        },
    )
}
