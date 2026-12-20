// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// The keys are machine keys and stay in English. Key order is declaration order.

@Serializable
data class ExportDoc(
    val format: String,
    val app: String,
    val appVersionCode: Long,
    val exportedAt: String,
    val redaction: String,
    val deviceModel: String,
    val androidRelease: String,
    val sdk: Int,
    val sections: List<ExportSection>,
)

@Serializable
data class ExportSection(val id: String, val title: String, val fields: List<ExportField>)

@Serializable
data class ExportField(
    val id: String,
    val label: String,
    /** ok, unavailable, blocked, needs_permission or unsupported. */
    val state: String,
    val text: String? = null,
    val unit: String? = null,
    val reason: String? = null,
    val exception: String? = null,
    val permission: String? = null,
    val minSdk: Int? = null,
    val source: String,
    /** none, normal, runtime, special, shizuku or root. */
    val access: String,
    val accessName: String? = null,
    val stability: String? = null,
    val sensitive: Boolean,
    val redacted: Boolean,
)

private val json = Json {
    prettyPrint = true
    prettyPrintIndent = "  "
    encodeDefaults = true
    explicitNulls = false
}

private fun accessKey(a: Access) = when (a) {
    Access.None -> "none"
    is Access.NormalPermission -> "normal"
    is Access.RuntimePermission -> "runtime"
    is Access.SpecialAccess -> "special"
    Access.Shizuku -> "shizuku"
    Access.Root -> "root"
}

private fun toDto(f: Field, marker: String): ExportField {
    val base = ExportField(
        id = f.id, label = f.label, state = "", source = f.source,
        access = accessKey(f.access), accessName = accessName(f.access),
        stability = f.stability?.name, sensitive = f.sensitive, redacted = isRedacted(f, marker),
    )
    return when (val v = f.value) {
        is FieldValue.Ok -> base.copy(state = "ok", text = v.text, unit = v.unit)
        is FieldValue.Unavailable -> base.copy(state = "unavailable", reason = v.reason)
        is FieldValue.Blocked -> base.copy(state = "blocked", exception = v.exceptionText)
        is FieldValue.NeedsPermission -> base.copy(state = "needs_permission", permission = v.permission)
        is FieldValue.Unsupported -> base.copy(state = "unsupported", minSdk = v.minSdk)
    }
}

/** The sections, already redacted, as pretty-printed JSON. */
fun writeJson(sections: List<Section>, meta: ExportMeta, labels: ExportLabels): String {
    val doc = ExportDoc(
        format = "tattle-export-1",
        app = meta.appVersionName,
        appVersionCode = meta.appVersionCode,
        exportedAt = meta.exportedAt,
        redaction = meta.level.name.lowercase(),
        deviceModel = meta.deviceModel,
        androidRelease = meta.androidRelease,
        sdk = meta.sdk,
        sections = sections.map { s -> ExportSection(s.id, s.title, s.fields.map { toDto(it, labels.marker) }) },
    )
    return json.encodeToString(doc)
}
