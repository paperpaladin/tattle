// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.overlay

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.paperpaladin.tattle.R

/**
 * The controls for the floating overlay: the on and off switch, the text size and opacity, and the
 * state of the special access it needs. Nothing is requested until the user presses a button.
 * Place it on a tools screen.
 */
@Composable
fun OverlayControls() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { OverlayController.load(context) }

    // The user comes back from system settings with the lifecycle resumed, so the access is read again then.
    var canDraw by remember { mutableStateOf(OverlayController.canDraw(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) canDraw = OverlayController.canDraw(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val shown by OverlayController.shown.collectAsState()
    val failure by OverlayController.failure.collectAsState()
    val sizeStep by OverlayController.sizeStep.collectAsState()
    val opacityStep by OverlayController.opacityStep.collectAsState()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.overlay_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.overlay_summary), style = MaterialTheme.typography.bodyMedium)

        Text(
            stringResource(if (canDraw) R.string.overlay_access_granted else R.string.overlay_access_needed),
            style = MaterialTheme.typography.bodyMedium,
            color = if (canDraw) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
        )
        if (!canDraw) {
            TextButton(onClick = { openOverlaySettings(context) }) { Text(stringResource(R.string.overlay_open_settings)) }
        }

        // The whole row is the switch, so a screen reader names it by its label and the label can be tapped.
        // Off and unreachable while the access is missing. A shown overlay can always be switched off.
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                value = shown,
                enabled = canDraw || shown,
                role = Role.Switch,
                onValueChange = { if (it) OverlayController.show(context) else OverlayController.hide(context) },
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.overlay_switch), Modifier.weight(1f))
            Switch(checked = shown, enabled = canDraw || shown, onCheckedChange = null)
        }
        failure?.let { Text(stringResource(R.string.overlay_show_failed, it), color = MaterialTheme.colorScheme.error) }

        Choice(
            stringResource(R.string.overlay_size), sizeStep,
            listOf(R.string.overlay_size_small, R.string.overlay_size_medium, R.string.overlay_size_large),
        ) { OverlayController.setSizeStep(context, it) }
        Choice(
            stringResource(R.string.overlay_opacity), opacityStep,
            listOf(R.string.overlay_opacity_low, R.string.overlay_opacity_medium, R.string.overlay_opacity_high),
        ) { OverlayController.setOpacityStep(context, it) }

        Text(stringResource(R.string.overlay_refresh_note), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.overlay_sampling_note), style = MaterialTheme.typography.bodySmall)
    }
}

/** Three radio buttons in a row under a heading. */
@Composable
private fun Choice(heading: String, selected: Int, labels: List<Int>, onSelect: (Int) -> Unit) {
    Text(heading, Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge)
    // Each option is one selectable row, so its name is read with the button and the options wrap at large text.
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        labels.forEachIndexed { step, label ->
            Row(
                Modifier.heightIn(min = 48.dp).selectable(selected = step == selected, role = Role.RadioButton, onClick = { onSelect(step) }).padding(end = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = step == selected, onClick = null, modifier = Modifier.padding(horizontal = 12.dp))
                Text(stringResource(label))
            }
        }
    }
}

/** The system screen for "Display over other apps", opened on this app's own entry. */
private fun openOverlaySettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, context.getString(R.string.overlay_settings_failed, e.toString()), Toast.LENGTH_LONG).show()
    }
}
