// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import android.content.Context
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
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
    private val RefreshedKey = longPreferencesKey("refreshed")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Redraws the widgets, if any are on the home screen. A failure leaves the old values showing. */
    suspend fun updateAll(context: Context) {
        val app = context.applicationContext
        try {
            val manager = GlanceAppWidgetManager(app)
            for (widget in listOf(SmallWidget(), ConfigurableWidget())) {
                for (id in manager.getGlanceIds(widget.javaClass)) {
                    // The change of state is what makes a widget drawn moments ago read its values again.
                    updateAppWidgetState(app, id) { it[RefreshedKey] = System.currentTimeMillis() }
                    widget.update(app, id)
                }
            }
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
