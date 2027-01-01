// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import java.util.Locale

/** Pure logic for the memory and storage section, kept free of Android calls so plain JUnit can test it. */
internal object MemoryLogic {

    /** One line of /proc/meminfo. `bytes` is false for a plain count such as HugePages_Total. */
    data class MeminfoEntry(val name: String, val value: Long, val bytes: Boolean)

    /**
     * Parses /proc/meminfo, one `Name:   12345 kB` per line. The kernel's "kB" is 1024 bytes,
     * so those values are returned in bytes. A line with no unit is a count and is kept as it is.
     * Lines in any other shape are skipped.
     */
    fun parseMeminfo(text: String): List<MeminfoEntry> {
        val line = Regex("""^(\S+):\s+(\d+)(\s+kB)?$""")
        return text.lineSequence().mapNotNull { line.find(it.trim()) }.map {
            val kb = it.groupValues[3].isNotEmpty()
            MeminfoEntry(it.groupValues[1], it.groupValues[2].toLong() * if (kb) 1024 else 1, kb)
        }.toList()
    }

    /** A field id part for a meminfo name: "Active(anon)" becomes "active_anon". */
    fun meminfoId(name: String): String = name.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_')

    data class Mount(val device: String, val mountPoint: String, val fsType: String, val options: String)

    /** Parses /proc/self/mounts: device, mount point, filesystem type and options, separated by spaces. */
    fun parseMounts(text: String): List<Mount> = text.lineSequence().map { it.trim().split(' ') }
        .filter { it.size >= 4 }
        .map { Mount(unescapeMount(it[0]), unescapeMount(it[1]), it[2], it[3]) }
        .toList()

    // The kernel writes a space, tab, newline or backslash inside a path as a backslash and three octal digits.
    private fun unescapeMount(text: String): String =
        Regex("""\\([0-7]{3})""").replace(text) { it.groupValues[1].toInt(8).toChar().toString() }

    /**
     * The mount that holds a path: the one with the longest mount point that is the path or a
     * parent of it. When two mounts share a mount point the later line wins, as it sits on top.
     */
    fun mountFor(mounts: List<Mount>, path: String): Mount? = mounts
        .filter { it.mountPoint == "/" || path == it.mountPoint || path.startsWith(it.mountPoint.trimEnd('/') + "/") }
        .sortedBy { it.mountPoint.length }
        .lastOrNull()

    /** Every filesystem type in use with the number of mounts of it, most used first. */
    fun fsTypeCounts(mounts: List<Mount>): List<String> = mounts.groupingBy { it.fsType }.eachCount()
        .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .map { "${it.key} x${it.value}" }

    data class Swap(val name: String, val type: String, val sizeBytes: Long, val usedBytes: Long, val priority: Int)

    /** Parses /proc/swaps. The first line is a header; sizes are in units of 1024 bytes. */
    fun parseSwaps(text: String): List<Swap> = text.lineSequence().drop(1)
        .map { it.trim().split(Regex("\\s+")) }
        .filter { it.size >= 5 }
        .mapNotNull {
            val size = it[2].toLongOrNull() ?: return@mapNotNull null
            val used = it[3].toLongOrNull() ?: return@mapNotNull null
            Swap(it[0], it[1], size * 1024, used * 1024, it[4].toIntOrNull() ?: 0)
        }.toList()

