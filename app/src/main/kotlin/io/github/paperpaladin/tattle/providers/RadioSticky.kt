// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.content.Intent
import android.content.IntentFilter

/**
 * The last broadcast of an action that the system keeps as sticky. Passing no receiver reads it and registers nothing, and
 * it needs no permission. Null in the result means no such broadcast has been sent since boot (or the release no longer
 * keeps it). A failure is returned as the exception so the row shows it.
 */
internal fun radioSticky(context: Context, action: String): Result<Intent?> =
    runCatching { context.registerReceiver(null, IntentFilter(action)) }

/** Every extra of a broadcast as key to value. The values are of unknown type, so the old untyped getter is the point. */
@Suppress("DEPRECATION")
internal fun radioExtrasOf(intent: Intent): Map<String, Any?> {
    val bundle = intent.extras ?: return emptyMap()
    return bundle.keySet().associateWith { bundle.get(it) }
}
