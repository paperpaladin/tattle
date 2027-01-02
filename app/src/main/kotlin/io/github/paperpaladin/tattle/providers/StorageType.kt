// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Environment
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.io.File
import java.io.IOException

// No public API says whether the internal storage is UFS or eMMC. These rows try the places
// that give it away: the block devices in sysfs and the boot device properties. On most
// current devices SELinux closes /sys/block to apps, so a refusal here is the usual result
// and is shown as it is. With root or through Shizuku the same files open.

private fun sysfsRow(
    id: String, label: String, path: String, stability: Stability? = null, sensitive: Boolean = false,
): Field = field(id, label, path, stability = stability, sensitive = sensitive) { SystemParsers.truncate(File(path).readText().trim()) }

internal fun storageTypeFields(
    context: Context, mounts: Result<List<MemoryLogic.Mount>>, props: Result<Map<String, String>>,
): List<Field> {
    fun s(id: Int) = context.getString(id)
    val blocks = runCatching {
        File("/sys/block").list()?.sorted() ?: throw IOException("list() returned null: not a directory, or not readable")
    }
    val mmcType = runCatching { File("/sys/block/mmcblk0/device/type").readText().trim() }
    // ro.boot.bootdevice is the older property and ro.boot.boot_devices the newer one. Neither is documented for apps.
    fun bootDevice(): String? = props.getOrNull()?.let { it["ro.boot.bootdevice"] ?: it["ro.boot.boot_devices"] }
    return listOf(
        field(
            "storage.type", s(R.string.sto_type),
            "File(\"/sys/block\").list(), /sys/block/mmcblk0/device/type, getprop ro.boot.bootdevice, ro.boot.boot_devices",
        ) {
            MemoryLogic.storageType(blocks.getOrDefault(emptyList()), bootDevice(), mmcType.getOrNull())
                ?: FieldValue.Unavailable(context.getString(R.string.na_nothing_this_app_can_read))
        },
        field("storage.type.sys_block", "/sys/block/", "File(\"/sys/block\").list()") {
            blocks.getOrThrow().let { SystemParsers.truncate("${entryCount(context, it.size)}: ${it.joinToString(", ")}") }
        },
        field("storage.type.boot_device", s(R.string.sto_type_boot_device), "getprop ro.boot.bootdevice, ro.boot.boot_devices") {
            props.getOrThrow()
            bootDevice() ?: FieldValue.Unavailable(context.getString(R.string.na_not_set_or_hidden_from))
        },
        // The device node behind /data. On current phones it is a device-mapper node (dm-N), which hides the disk under it.
        field("storage.type.data_device", s(R.string.sto_type_data_device), "/proc/self/mounts") {
            MemoryLogic.mountFor(mounts.getOrThrow(), Environment.getDataDirectory().path)?.device
                ?: FieldValue.Unavailable(context.getString(R.string.na_no_mount_in_the_file))
        },
        // eMMC: "MMC" here means an eMMC chip and "SD" a card. The name is the chip's product name.
        field("storage.type.mmc_type", "/sys/block/mmcblk0/device/type", "/sys/block/mmcblk0/device/type") { mmcType.getOrThrow() },
        sysfsRow("storage.type.mmc_name", "/sys/block/mmcblk0/device/name", "/sys/block/mmcblk0/device/name"),
        // The card identification register holds the chip's serial number, so it identifies this one handset.
        sysfsRow(
            "storage.type.mmc_cid", "/sys/block/mmcblk0/device/cid", "/sys/block/mmcblk0/device/cid",
            Stability.PERMANENT_HARDWARE, sensitive = true,
        ),
        // UFS: the first SCSI disk's maker and model, as the chip reports them.
        sysfsRow("storage.type.scsi_vendor", "/sys/block/sda/device/vendor", "/sys/block/sda/device/vendor"),
        sysfsRow("storage.type.scsi_model", "/sys/block/sda/device/model", "/sys/block/sda/device/model"),
        sysfsRow("storage.type.scsi_rev", "/sys/block/sda/device/rev", "/sys/block/sda/device/rev"),
    )
}
