// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import android.content.ContentResolver
import android.content.Context
import android.provider.Settings
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.providers.FingerprintHash
import io.github.paperpaladin.tattle.providers.settingsIsSensitive

private const val MAX_VALUE_CHARS = 300

/**
 * The three Settings tables through `settings list`. Per table: a summary with the number of keys, and one row for
 * each key the app's own read cannot return. "Cannot return" is tested directly, by asking the content resolver
 * for that key as an ordinary app would, so the comparison does not depend on which keys the settings tab chose to
 * show. A key whose elevated value is the text "null" is skipped, since the app's own read would also say null.
 */
internal fun settingsRows(run: ElevatedRun): List<Field> {
    val context = run.context
    val resolver = context.contentResolver
    val tables = listOf<Pair<String, (ContentResolver, String) -> String?>>(
        "global" to { r, k -> Settings.Global.getString(r, k) },
        "secure" to { r, k -> Settings.Secure.getString(r, k) },
        "system" to { r, k -> Settings.System.getString(r, k) },
    )
    return tables.flatMap { (table, ownRead) -> tableRows(run, context, resolver, table, ownRead) }
}

private fun tableRows(run: ElevatedRun, context: Context, resolver: ContentResolver, table: String, ownRead: (ContentResolver, String) -> String?): List<Field> {
    var hidden = emptyList<Pair<String, String>>()
    val command = "settings list $table"
    val summary = run.row("elevated.settings.$table.summary", context.getString(R.string.elevated_settings_summary, table), command) {
        val all = parseSettingsList(run.text(command, 8000))
        hidden = all.filter { (key, value) ->
            value != "null" && try { ownRead(resolver, key) == null } catch (_: Throwable) { true }
        }
        context.resources.getQuantityString(R.plurals.elevated_settings_summary_value, all.size, all.size, hidden.size)
    }
    val ids = FingerprintHash.uniqueIds("elevated.settings.$table", listOf("summary") + hidden.map { it.first }).drop(1)
    return listOf(summary) + hidden.mapIndexed { i, (key, value) ->
        run.row(
            ids[i], context.getString(R.string.elevated_settings_key, table, key), command,
            stability = Stability.USER_CHANGEABLE, sensitive = settingsIsSensitive(key),
        ) { value.take(MAX_VALUE_CHARS).ifEmpty { "(empty)" } }
    }
}

/** `pm list features`, compared by count with the app's own PackageManager list, plus the names only the elevated list has. */
internal fun featureRows(run: ElevatedRun): List<Field> {
    val context = run.context
    var only: List<String>? = null
    val summary = run.row("elevated.features.summary", context.getString(R.string.elevated_features_summary), "pm list features") {
        val elevated = parseFeatureNames(run.text("pm list features", 8000))
        val own = context.packageManager.systemAvailableFeatures.orEmpty().mapNotNull { it.name }.toSet()
        only = elevated.filter { it !in own }
        context.resources.getQuantityString(R.plurals.elevated_features_value, elevated.size, elevated.size, own.size)
    }
    val names = run.row("elevated.features.only", context.getString(R.string.elevated_features_only), "pm list features") {
        (only ?: throw IllegalStateException("the feature list could not be read")).joinToString(", ").ifEmpty { context.getString(R.string.elevated_none) }
    }
    return listOf(summary, names)
}
