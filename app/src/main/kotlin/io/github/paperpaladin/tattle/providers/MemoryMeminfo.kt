// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import io.github.paperpaladin.tattle.R

/**
 * /proc/meminfo as one row per line, in bytes. The system tab shows the same file as raw
 * text; this is the parsed form. The label is the kernel's own name for the value.
 */
internal fun meminfoFields(context: Context, meminfo: Result<List<MemoryLogic.MeminfoEntry>>): List<Field> {
    val entries = meminfo.getOrElse {
        return listOf(field("memory.meminfo", "/proc/meminfo", "/proc/meminfo") { throw it })
    }
    if (entries.isEmpty()) {
        return listOf(field("memory.meminfo", "/proc/meminfo", "/proc/meminfo") { FieldValue.Unavailable(context.getString(R.string.na_no_line_could_be_parsed)) })
    }
    return entries.map { entry ->
        // MemTotal is the same number as totalMem above.
        val stability = if (entry.name == "MemTotal") Stability.PER_BOOT else null // exact bytes move by a page between boots
        field("memory.meminfo.${MemoryLogic.meminfoId(entry.name)}", entry.name, "/proc/meminfo", stability = stability) {
            if (entry.bytes) bytesValue(entry.value) else entry.value
        }
    }
}
