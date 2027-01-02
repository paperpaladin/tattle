// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import io.github.paperpaladin.tattle.model.Section
import java.io.File
import java.time.Instant

/** The cache subdirectory the FileProvider exposes. Matches res/xml/export_paths.xml. */
private const val EXPORT_DIR = "exports"

/** Redacts the sections and writes them in the chosen format. Pure: the time and labels come from the caller. */
fun renderExport(
    sections: List<Section>,
    level: RedactionLevel,
    includeAppList: Boolean,
    format: ExportFormat,
    meta: ExportMeta,
    labels: ExportLabels,
): String {
    val shown = redact(sections, level, includeAppList, labels.marker)
    val m = meta.copy(level = level)
    return when (format) {
        ExportFormat.JSON -> writeJson(shown, m, labels)
        ExportFormat.MARKDOWN -> writeMarkdown(shown, m, labels)
        ExportFormat.HTML -> writeHtml(shown, m, labels)
    }
}

/** tattle-<model>-<date>.<ext>, with anything but letters, digits and hyphens in the model squeezed to a hyphen. */
fun exportFileName(model: String, isoTime: String, format: ExportFormat): String {
    val slug = model.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "device" }
    val date = isoTime.take(10).replace(Regex("[^0-9-]"), "")
    return "tattle-$slug-$date.${format.extension}"
}

/** True for a bare file name: no separator, no dot-only name, no NUL, so it cannot leave the exports directory. */
fun isPlainFileName(name: String): Boolean =
    name.isNotEmpty() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == '\u0000' }

/** The facts about this app and phone, with the time taken now. Reads only the package manager and Build. */
@Suppress("DEPRECATION")
fun currentMeta(context: Context, level: RedactionLevel): ExportMeta {
    var name = ""
    var code = 0L
    try {
        val info = if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        name = info.versionName.orEmpty()
        code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    } catch (_: PackageManager.NameNotFoundException) {
        // Cannot happen for our own package. The document then shows an empty version.
    }
    return ExportMeta(name, code, Instant.now().toString(), level, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT)
}

/** Writes the text to a Uri from the file picker. Returns the error as text, or null on success. */
fun saveToUri(context: Context, uri: Uri, text: String): String? = try {
    val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException("openOutputStream returned null")
    out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    null
} catch (t: Throwable) {
    t.toString()
}

/**
 * Writes the text under cache/exports, after clearing older exports, and returns the Uri the
 * FileProvider gives it. Does file I/O: call it off the main thread. Throws on failure.
 */
fun prepareShare(context: Context, fileName: String, text: String): Uri {
    require(isPlainFileName(fileName)) { "unsafe export file name" }
    val dir = File(context.cacheDir, EXPORT_DIR)
    dir.mkdirs()
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, fileName)
    file.writeText(text, Charsets.UTF_8)
    return FileProvider.getUriForFile(context, context.packageName + ".exports", file)
}

/** Deletes exports left in [dir] from more than [maxAgeMillis] before [now], so a full export does not stay on disk. */
fun deleteOldExports(dir: File, now: Long, maxAgeMillis: Long) {
    dir.listFiles()?.filter { now - it.lastModified() > maxAgeMillis }?.forEach { it.delete() }
}

/** Clears the exports of earlier runs. An hour leaves time for a receiving app to finish reading a shared file. */
fun clearOldExports(context: Context) = deleteOldExports(File(context.cacheDir, EXPORT_DIR), System.currentTimeMillis(), 60 * 60 * 1000L)

/** Offers the prepared file to other apps through the share sheet. Returns the error as text, or null. */
fun offerShare(context: Context, uri: Uri, mime: String, fileName: String): String? = try {
    val send = Intent(Intent.ACTION_SEND)
        .setType(mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(fileName, uri)
    context.startActivity(Intent.createChooser(send, null))
    null
} catch (t: Throwable) {
    t.toString()
}
