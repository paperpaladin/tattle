// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.content.Context
import android.net.Uri
import android.provider.CalendarContract
import android.provider.ContactsContract
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.field

// One count behind one runtime permission. Without the permission the provider is not asked at all.
internal fun countField(context: Context, id: String, label: Int, source: String, uri: Uri, permission: String): Field =
    field(
        id, context.getString(label), "ContentResolver.query($source), Cursor.getCount()",
        access = Access.RuntimePermission(permission), sensitive = true,
    ) { if (holds(context, permission)) countRows(context, uri) else FieldValue.NeedsPermission(permission) }

/**
 * Counts of contacts, calendars and calendar events. Each is a number and nothing else: see
 * countRows(). READ_CONTACTS and READ_CALENDAR are in api-versions.xml from API 1.
 */
internal fun personalCountFields(context: Context): List<Field> = listOf(
    countField(
        context, "media.count.contacts", R.string.cnt_contacts, "ContactsContract.Contacts.CONTENT_URI",
        ContactsContract.Contacts.CONTENT_URI, Manifest.permission.READ_CONTACTS,
    ),
    countField(
        context, "media.count.calendars", R.string.cnt_calendars, "CalendarContract.Calendars.CONTENT_URI",
        CalendarContract.Calendars.CONTENT_URI, Manifest.permission.READ_CALENDAR,
    ),
    // Not in the inventory. The same permission opens every event in those calendars.
    countField(
        context, "media.count.calendar_events", R.string.cnt_calendar_events, "CalendarContract.Events.CONTENT_URI",
        CalendarContract.Events.CONTENT_URI, Manifest.permission.READ_CALENDAR,
    ),
)
