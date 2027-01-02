// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.widget

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.ui.TattleTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Opened by the launcher when the configurable widget is added, and again to reconfigure it. A
 * plain list of switches, at most four on, and Save. Backing out leaves the result cancelled, so
 * the launcher drops a widget that was never configured.
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        val glanceId: GlanceId? = try {
            GlanceAppWidgetManager(this).getGlanceIdBy(intent)
        } catch (e: Exception) {
            null
        }
        val appWidgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (glanceId == null || appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val context: Context = applicationContext
        setContent {
            TattleTheme(amoled = false) {
                val scope = rememberCoroutineScope()
                // Kept in saved state, encoded: a language change or the process being killed recreates this
                // screen, and the choices not yet saved went back to the stored ones.
                var encoded by rememberSaveable { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) { if (encoded == null) encoded = WidgetLogic.encode(loadSelection(context, glanceId)) }
                encoded?.let(WidgetLogic::decode)?.let { current ->
                    ConfigScreen(
                        selection = current,
                        onChange = { encoded = WidgetLogic.encode(it) },
                        onSave = {
                            scope.launch {
                                save(context, glanceId, current)
                                setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                                finish()
                            }
                        },
                        onCancel = { finish() },
                    )
                }
            }
        }
    }

    /** The widget's saved choice, the default for a new widget, or the default again when the state cannot be read. */
    private suspend fun loadSelection(context: Context, id: GlanceId): List<WidgetValue> {
        val stored: String? = try {
            ConfigurableWidget().getAppWidgetState<Preferences>(context, id)[WidgetValuesKey]
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        return if (stored == null) WidgetLogic.DEFAULT_SELECTION else WidgetLogic.decode(stored)
    }

    /** Stores the choice and redraws the widget. A failure leaves the widget on its previous values. */
    private suspend fun save(context: Context, id: GlanceId, selection: List<WidgetValue>) {
        try {
            updateAppWidgetState(context, id) { it[WidgetValuesKey] = WidgetLogic.encode(selection) }
            ConfigurableWidget().update(context, id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The widget keeps showing what it showed before; the user can open the configuration again.
        }
    }
}

@Composable
private fun ConfigScreen(
    selection: List<WidgetValue>,
    onChange: (List<WidgetValue>) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.widget_config_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.widget_config_update_note), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.widget_config_count, selection.size, WidgetLogic.MAX_SELECTED),
                style = MaterialTheme.typography.labelLarge,
            )
            val full = selection.size >= WidgetLogic.MAX_SELECTED
            if (full) Text(stringResource(R.string.widget_config_limit), style = MaterialTheme.typography.bodySmall)
            WidgetValue.entries.forEach { value ->
                val on = value in selection
                // A switch that is off cannot be turned on while four are chosen. The whole row is the switch, so a screen reader names it by its label and the label can be tapped.
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(on, enabled = on || !full, role = Role.Switch) { onChange(WidgetLogic.toggle(selection, value, it)) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(WidgetReads.labelRes(value)), modifier = Modifier.weight(1f))
                    Switch(checked = on, enabled = on || !full, onCheckedChange = null)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.widget_config_cancel)) }
                TextButton(onClick = onSave) { Text(stringResource(R.string.widget_config_save)) }
            }
        }
    }
}
