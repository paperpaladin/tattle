// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.BaseColumns
import android.provider.MediaStore
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field
import io.github.paperpaladin.tattle.providers.MemoryLogic.MediaAccess
import io.github.paperpaladin.tattle.providers.MemoryLogic.MediaKind

internal fun holds(context: Context, permission: String): Boolean =
    context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/**
 * The number of rows a provider returns for a collection. Only the row ID column is asked
 * for and only the count is kept, so no name, number, message or picture is ever read.
 */
internal fun countRows(context: Context, uri: Uri, unit: String? = null): FieldValue {
    val cursor = context.contentResolver.query(uri, arrayOf(BaseColumns._ID), null, null, null)
        ?: throw IllegalStateException("query returned null: no provider answers $uri")
    return cursor.use { FieldValue.Ok(it.count.toString(), unit) }
}

/**
 * Counts of photos, videos and audio files in MediaStore. Which permission opens them
 * depends on the Android version (developer.android.com, "Access media files from shared
 * storage" and "Grant partial access to photos and videos"):
 * - Android 9 and lower: READ_EXTERNAL_STORAGE "to access any media file".
 * - Android 10 to 12L: no permission for media this app added itself, READ_EXTERNAL_STORAGE
 *   for other apps' media.
 * - Android 13 and later: READ_MEDIA_IMAGES, READ_MEDIA_VIDEO and READ_MEDIA_AUDIO, one per
 *   kind. targetSdk-dependent: for an app that targets 33 or later READ_EXTERNAL_STORAGE no
 *   longer opens media there, which is why the manifest should cap it at maxSdkVersion 32.
 * - Android 14 and later: the user can pick single photos and videos instead of granting
 *   everything. The app then holds READ_MEDIA_VISUAL_USER_SELECTED only. targetSdk-dependent:
 *   the choice is offered to apps that target 34 or later (and to those that target 33 and
 *   declare the permission); an app that targets 34 or later and does not declare
 *   READ_MEDIA_VISUAL_USER_SELECTED is given a temporary grant of the full permissions instead.
 * The inventory describes partial access as a property of READ_MEDIA_IMAGES; in the
 * reference it is this separate permission.
 */
