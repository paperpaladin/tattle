// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.app.ActivityManager
import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.io.File

/**
 * Tab 6, memory and storage. The RAM and storage rows need no permission. The counts of
 * personal data at the end each sit behind a runtime permission and show only a number.
 * The API levels were checked against the SDK's api-versions.xml and, where a page is named
 * in a comment, the developer.android.com reference, in December 2026.
 */
fun memoryFields(context: Context): List<Field> {
    // Each file is read once and serves several rows. If a read fails, each of its rows shows that failure.
    val meminfo = runCatching { MemoryLogic.parseMeminfo(File("/proc/meminfo").readText()) }
    val mounts = runCatching { MemoryLogic.parseMounts(File("/proc/self/mounts").readText()) }
    val props = runCatching { SystemParsers.parseGetprop(systemExec("getprop")) }
    return listOf(
        ramFields(context),
        processMemoryFields(context),
        meminfoFields(context, meminfo),
        swapFields(context, meminfo),
        statFsFields(context),
        storageStatsFields(context),
        volumeFields(context),
        environmentFields(context),
        filesystemFields(context, mounts),
        encryptionFields(context, props),
        storageTypeFields(context, mounts, props),
        removableStorageFields(context, mounts),
        mediaCountFields(context),
        personalCountFields(context),
        callSmsCountFields(context),
        memoryAuditRows(context),
    ).flatten()
}

/** A byte count as a value: the exact number, with the readable size as its unit. */
internal fun bytesValue(bytes: Long): FieldValue = FieldValue.Ok(bytes.toString(), "bytes (${MemoryLogic.humanBytes(bytes)})")

private fun ramFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val am = context.getSystemService(ActivityManager::class.java)
    val info = runCatching { ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) } }
    val src = "ActivityManager.getMemoryInfo(), MemoryInfo."
    return listOf(
        // Total RAM differs between models and RAM variants, so it is a standard fingerprint input. It is a little under the size on the box, because
        // the kernel does not count memory the firmware keeps for itself.
// Observed on the emulator: the exact byte count moved by one 4096-byte page between two boots.
        // A tracker rounds it to the nearest gigabyte, which does not move. The exact figure is per boot.
        field("memory.total", s(R.string.mem_total), src + "totalMem", stability = Stability.PER_BOOT) {
            bytesValue(info.getOrThrow().totalMem)
        },
        // Not in the inventory. API 34: the size as sold, which can differ from totalMem.
        field("memory.advertised", s(R.string.mem_advertised), src + "advertisedMem", stability = Stability.PERMANENT_HARDWARE, minSdk = 34) {
            bytesValue(info.getOrThrow().advertisedMem)
        },
        field("memory.available", s(R.string.mem_available), src + "availMem") { bytesValue(info.getOrThrow().availMem) },
        // Not in the inventory. API 37: unused RAM, without the reclaimable memory availMem counts.
        field("memory.free", s(R.string.mem_free), src + "freeMem", minSdk = 37) { bytesValue(info.getOrThrow().freeMem) },
        field("memory.threshold", s(R.string.mem_threshold), src + "threshold") { bytesValue(info.getOrThrow().threshold) },
        field("memory.low", s(R.string.mem_low), src + "lowMemory") { info.getOrThrow().lowMemory },
        // The heap limits follow dalvik.vm.heapgrowthlimit and dalvik.vm.heapsize, which the
        // manufacturer sets per model, so they are fingerprint inputs too. A system update
        // could change them, which no Stability value describes; PERMANENT_HARDWARE is the nearest.
        field("memory.class", s(R.string.mem_class), "ActivityManager.getMemoryClass()", stability = Stability.PERMANENT_HARDWARE) {
            FieldValue.Ok(am.memoryClass.toString(), "MB")
        },
        field("memory.large_class", s(R.string.mem_large_class), "ActivityManager.getLargeMemoryClass()", stability = Stability.PERMANENT_HARDWARE) {
            FieldValue.Ok(am.largeMemoryClass.toString(), "MB")
        },
        field("memory.low_ram_device", s(R.string.mem_low_ram_device), "ActivityManager.isLowRamDevice()") { am.isLowRamDevice },
    )
}
