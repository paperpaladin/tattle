// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Runs when a widget is tapped. It redraws every Tattle widget once and ends. Nothing is scheduled
 * and no service is started: a widget only ever shows the values read at its last update.
 */
class WidgetTapCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WidgetRefresh.updateAll(context)
    }
}

internal object WidgetRefresh {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Redraws the widgets, if any are on the home screen. A failure leaves the old values showing. */
    suspend fun updateAll(context: Context) {
        val app = context.applicationContext
        try {
            SmallWidget().updateAll(app)
            ConfigurableWidget().updateAll(app)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A widget host that is gone or a state file that cannot be read: keep what is showing.
        }
    }

    /** For callers outside a coroutine, such as the main screen coming to the front. Returns at once. */
    fun requestAll(context: Context) {
        val app = context.applicationContext
        scope.launch { updateAll(app) }
    }
}