// The permission names from later API levels are compile-time strings. Checking one on an
// older device just answers "denied".
@SuppressLint("InlinedApi")
internal fun mediaCountFields(context: Context): List<Field> {
    fun s(id: Int) = context.getString(id)
    val sdk = Build.VERSION.SDK_INT
    val access = MemoryLogic.mediaAccess(
        sdk,
        readExternal = holds(context, Manifest.permission.READ_EXTERNAL_STORAGE),
        images = holds(context, Manifest.permission.READ_MEDIA_IMAGES),
        video = holds(context, Manifest.permission.READ_MEDIA_VIDEO),
        userSelected = holds(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED),
    )
    val accessRow = field(
        "media.count.access", s(R.string.cnt_media_access),
        "Context.checkSelfPermission(): READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_VISUAL_USER_SELECTED, READ_EXTERNAL_STORAGE",
    ) {
        when (access) {
            MediaAccess.NONE -> s(R.string.cnt_media_access_none)
            MediaAccess.PARTIAL -> s(R.string.cnt_media_access_partial)
            MediaAccess.FULL -> s(R.string.cnt_media_access_full)
        }
    }
    // "external" covers every shared volume and is the only name there is before API 29.
    val kinds = listOf(
        Triple(MediaKind.IMAGES, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Images" to R.string.cnt_images),
        Triple(MediaKind.VIDEO, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Video" to R.string.cnt_video),
        Triple(MediaKind.AUDIO, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "Audio" to R.string.cnt_audio),
    )
    val counts = kinds.flatMap { (kind, uri, names) ->
        val (table, label) = names
        val id = "media.count.${table.lowercase()}"
        val source = "ContentResolver.query(MediaStore.$table.Media.EXTERNAL_CONTENT_URI), Cursor.getCount()"
        val permission = MemoryLogic.mediaPermission(kind, sdk)
        val granted = holds(context, permission)
        // Partial access covers photos and videos only. There is no such thing for audio.
        val partial = !granted && kind != MediaKind.AUDIO && access == MediaAccess.PARTIAL
        listOf(
            field(id, s(label), source, access = Access.RuntimePermission(permission), sensitive = true) {
                when {
                    granted -> countRows(context, uri)
                    partial -> countRows(context, uri, s(R.string.cnt_unit_selected))
                    else -> FieldValue.NeedsPermission(permission)
                }
            },
            // The same query with no permission held. On Android 10 and later it returns the
            // media this app added itself (after a reinstall those count as another app's).
            // On Android 9 and lower the reference says the permission is needed for any
            // media file, so a SecurityException is expected there. Either way the row shows
            // what came back. Once the permission is granted this cannot be measured.
            field("$id.without_permission", context.getString(R.string.cnt_without_permission, s(label)), source) {
                if (granted || partial) FieldValue.Unavailable("the permission is granted, so the query no longer shows this")
                else countRows(context, uri)
            },
        )
    }
    return listOf(accessRow) + counts + listOf(
        // Every kind of file MediaStore indexes, as this app is allowed to see it. With no
        // permission that is this app's own files. With a media permission the media of that
        // kind is added. Other apps' documents and downloads never appear here; those need
        // the file picker or all-files access.
        field("media.count.files", s(R.string.cnt_files), "ContentResolver.query(MediaStore.Files.getContentUri(\"external\")), Cursor.getCount()") {
            countRows(context, MediaStore.Files.getContentUri("external"))
        },
        // API 29. Only the downloads this app made: the reference says other apps' downloads need the Storage Access Framework.
        field("media.count.downloads", s(R.string.cnt_downloads), "ContentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI), Cursor.getCount()", minSdk = 29) {
            countRows(context, MediaStore.Downloads.EXTERNAL_CONTENT_URI)
        },
        // The internal volume holds the system's own ringtones, alarms and notification
        // sounds. From memory, not found in the reference: it is readable with no permission.
        field("media.count.internal_audio", s(R.string.cnt_internal_audio), "ContentResolver.query(MediaStore.Audio.Media.INTERNAL_CONTENT_URI), Cursor.getCount()") {
            countRows(context, MediaStore.Audio.Media.INTERNAL_CONTENT_URI)
        },
        field("media.count.internal_images", s(R.string.cnt_internal_images), "ContentResolver.query(MediaStore.Images.Media.INTERNAL_CONTENT_URI), Cursor.getCount()") {
            countRows(context, MediaStore.Images.Media.INTERNAL_CONTENT_URI)
        },
        mediaLocationField(context),
    )
}

/**
 * ACCESS_MEDIA_LOCATION, API 29, a runtime permission. Under scoped storage the system
 * strips the GPS position from a photo's EXIF data before handing the photo to an app. An
 * app that holds this permission and asks for the original with MediaStore.setRequireOriginal()
 * gets the position too. Videos are different: the reference reads a video's location with
 * MediaMetadataRetriever and says no extra permission is needed. No photo is opened here.
 */
@SuppressLint("InlinedApi")
private fun mediaLocationField(context: Context): Field {
    val permission = Manifest.permission.ACCESS_MEDIA_LOCATION
    return field(
        "media.count.location", context.getString(R.string.cnt_media_location), "Context.checkSelfPermission(ACCESS_MEDIA_LOCATION)",
        access = Access.RuntimePermission(permission),
    ) {
        when {
            Build.VERSION.SDK_INT < 29 -> context.getString(R.string.cnt_media_location_before_29)
            holds(context, permission) -> context.getString(R.string.cnt_media_location_granted)
            else -> FieldValue.NeedsPermission(permission)
        }
    }
}
