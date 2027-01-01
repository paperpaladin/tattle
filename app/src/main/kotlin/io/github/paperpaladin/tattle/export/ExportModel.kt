// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import android.content.res.Resources
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.FieldValue

/** What the document says about itself. The time is passed in so the writers stay pure. */
data class ExportMeta(
    val appVersionName: String,
    val appVersionCode: Long,
    val exportedAt: String,
    val level: RedactionLevel,
    val deviceModel: String,
    val androidRelease: String,
    val sdk: Int,
)

enum class ExportFormat(val extension: String, val mime: String) {
    JSON("json", "application/json"),
    MARKDOWN("md", "text/markdown"),
    HTML("html", "text/html"),
}

/** Every word the documents contain apart from the data. Resource-backed, so they can be translated. */
data class ExportLabels(
    val title: String,
    val exportedAt: String,
    val app: String,
    val device: String,
    val android: String,
    val redaction: String,
    val levelFull: String,
    val levelIdentifiers: String,
    val levelSpec: String,
    val label: String,
    val value: String,
    val access: String,
    val source: String,
    val stability: String,
    val sensitive: String,
    val searchHint: String,
    val marker: String,
    val accessNone: String,
    val accessNormal: String,
    val accessRuntime: String,
    val accessSpecial: String,
    val accessShizuku: String,
    val accessRoot: String,
    /** Format strings: %s is the reason, exception text or permission, %d the API level. */
    val unavailable: String,
    val blocked: String,
    val needsPermission: String,
    val unsupported: String,
) {
    fun levelName(level: RedactionLevel) = when (level) {
        RedactionLevel.FULL -> levelFull
        RedactionLevel.IDENTIFIERS_REDACTED -> levelIdentifiers
        RedactionLevel.SPEC_SHEET -> levelSpec
    }

    fun valueText(v: FieldValue): String = when (v) {
        is FieldValue.Ok -> if (v.unit == null) v.text else "${v.text} ${v.unit}"
        is FieldValue.Unavailable -> unavailable.format(v.reason)
        is FieldValue.Blocked -> blocked.format(v.exceptionText)
        is FieldValue.NeedsPermission -> needsPermission.format(v.permission)
        // The report is in English, so its numbers use ASCII digits whatever the phone's language.
        is FieldValue.Unsupported -> unsupported.format(java.util.Locale.ROOT, v.minSdk)
    }

    /** The tier name alone, for a small label. */
    fun accessTier(a: Access): String = when (a) {
        Access.None -> accessNone
        is Access.NormalPermission -> accessNormal
        is Access.RuntimePermission -> accessRuntime
        is Access.SpecialAccess -> accessSpecial
        Access.Shizuku -> accessShizuku
        Access.Root -> accessRoot
    }

    /** The tier, then the permission or special access it needs, if it names one. */
    fun accessText(a: Access): String {
        val name = accessName(a)
        return if (name == null) accessTier(a) else "${accessTier(a)}: $name"
    }
}

fun accessName(a: Access): String? = when (a) {
    is Access.NormalPermission -> a.name
    is Access.RuntimePermission -> a.name
    is Access.SpecialAccess -> a.name
    else -> null
}

fun exportLabels(res: Resources) = ExportLabels(
    title = res.getString(R.string.export_doc_title),
    exportedAt = res.getString(R.string.export_doc_exported_at),
    app = res.getString(R.string.export_doc_app),
    device = res.getString(R.string.export_doc_device),
    android = res.getString(R.string.export_doc_android),
    redaction = res.getString(R.string.export_doc_redaction),
    levelFull = res.getString(R.string.export_doc_level_full),
    levelIdentifiers = res.getString(R.string.export_doc_level_identifiers),
    levelSpec = res.getString(R.string.export_doc_level_spec),
    label = res.getString(R.string.export_doc_label),
    value = res.getString(R.string.export_doc_value),
    access = res.getString(R.string.export_doc_access),
    source = res.getString(R.string.export_doc_source),
    stability = res.getString(R.string.export_doc_stability),
    sensitive = res.getString(R.string.export_doc_sensitive),
    searchHint = res.getString(R.string.export_doc_search_hint),
    marker = res.getString(R.string.export_doc_marker),
    accessNone = res.getString(R.string.access_none),
    accessNormal = res.getString(R.string.access_normal),
    accessRuntime = res.getString(R.string.access_runtime),
    accessSpecial = res.getString(R.string.access_special),
    accessShizuku = res.getString(R.string.access_shizuku),
    accessRoot = res.getString(R.string.access_root),
    unavailable = res.getString(R.string.value_unavailable),
    blocked = res.getString(R.string.value_blocked),
    needsPermission = res.getString(R.string.value_needs_permission),
    unsupported = res.getString(R.string.value_unsupported),
)
