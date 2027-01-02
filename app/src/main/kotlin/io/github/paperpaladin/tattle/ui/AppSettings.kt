// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.providers.BatteryLogic.SignChoice
import io.github.paperpaladin.tattle.providers.BatteryLogic.UnitChoice
import io.github.paperpaladin.tattle.providers.BatterySettings

/**
 * Corrections the user can make to how values are read. So far: the unit and the sign of the
 * battery current, which phones report differently and which the app otherwise guesses.
 */
@Composable
fun AppSettingsScreen() {
    val context = LocalContext.current
    var unit by remember { mutableStateOf(BatterySettings.unit(context)) }
    var sign by remember { mutableStateOf(BatterySettings.sign(context)) }
    fun save(newUnit: UnitChoice, newSign: SignChoice) {
        unit = newUnit
        sign = newSign
        BatterySettings.set(context, newUnit, newSign)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(stringResource(R.string.settings_current_heading), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.settings_current_about),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 6.dp),
        )

        Text(stringResource(R.string.settings_current_unit), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
        Choice(stringResource(R.string.settings_current_unit_auto), unit == UnitChoice.AUTO) { save(UnitChoice.AUTO, sign) }
        Choice(stringResource(R.string.settings_current_unit_micro), unit == UnitChoice.MICROAMPS) { save(UnitChoice.MICROAMPS, sign) }
        Choice(stringResource(R.string.settings_current_unit_milli), unit == UnitChoice.MILLIAMPS) { save(UnitChoice.MILLIAMPS, sign) }

        Text(stringResource(R.string.settings_current_sign), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
        Choice(stringResource(R.string.settings_current_sign_auto), sign == SignChoice.AUTO) { save(unit, SignChoice.AUTO) }
        Choice(stringResource(R.string.settings_current_sign_kept), sign == SignChoice.AS_REPORTED) { save(unit, SignChoice.AS_REPORTED) }
        Choice(stringResource(R.string.settings_current_sign_inverted), sign == SignChoice.INVERTED) { save(unit, SignChoice.INVERTED) }

        Text(
            stringResource(R.string.settings_current_applies),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = selected, role = Role.RadioButton, onClick = onSelect).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(end = 12.dp, top = 8.dp, bottom = 8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
