// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.storage.StorageManager
import android.provider.BlockedNumberContract
import android.provider.CalendarContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Telephony
import android.provider.UserDictionary
import android.provider.VoicemailContract
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// Audit rows 71, 73 and 75 (docs/audit-status.md). One line adds this to memoryFields(), after
// callSmsCountFields(context):
//         memoryAuditRows(context),
//
// Every provider query asks for the _id column only and keeps the row count, as countRows() does, so no
// name, number, message or word is read. The owner package query is the exception: it reads
// OWNER_PACKAGE_NAME, a package name, for the newest 200 pictures.

private fun auditQueryColumn(context: Context, uri: Uri, column: String, limit: Int, sort: String?): List<String?> {
    val args = Bundle().apply {
        putInt(android.content.ContentResolver.QUERY_ARG_LIMIT, limit)
        if (sort != null) putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sort)
    }
    val cursor = context.contentResolver.query(uri, arrayOf(column), args, null)
        ?: throw IllegalStateException("query returned null: no provider answers $uri")
    return cursor.use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
}

internal fun memoryAuditRows(context: Context): List<Field> {
    fun s(id: Int, vararg args: Any) = context.getString(id, *args)
    val rows = mutableListOf<Field>()

    rows += field(
        "storage.recent_volumes", s(R.string.audit_recent_volumes), "StorageManager.getRecentStorageVolumes(), API 30",
        stability = Stability.USER_CHANGEABLE, sensitive = true, minSdk = 30,
    ) {
        context.getSystemService(StorageManager::class.java).recentStorageVolumes.map { v ->
            "${v.getDescription(context)}, ${v.state}${if (v.isRemovable) ", removable" else ""}"
        }.ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
    }

    // OWNER_PACKAGE_NAME: the app that saved each picture. From Android 14 the value is redacted unless the
    // owner is visible to the caller, and this app declares QUERY_ALL_PACKAGES.
    val mediaPermission = MemoryLogic.mediaPermission(MemoryLogic.MediaKind.IMAGES, Build.VERSION.SDK_INT)
    rows += field(
        "media.owner_packages", s(R.string.audit_owner_packages),
        "ContentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, OWNER_PACKAGE_NAME), newest 200, API 29",
        access = Access.RuntimePermission(mediaPermission), sensitive = true, minSdk = 29,
    ) {
        if (!holds(context, mediaPermission)) return@field FieldValue.NeedsPermission(mediaPermission)
        val owners = auditQueryColumn(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.MediaColumns.OWNER_PACKAGE_NAME, 200, "date_added DESC")
        val named = owners.filterNotNull().groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        if (named.isEmpty()) FieldValue.Unavailable(context.resources.getQuantityString(R.plurals.audit_owner_none, owners.size, owners.size)) else named.joinToString(", ") { "${it.key} (${it.value})" }
    }

    // Personal data providers. The ones behind a runtime permission use the shared countField().
    rows += countField(
        context, "media.provider.profile_contact", R.string.audit_profile_contact, "ContactsContract.Profile.CONTENT_URI",
        ContactsContract.Profile.CONTENT_URI, Manifest.permission.READ_CONTACTS,
    )
    rows += field(
        "media.provider.sim_contacts", s(R.string.audit_sim_contacts), "SimPhonebookContract.SimRecords.getContentUri(subscriptionId, EF_ADN), API 31",
        access = Access.RuntimePermission(Manifest.permission.READ_CONTACTS), sensitive = true, minSdk = 31,
    ) {
        if (!holds(context, Manifest.permission.READ_CONTACTS)) return@field FieldValue.NeedsPermission(Manifest.permission.READ_CONTACTS)
        val subscription = android.telephony.SubscriptionManager.getDefaultSubscriptionId()
        countRows(context, android.provider.SimPhonebookContract.SimRecords.getContentUri(subscription, android.provider.SimPhonebookContract.ElementaryFiles.EF_ADN))
    }
    rows += field(
        "media.provider.calendar_accounts", s(R.string.audit_calendar_accounts), "ContentResolver.query(CalendarContract.Calendars.CONTENT_URI, ACCOUNT_NAME)",
        access = Access.RuntimePermission(Manifest.permission.READ_CALENDAR), sensitive = true,
    ) {
        if (!holds(context, Manifest.permission.READ_CALENDAR)) return@field FieldValue.NeedsPermission(Manifest.permission.READ_CALENDAR)
        auditQueryColumn(context, CalendarContract.Calendars.CONTENT_URI, CalendarContract.Calendars.ACCOUNT_NAME, 100, null)
            .filterNotNull().distinct().ifEmpty { FieldValue.Unavailable(s(R.string.audit_none)) }
    }
    rows += field(
        "media.provider.call_log_locations", s(R.string.audit_call_locations), "ContentResolver.query(CallLog.Locations.CONTENT_URI), API 31",
        access = Access.RuntimePermission(Manifest.permission.READ_CALL_LOG), sensitive = true, minSdk = 31,
    ) {
        if (!holds(context, Manifest.permission.READ_CALL_LOG)) return@field FieldValue.NeedsPermission(Manifest.permission.READ_CALL_LOG)
        countRows(context, CallLog.Locations.CONTENT_URI)
    }
    // These need the default dialer, a system role, or a signature permission. They are asked anyway.
    rows += field(
        "media.provider.blocked_numbers", s(R.string.audit_blocked_numbers), "BlockedNumberContract.canCurrentUserBlockNumbers(), BlockedNumbers.CONTENT_URI",
        access = Access.SpecialAccess("Default phone app role"), sensitive = true,
    ) {
        if (!BlockedNumberContract.canCurrentUserBlockNumbers(context)) {
            FieldValue.Unavailable(s(R.string.audit_blocked_numbers_cannot))
        } else {
            countRows(context, BlockedNumberContract.BlockedNumbers.CONTENT_URI)
        }
    }
    rows += field(
        "media.provider.voicemail", s(R.string.audit_voicemail), "ContentResolver.query(VoicemailContract.Voicemails.CONTENT_URI)",
        access = Access.Shizuku, sensitive = true,
    ) { countRows(context, VoicemailContract.Voicemails.CONTENT_URI) }
    rows += field(
        "media.provider.user_dictionary", s(R.string.audit_user_dictionary), "ContentResolver.query(UserDictionary.Words.CONTENT_URI)",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { countRows(context, UserDictionary.Words.CONTENT_URI) }
    rows += field(
        "media.provider.carriers", s(R.string.audit_carriers), "ContentResolver.query(Telephony.Carriers.CONTENT_URI)",
        stability = Stability.USER_CHANGEABLE, sensitive = true,
    ) { countRows(context, Telephony.Carriers.CONTENT_URI) }
    return rows
}