    /**
     * A byte count in binary and decimal units: "7.45 GiB, 8.00 GB". RAM is sold in binary
     * units and storage in decimal ones, so both are given. Under 1024 it is just "512 B".
     */
    fun humanBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        return scaled(bytes, 1024.0, listOf("KiB", "MiB", "GiB", "TiB", "PiB", "EiB")) + ", " +
            scaled(bytes, 1000.0, listOf("kB", "MB", "GB", "TB", "PB", "EB"))
    }

    private fun scaled(bytes: Long, step: Double, units: List<String>): String {
        var value = bytes / step
        var unit = 0
        // Compared after rounding to the two decimals shown, so 1048575 bytes is "1.00 MiB", not "1024.00 KiB".
        while (Math.round(value * 100) / 100.0 >= step && unit < units.lastIndex) {
            value /= step
            unit++
        }
        return String.format(Locale.ROOT, "%.2f %s", value, units[unit])
    }

    /** DevicePolicyManager.ENCRYPTION_STATUS_*, which start at 0. */
    fun encryptionStatusName(status: Int): String = listOf(
        "unsupported", "inactive", "activating", "active", "active, default key (not tied to the lock screen)",
        "active, per user (file-based)",
    ).getOrElse(status) { "unknown" } + " ($status)"

    /**
     * The encryption scheme named by ro.crypto.state and ro.crypto.type. Null when the state
     * property is missing, which for an app can also mean SELinux hides it.
     */
    fun encryptionType(cryptoState: String?, cryptoType: String?): String? = when {
        cryptoState == null -> null
        cryptoState == "unencrypted" -> "not encrypted"
        cryptoState == "unsupported" -> "encryption not supported"
        cryptoState != "encrypted" -> "unknown state \"$cryptoState\""
        cryptoType == "file" -> "file-based encryption (FBE)"
        cryptoType == "block" -> "full-disk encryption (FDE)"
        cryptoType == null -> "encrypted, type not stated"
        else -> "encrypted, unknown type \"$cryptoType\""
    }

    /**
     * Guesses the internal storage type from what sysfs and the boot properties show. A UFS
     * chip appears to Linux as SCSI disks (sda, sdb, ...) and an eMMC chip as mmcblk0. The boot
     * device property names the controller, for example "1d84000.ufshc" or "7824900.sdhci".
     * `mmcType` is the content of /sys/block/mmcblk0/device/type: "MMC" for eMMC, "SD" for a card.
     * Null when nothing names the storage.
     */
    // ponytail: a USB drive is also a SCSI disk, so an eMMC phone with a drive attached and no
    // readable boot property is called UFS. Read the disk's sysfs parent path to tell them apart
    // if that case matters.
    fun storageType(blockDevices: List<String>, bootDevice: String?, mmcType: String?): String? {
        val scsi = blockDevices.filter { Regex("sd[a-z]+").matches(it) }
        val mmc = blockDevices.filter { Regex("mmcblk\\d+").matches(it) }
        val nvme = blockDevices.filter { Regex("nvme\\d+n\\d+").matches(it) }
        val virtio = blockDevices.filter { Regex("vd[a-z]+").matches(it) }
        val boot = bootDevice.orEmpty().lowercase(Locale.ROOT)
        val evidence = buildList {
            if (boot.isNotEmpty()) add("boot device $bootDevice")
            if (scsi.isNotEmpty()) add("SCSI disks ${scsi.joinToString(" ")}")
            if (mmc.isNotEmpty()) add("MMC devices ${mmc.joinToString(" ")}")
            if (mmcType != null) add("mmcblk0 type $mmcType")
            if (nvme.isNotEmpty()) add("NVMe devices ${nvme.joinToString(" ")}")
            if (virtio.isNotEmpty()) add("virtio disks ${virtio.joinToString(" ")}")
        }
        val type = when {
            "ufs" in boot -> "UFS"
            "sdhci" in boot || "mmc" in boot -> "eMMC"
            "nvme" in boot -> "NVMe"
            scsi.isNotEmpty() -> "UFS"
            mmc.isNotEmpty() && mmcType == "SD" -> "SD card only, internal storage not identified"
            mmc.isNotEmpty() -> "eMMC"
            nvme.isNotEmpty() -> "NVMe"
            virtio.isNotEmpty() -> "virtual disk (emulator or virtual machine)"
            else -> return null
        }
        return "$type (${evidence.joinToString("; ")})"
    }

    enum class MediaAccess { NONE, PARTIAL, FULL }

    /**
     * Photo and video access from the four permission states. From Android 13 either visual
     * permission means full access; on Android 14 or later the user-selected permission alone
     * means partial access; up to Android 12L it is READ_EXTERNAL_STORAGE.
     */
    fun mediaAccess(sdk: Int, readExternal: Boolean, images: Boolean, video: Boolean, userSelected: Boolean): MediaAccess = when {
        sdk >= 33 && (images || video) -> MediaAccess.FULL
        sdk >= 34 && userSelected -> MediaAccess.PARTIAL
        sdk < 33 && readExternal -> MediaAccess.FULL
        else -> MediaAccess.NONE
    }

    enum class MediaKind(val permission33: String) {
        IMAGES("android.permission.READ_MEDIA_IMAGES"),
        VIDEO("android.permission.READ_MEDIA_VIDEO"),
        AUDIO("android.permission.READ_MEDIA_AUDIO"),
    }

    /** The permission that opens other apps' media of one kind on a device at this API level. */
    fun mediaPermission(kind: MediaKind, sdk: Int): String =
        if (sdk >= 33) kind.permission33 else "android.permission.READ_EXTERNAL_STORAGE"
}
