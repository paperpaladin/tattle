// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field
import java.io.File

// Kernel files an ordinary app may or may not read. Each path is its own attempted read and
// the row shows the content or the exact exception. SELinux decides, and the policy differs
// by Android version and OEM, so the result on this device is the finding.

private const val ZRAM = "/sys/block/zram0"

/** zram (compressed swap held in RAM) and swap in general. */
internal fun swapFields(context: Context, meminfo: Result<List<MemoryLogic.MeminfoEntry>>): List<Field> {
    fun s(id: Int) = context.getString(id)
    return listOf(
        // The size the zram device presents, before compression.
        field("memory.zram.disksize", s(R.string.mem_zram_disksize), "$ZRAM/disksize") {
            val text = File("$ZRAM/disksize").readText().trim()
            text.toLongOrNull()?.let(::bytesValue) ?: text
        },
        // Every algorithm the kernel offers, with the one in use in square brackets.
        field("memory.zram.comp_algorithm", s(R.string.mem_zram_algorithm), "$ZRAM/comp_algorithm") {
            File("$ZRAM/comp_algorithm").readText().trim()
        },
        // Kernel Documentation/admin-guide/blockdev/zram: orig_data_size, compr_data_size,
        // mem_used_total, mem_limit, mem_used_max, same_pages, pages_compacted and later additions.
        field("memory.zram.mm_stat", s(R.string.mem_zram_mm_stat), "$ZRAM/mm_stat") {
            File("$ZRAM/mm_stat").readText().trim().split(Regex("\\s+")).joinToString(" ")
        },
        field("memory.swap.devices", s(R.string.mem_swap_devices), "/proc/swaps") {
            val swaps = MemoryLogic.parseSwaps(File("/proc/swaps").readText())
            if (swaps.isEmpty()) return@field FieldValue.Unavailable(context.getString(R.string.na_the_file_lists_no_swap))
            swaps.map {
                "${it.name} (${it.type}, ${MemoryLogic.humanBytes(it.sizeBytes)}, used ${MemoryLogic.humanBytes(it.usedBytes)}, priority ${it.priority})"
            }
        },
        // The meminfo rows above carry SwapTotal and SwapFree. This is the difference.
        field("memory.swap.used", s(R.string.mem_swap_used), "/proc/meminfo, SwapTotal - SwapFree") {
            val byName = meminfo.getOrThrow().associate { it.name to it.value }
            val total = byName["SwapTotal"] ?: return@field FieldValue.Unavailable(context.getString(R.string.na_no_swaptotal_line))
            val free = byName["SwapFree"] ?: return@field FieldValue.Unavailable(context.getString(R.string.na_no_swapfree_line))
            if (total == 0L) FieldValue.Unavailable(context.getString(R.string.na_swaptotal_is_0_no_swap)) else bytesValue(total - free)
        },
        // 0 to 100 on older kernels, up to 200 on newer ones: how readily the kernel swaps.
        field("memory.swap.swappiness", s(R.string.mem_swappiness), "/proc/sys/vm/swappiness") {
            File("/proc/sys/vm/swappiness").readText().trim()
        },
    )
}
