// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import io.github.paperpaladin.tattle.providers.MemoryLogic.MediaAccess
import io.github.paperpaladin.tattle.providers.MemoryLogic.MediaKind
import io.github.paperpaladin.tattle.providers.MemoryLogic.MeminfoEntry
import io.github.paperpaladin.tattle.providers.MemoryLogic.Mount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryLogicTest {

    @Test fun meminfo() {
        val text = """
            MemTotal:        7654321 kB
            MemFree:          123456 kB
            Active(anon):     100000 kB
            HugePages_Total:       4
            not a meminfo line
            SwapTotal:             0 kB
        """.trimIndent()
        assertEquals(
            listOf(
                MeminfoEntry("MemTotal", 7654321L * 1024, true),
                MeminfoEntry("MemFree", 123456L * 1024, true),
                MeminfoEntry("Active(anon)", 100000L * 1024, true),
                MeminfoEntry("HugePages_Total", 4, false),
                MeminfoEntry("SwapTotal", 0, true),
            ),
            MemoryLogic.parseMeminfo(text),
        )
        assertTrue(MemoryLogic.parseMeminfo("").isEmpty())
    }

    @Test fun meminfoIds() {
        assertEquals("active_anon", MemoryLogic.meminfoId("Active(anon)"))
        assertEquals("hugepages_total", MemoryLogic.meminfoId("HugePages_Total"))
        assertEquals("memtotal", MemoryLogic.meminfoId("MemTotal"))
    }

    private val mounts = MemoryLogic.parseMounts(
        """
            /dev/block/dm-0 / ext4 ro,seclabel,relatime 0 0
            tmpfs /dev tmpfs rw,seclabel,nosuid 0 0
            /dev/block/dm-5 /data f2fs rw,lazytime,seclabel 0 0
            /dev/block/dm-5 /data/user/0 f2fs rw,lazytime,seclabel 0 0
            /dev/fuse /storage/emulated fuse rw,lazytime,nosuid 0 0
            /dev/block/vold/public:179,65 /mnt/media_rw/My\040Card vfat rw 0 0
            tmpfs /data tmpfs rw 0 0
            short line
        """.trimIndent(),
    )

    @Test fun mountsParsed() {
        assertEquals(7, mounts.size)
        assertEquals(Mount("/dev/block/dm-0", "/", "ext4", "ro,seclabel,relatime"), mounts[0])
        assertEquals("/mnt/media_rw/My Card", mounts[5].mountPoint)
    }

    @Test fun mountForPath() {
        assertEquals("ext4", MemoryLogic.mountFor(mounts, "/system")?.fsType)
        assertEquals("fuse", MemoryLogic.mountFor(mounts, "/storage/emulated/0")?.fsType)
        assertEquals("/data/user/0", MemoryLogic.mountFor(mounts, "/data/user/0/app/files")?.mountPoint)
        // /database is not under /data, and the later mount on /data sits on top of the earlier one.
        assertEquals("/", MemoryLogic.mountFor(mounts, "/database")?.mountPoint)
        assertEquals("tmpfs", MemoryLogic.mountFor(mounts, "/data")?.fsType)
        assertEquals("tmpfs", MemoryLogic.mountFor(mounts, "/data/misc")?.fsType)
        assertNull(MemoryLogic.mountFor(emptyList(), "/data"))
    }

    @Test fun fsTypeCounts() {
        assertEquals(listOf("tmpfs x2", "ext4 x1", "fuse x1"), MemoryLogic.fsTypeCounts(mounts.take(2) + mounts[4] + mounts[6]))
    }

    @Test fun swaps() {
        val text = "Filename\t\t\t\tType\t\tSize\t\tUsed\t\tPriority\n" +
            "/dev/block/zram0                        partition\t4194300\t\t1024\t\t-2\n" +
            "broken line\n"
        assertEquals(
            listOf(MemoryLogic.Swap("/dev/block/zram0", "partition", 4194300L * 1024, 1024L * 1024, -2)),
            MemoryLogic.parseSwaps(text),
        )
        assertTrue(MemoryLogic.parseSwaps("Filename Type Size Used Priority\n").isEmpty())
        assertTrue(MemoryLogic.parseSwaps("").isEmpty())
    }

    @Test fun humanBytes() {
        assertEquals("0 B", MemoryLogic.humanBytes(0))
        assertEquals("1023 B", MemoryLogic.humanBytes(1023))
        assertEquals("-1 B", MemoryLogic.humanBytes(-1))
        assertEquals("1.00 KiB, 1.02 kB", MemoryLogic.humanBytes(1024))
        assertEquals("7.45 GiB, 8.00 GB", MemoryLogic.humanBytes(8_000_000_000))
        assertEquals("119.21 GiB, 128.00 GB", MemoryLogic.humanBytes(128_000_000_000))
        assertEquals("8.00 EiB, 9.22 EB", MemoryLogic.humanBytes(Long.MAX_VALUE))
    }

    @Test fun encryptionStatus() {
        assertEquals("unsupported (0)", MemoryLogic.encryptionStatusName(0))
        assertEquals("active (3)", MemoryLogic.encryptionStatusName(3))
        assertEquals("active, per user (file-based) (5)", MemoryLogic.encryptionStatusName(5))
        assertEquals("unknown (6)", MemoryLogic.encryptionStatusName(6))
        assertEquals("unknown (-1)", MemoryLogic.encryptionStatusName(-1))
    }

    @Test fun encryptionType() {
        assertEquals("file-based encryption (FBE)", MemoryLogic.encryptionType("encrypted", "file"))
        assertEquals("full-disk encryption (FDE)", MemoryLogic.encryptionType("encrypted", "block"))
        assertEquals("encrypted, type not stated", MemoryLogic.encryptionType("encrypted", null))
        assertEquals("not encrypted", MemoryLogic.encryptionType("unencrypted", null))
        assertEquals("encryption not supported", MemoryLogic.encryptionType("unsupported", "file"))
        assertNull(MemoryLogic.encryptionType(null, "file"))
    }

    @Test fun storageType() {
        assertEquals(
            "UFS (boot device 1d84000.ufshc; SCSI disks sda sdb)",
            MemoryLogic.storageType(listOf("loop0", "sda", "sdb", "zram0", "dm-0"), "1d84000.ufshc", null),
        )
        assertEquals("UFS (SCSI disks sda)", MemoryLogic.storageType(listOf("sda", "ram0"), null, null))
        assertEquals(
            "eMMC (boot device 7824900.sdhci; MMC devices mmcblk0; mmcblk0 type MMC)",
            MemoryLogic.storageType(listOf("mmcblk0", "mmcblk0p1"), "7824900.sdhci", "MMC"),
        )
        assertEquals("eMMC (MMC devices mmcblk0 mmcblk1)", MemoryLogic.storageType(listOf("mmcblk0", "mmcblk1"), null, null))
        // A UFS phone with an SD card in its slot.
        assertTrue(MemoryLogic.storageType(listOf("sda", "mmcblk0"), null, "SD")!!.startsWith("UFS ("))
        assertTrue(MemoryLogic.storageType(listOf("mmcblk0"), null, "SD")!!.startsWith("SD card only"))
        assertTrue(MemoryLogic.storageType(listOf("vda", "vdb"), null, null)!!.startsWith("virtual disk"))
        assertTrue(MemoryLogic.storageType(listOf("nvme0n1"), null, null)!!.startsWith("NVMe"))
        // The boot property is trusted over the disk names.
        assertTrue(MemoryLogic.storageType(listOf("sda"), "soc/7824900.sdhci", null)!!.startsWith("eMMC ("))
        assertNull(MemoryLogic.storageType(emptyList(), null, null))
        assertNull(MemoryLogic.storageType(listOf("loop0", "dm-1"), "", null))
    }

    @Test fun mediaAccess() {
        assertEquals(MediaAccess.NONE, MemoryLogic.mediaAccess(34, false, false, false, false))
        assertEquals(MediaAccess.PARTIAL, MemoryLogic.mediaAccess(34, false, false, false, true))
        assertEquals(MediaAccess.FULL, MemoryLogic.mediaAccess(34, false, true, false, true))
        assertEquals(MediaAccess.FULL, MemoryLogic.mediaAccess(33, false, false, true, false))
        // The user-selected permission does not exist on Android 13.
        assertEquals(MediaAccess.NONE, MemoryLogic.mediaAccess(33, false, false, false, true))
        // READ_EXTERNAL_STORAGE opens media up to Android 12L and nothing from Android 13.
        assertEquals(MediaAccess.FULL, MemoryLogic.mediaAccess(32, true, false, false, false))
        assertEquals(MediaAccess.NONE, MemoryLogic.mediaAccess(33, true, false, false, false))
        assertEquals(MediaAccess.NONE, MemoryLogic.mediaAccess(26, false, false, false, false))
    }

    @Test fun mediaPermission() {
        assertEquals("android.permission.READ_EXTERNAL_STORAGE", MemoryLogic.mediaPermission(MediaKind.IMAGES, 32))
        assertEquals("android.permission.READ_MEDIA_IMAGES", MemoryLogic.mediaPermission(MediaKind.IMAGES, 33))
        assertEquals("android.permission.READ_MEDIA_VIDEO", MemoryLogic.mediaPermission(MediaKind.VIDEO, 37))
        assertEquals("android.permission.READ_MEDIA_AUDIO", MemoryLogic.mediaPermission(MediaKind.AUDIO, 34))
    }

    @Test fun sizesJustBelowAUnitRoundUpToTheNextOne() {
        assertEquals("1.00 MiB, 1.05 MB", MemoryLogic.humanBytes(1048575))
        assertEquals("976.56 KiB, 1.00 MB", MemoryLogic.humanBytes(999_999))
        assertEquals("1023.99 KiB, 1.05 MB", MemoryLogic.humanBytes(1048570))
    }

    @Test fun terabyteStorageAndTwentyFourGigabytesOfRam() {
        assertEquals("1.82 TiB, 2.00 TB", MemoryLogic.humanBytes(2_000_000_000_000L))
        assertEquals("22.35 GiB, 24.00 GB", MemoryLogic.humanBytes(24_000_000_000L))
        assertEquals(25_165_824_000L, MemoryLogic.parseMeminfo("MemTotal:       24576000 kB\r\n").single().value)
    }

    @Test fun processMemoryInKibibytesIsNamedAsSuch() {
        assertEquals(
            io.github.paperpaladin.tattle.model.FieldValue.Ok("1000", "KiB (1000.00 KiB, 1.02 MB)"),
            kilobytes(1000),
        )
    }
}
