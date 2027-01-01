// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

// The platform's kilobytes are 1024 bytes, so the unit is KiB: "1000 kB" beside "1.02 MB" contradicted itself.
internal fun kilobytes(kb: Long): FieldValue = FieldValue.Ok(kb.toString(), "KiB (${MemoryLogic.humanBytes(kb * 1024)})")

/**
 * Memory figures for this app's own process. None is in the inventory. An app can always
 * read these about itself; reading them for another process is what needs privilege.
 */
internal fun processMemoryFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val runtime = Runtime.getRuntime()
    val debug = runCatching { Debug.MemoryInfo().also { Debug.getMemoryInfo(it) } }
    return listOf(
        field("memory.process.heap_max", s(R.string.mem_heap_max), "Runtime.maxMemory()") { bytesValue(runtime.maxMemory()) },
        field("memory.process.heap_total", s(R.string.mem_heap_total), "Runtime.totalMemory()") { bytesValue(runtime.totalMemory()) },
        field("memory.process.heap_free", s(R.string.mem_heap_free), "Runtime.freeMemory()") { bytesValue(runtime.freeMemory()) },
        field("memory.process.native_heap_size", s(R.string.mem_native_size), "Debug.getNativeHeapSize()") {
            bytesValue(Debug.getNativeHeapSize())
        },
        field("memory.process.native_heap_allocated", s(R.string.mem_native_allocated), "Debug.getNativeHeapAllocatedSize()") {
            bytesValue(Debug.getNativeHeapAllocatedSize())
        },
        field("memory.process.native_heap_free", s(R.string.mem_native_free), "Debug.getNativeHeapFreeSize()") {
            bytesValue(Debug.getNativeHeapFreeSize())
        },
        field("memory.process.pss", s(R.string.mem_pss), "Debug.getPss()") { kilobytes(Debug.getPss()) },
        // API 35. The unit is taken to be kB like getPss(); the reference page was not checked for it.
        field("memory.process.rss", s(R.string.mem_rss), "Debug.getRss()", minSdk = 35) { kilobytes(Debug.getRss()) },
        field("memory.process.total_pss", s(R.string.mem_total_pss), "Debug.getMemoryInfo(), MemoryInfo.getTotalPss()") {
            kilobytes(debug.getOrThrow().totalPss.toLong())
        },
        field("memory.process.private_dirty", s(R.string.mem_private_dirty), "Debug.getMemoryInfo(), MemoryInfo.getTotalPrivateDirty()") {
            kilobytes(debug.getOrThrow().totalPrivateDirty.toLong())
        },
        field("memory.process.shared_dirty", s(R.string.mem_shared_dirty), "Debug.getMemoryInfo(), MemoryInfo.getTotalSharedDirty()") {
            kilobytes(debug.getOrThrow().totalSharedDirty.toLong())
        },
        // The named statistics (summary.java-heap, summary.native-heap, summary.graphics and so on), in kB.
        field("memory.process.stats", s(R.string.mem_stats), "Debug.getMemoryInfo(), MemoryInfo.getMemoryStats()") {
            debug.getOrThrow().memoryStats.toSortedMap().map { "${it.key}=${it.value}" }
        },
        field("memory.process.state", s(R.string.mem_state), "ActivityManager.getMyMemoryState()") {
            val state = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }
            "importance=${state.importance}, lastTrimLevel=${state.lastTrimLevel}"
        },
    )
}
