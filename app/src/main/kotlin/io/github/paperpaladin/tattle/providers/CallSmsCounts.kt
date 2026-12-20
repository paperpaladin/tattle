// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.Manifest
import android.content.Context
import android.provider.CallLog
import android.provider.Telephony
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Field

/**
 * Counts of call log entries and text messages, as numbers only: see countRows().
 * READ_CALL_LOG (API 16) and READ_SMS are runtime permissions. Google Play restricts both to
 * a short list of uses, such as the default phone or SMS app. This app is distributed through
 * F-Droid and GitHub, where that policy does not apply. On a device with no telephony the
 * provider may be missing, and the row then shows that.
 */
internal fun callSmsCountFields(context: Context): List<Field> = listOf(
    countField(
        context, "media.count.call_log", R.string.cnt_call_log, "CallLog.Calls.CONTENT_URI",
        CallLog.Calls.CONTENT_URI, Manifest.permission.READ_CALL_LOG,
    ),
    countField(
        context, "media.count.sms", R.string.cnt_sms, "Telephony.Sms.CONTENT_URI",
        Telephony.Sms.CONTENT_URI, Manifest.permission.READ_SMS,
    ),
)
