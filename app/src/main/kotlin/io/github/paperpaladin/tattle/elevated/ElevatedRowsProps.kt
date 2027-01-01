// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.providers.FingerprintHash
import io.github.paperpaladin.tattle.providers.isSensitiveProp
import io.github.paperpaladin.tattle.providers.parseGetprop

/**
 * `getprop` read with elevated access, compared with the app's own getprop. A summary row gives both counts. Then
 * one row per property that only the elevated read returns: the difference is the finding, so the properties the
 * app can already read (the other hundreds) are not repeated here.
 */
internal fun getpropRows(run: ElevatedRun): List<Field> {
    val context = run.context
    var elevated = emptyMap<String, String>()
    var own: Map<String, String>? = null
    val summary = run.row("elevated.getprop.summary", context.getString(R.string.elevated_getprop_summary), "getprop") {
        elevated = parseGetprop(run.text("getprop"))
        // The app's own read is a plain process without su or Shizuku, so this comparison is the app's normal view.
        val mine = try {
            val r = runProcess(listOf("getprop"), 3000)
            if (r.failure != null || r.exitCode != 0) throw IllegalStateException(r.failure ?: "exit code ${r.exitCode}")
            parseGetprop(r.stdout).also { own = it }
        } catch (t: Throwable) {
            return@row context.resources.getQuantityString(R.plurals.elevated_getprop_own_failed, elevated.size, elevated.size, t.toString())
        }
        context.resources.getQuantityString(R.plurals.elevated_getprop_summary_value, elevated.size, elevated.size, mine.size, (elevated.keys - mine.keys).size)
    }
    val mine = own ?: return listOf(summary)
    val only = elevated.filterKeys { it !in mine }.toSortedMap()
    val ids = FingerprintHash.uniqueIds("elevated.getprop.only", only.keys.toList())
    return listOf(summary) + only.entries.mapIndexed { i, (name, value) ->
        val sensitive = isSensitiveProp(name)
        run.row(
            ids[i], "${context.getString(R.string.elevated_getprop_only)}: $name", "getprop $name",
            stability = if (sensitive && name.contains("serial")) Stability.PERMANENT_HARDWARE else null,
            sensitive = sensitive,
        ) { value.trim() }
    }
}
