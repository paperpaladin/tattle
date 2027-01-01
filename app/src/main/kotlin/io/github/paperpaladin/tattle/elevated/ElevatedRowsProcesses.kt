// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field

private const val TOP_PROCESSES = 20

/**
 * Running processes from `ps -A`: the count, and the twenty with the largest resident memory. An ordinary app sees
 * only its own processes, so this is the data of a task monitor.
 */
internal fun processRows(run: ElevatedRun): List<Field> {
    val context = run.context
    val command = "ps -A -o PID,USER,RSS,NAME"
    var top = emptyList<ProcessRow>()
    val summary = run.row("elevated.ps.summary", context.getString(R.string.elevated_ps_summary), command) {
        val all = parsePs(run.text(command))
        top = topByRss(all, TOP_PROCESSES)
        context.resources.getQuantityString(R.plurals.elevated_ps_count, all.size, all.size)
    }
    return listOf(summary) + top.mapIndexed { i, p ->
        run.row("elevated.ps.top.${i + 1}", context.getString(R.string.elevated_ps_top, i + 1, p.name), command) {
            context.getString(R.string.elevated_ps_top_value, p.rssKb / 1024, p.pid, p.user)
        }
    }
}
