// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import io.github.paperpaladin.tattle.model.Section

/**
 * Text from the phone (a Wi-Fi or Bluetooth name, an app label) can hold anything. Markdown viewers show raw HTML,
 * so <, > and & become entities, a backtick is escaped so it opens no code span, and a backslash is doubled so it
 * cannot cancel the escape of a pipe after it.
 */
private fun plain(s: String) = s.replace("\\", "\\\\").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("`", "\\`")

/** A table cell: pipes escaped, line breaks turned into <br> so the row stays on one line. */
internal fun cell(s: String) = plain(s).replace("|", "\\|").replace("\r\n", "<br>").replace("\n", "<br>").replace("\r", "<br>")

/** A heading or bullet text: line breaks flattened. */
internal fun line(s: String) = plain(s).replace(Regex("[\r\n]+"), " ")

/** The sections, already redacted, as Markdown: a title, the metadata, then one table per section. */
fun writeMarkdown(sections: List<Section>, meta: ExportMeta, labels: ExportLabels): String = buildString {
    append("# ").append(line(labels.title)).append("\n\n")
    append("- ").append(labels.exportedAt).append(": ").append(line(meta.exportedAt)).append('\n')
    append("- ").append(labels.app).append(": ").append(line(meta.appVersionName)).append(" (").append(meta.appVersionCode).append(")\n")
    append("- ").append(labels.device).append(": ").append(line(meta.deviceModel)).append('\n')
    append("- ").append(labels.android).append(": ").append(line(meta.androidRelease)).append(" (API ").append(meta.sdk).append(")\n")
    append("- ").append(labels.redaction).append(": ").append(labels.levelName(meta.level)).append("\n\n")
    for (s in sections) {
        append("## ").append(line(s.title)).append("\n\n")
        append("| ").append(labels.label).append(" | ").append(labels.value).append(" | ").append(labels.access).append(" |\n")
        append("| --- | --- | --- |\n")
        for (f in s.fields) {
            append("| ").append(cell(f.label)).append(" | ").append(cell(labels.valueText(f.value)))
                .append(" | ").append(cell(labels.accessText(f.access))).append(" |\n")
        }
        append('\n')
    }
}
