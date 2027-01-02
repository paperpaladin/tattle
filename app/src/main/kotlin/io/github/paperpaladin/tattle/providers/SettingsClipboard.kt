// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.view.textclassifier.TextClassifier
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import java.time.Instant

// Clipboard metadata only. The content of the clip is never read here: no getPrimaryClip(), no
// ClipData.Item, no coerceToText(). Only hasPrimaryClip() and the ClipDescription are used.
//
// Documented, not observed on a device: the docs audit (row 24) says that on Android 12 and later the
// description can be read without the paste notification, which appears only when an app reads the clip
// itself. Also from the docs: since Android 10 only the focused app or the default input method can read
// the clipboard at all, so a read made while this app is not in the foreground may come back empty.
//
// API levels from api-versions.xml 37.2: getTimestamp 26, getClassificationStatus and getConfidenceScore(String)
// and isStyledText 31 (the spec says 31/33; the 33 is the EXTRA_IS_SENSITIVE constant), EXTRA_IS_SENSITIVE 33.
//
// A "read clipboard on tap" button is not part of this section: see the report for the hook it would need.

fun settingsClipboardFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val cm = context.getSystemService(ClipboardManager::class.java)
    val rows = mutableListOf<Field>()
    // One read of the description serves every row below.
    val description = runCatching { cm.primaryClipDescription }
    val noClip = { FieldValue.Unavailable(s(R.string.settings_clipboard_empty)) }

    rows += field(
        "clipboard.has_clip", s(R.string.settings_clipboard_has), "ClipboardManager.hasPrimaryClip()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { cm.hasPrimaryClip() }
    rows += field(
        "clipboard.label", s(R.string.settings_clipboard_label), "ClipboardManager.getPrimaryClipDescription().getLabel()",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) {
        val d = description.getOrThrow() ?: return@field noClip()
        d.label?.toString() ?: s(R.string.settings_clipboard_no_label)
    }
    rows += field(
        "clipboard.mime_types", s(R.string.settings_clipboard_mime), "ClipDescription.getMimeTypeCount(), getMimeType(int)",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) {
        val d = description.getOrThrow() ?: return@field noClip()
        (0 until d.mimeTypeCount).map { d.getMimeType(it) }
    }
    rows += field(
        "clipboard.timestamp", s(R.string.settings_clipboard_time), "ClipDescription.getTimestamp()",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 26,
    ) {
        val d = description.getOrThrow() ?: return@field noClip()
        Instant.ofEpochMilli(d.timestamp).toString()
    }
    rows += field(
        "clipboard.styled", s(R.string.settings_clipboard_styled), "ClipDescription.isStyledText()",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 31,
    ) { description.getOrThrow()?.isStyledText ?: noClip() }
    rows += field(
        "clipboard.classification", s(R.string.settings_clipboard_class), "ClipDescription.getClassificationStatus()",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 31,
    ) {
        val d = description.getOrThrow() ?: return@field noClip()
        settingsClassificationStatus(d.classificationStatus)
    }
    // Scores for the entity types the text classifier knows. Only complete once the status is "complete".
    rows += field(
        "clipboard.confidence", s(R.string.settings_clipboard_scores), "ClipDescription.getConfidenceScore(String)",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 31,
    ) {
        val d = description.getOrThrow() ?: return@field noClip()
        listOf(
            TextClassifier.TYPE_URL, TextClassifier.TYPE_EMAIL, TextClassifier.TYPE_PHONE, TextClassifier.TYPE_ADDRESS,
            TextClassifier.TYPE_DATE, TextClassifier.TYPE_DATE_TIME, TextClassifier.TYPE_FLIGHT_NUMBER,
        ).joinToString(", ") { "$it ${"%.2f".format(java.util.Locale.ROOT, d.getConfidenceScore(it))}" }
    }
    // Set by the copying app, for example a password manager. A clip flagged sensitive is hidden from the preview.
    rows += field(
        "clipboard.flags", s(R.string.settings_clipboard_flags), "ClipDescription.getExtras(), EXTRA_IS_SENSITIVE",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 33,
    ) {
        val d = description.getOrThrow() ?: return@field noClip()
        "marked sensitive ${d.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) ?: false}"
    }
    rows += field(
        "clipboard.content", s(R.string.settings_clipboard_content), "ClipboardManager.getPrimaryClip(), not called",
    ) { FieldValue.Unavailable(s(R.string.settings_clipboard_not_read)) }
    return rows
}
