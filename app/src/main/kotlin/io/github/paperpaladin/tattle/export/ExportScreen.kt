// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.export

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Section
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val levelRows = listOf(
    Triple(RedactionLevel.IDENTIFIERS_REDACTED, R.string.export_level_identifiers, R.string.export_level_identifiers_hint),
    Triple(RedactionLevel.SPEC_SHEET, R.string.export_level_spec, R.string.export_level_spec_hint),
    Triple(RedactionLevel.FULL, R.string.export_level_full, R.string.export_level_full_hint),
)

private val formatRows = listOf(
    ExportFormat.JSON to R.string.export_format_json,
    ExportFormat.MARKDOWN to R.string.export_format_markdown,
    ExportFormat.HTML to R.string.export_format_html,
)

/** Lets the user pick what to leave out and a format, then save the report to a file or share it. */
@Composable
fun ExportScreen(sections: List<Section>) {
    val context = LocalContext.current
    val labels = exportLabels(LocalResources.current)
    var level by rememberSaveable { mutableStateOf(RedactionLevel.IDENTIFIERS_REDACTED) }
    var includeApps by rememberSaveable { mutableStateOf(false) }
    var format by rememberSaveable { mutableStateOf(ExportFormat.JSON) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // The counts come from the same pure function the document uses, off the main thread.
    val counts by produceState<RedactionCounts?>(null, sections, level, includeApps) {
        value = withContext(Dispatchers.Default) {
            countFields(sections, redact(sections, level, includeApps, labels.marker), labels.marker)
        }
    }

    // Builds the document off the main thread, then hands it to [then], which reports its own failure as text.
    fun generate(then: suspend (text: String, fileName: String) -> String?) {
        if (working) return
        // Set before the launch: two taps in one frame both got past the check while the coroutine waited to start.
        working = true
        scope.launch {
            error = null
            error = try {
                val meta = withContext(Dispatchers.IO) { currentMeta(context, level) }
                val name = exportFileName(meta.deviceModel, meta.exportedAt, format)
                val text = withContext(Dispatchers.Default) { renderExport(sections, level, includeApps, format, meta, labels) }
                then(text, name)
            } catch (t: Throwable) {
                t.toString()
            }
            working = false
        }
    }

    var picking by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { uri ->
        picking = false
        if (uri != null) generate { text, _ -> withContext(Dispatchers.IO) { saveToUri(context, uri, text) } }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Heading(R.string.export_level_heading)
        levelRows.forEach { (value, title, hint) ->
            ChoiceRow(level == value, { level = value }, title, hint)
        }
        if (level == RedactionLevel.IDENTIFIERS_REDACTED) {
            // The whole row is the switch, so a screen reader names it by its label and the label can be tapped.
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = 48.dp).toggleable(includeApps, role = Role.Switch) { includeApps = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.export_include_apps), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = includeApps, onCheckedChange = null)
            }
        }
        Heading(R.string.export_format_heading)
        formatRows.forEach { (value, title) -> ChoiceRow(format == value, { format = value }, title, null) }

        val c = counts
        Text(
            if (c == null) stringResource(R.string.export_counting) else stringResource(R.string.export_counts, c.exported, c.masked, c.omitted),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (level == RedactionLevel.FULL) {
            Text(
                stringResource(R.string.export_warning_full),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = {
                  if (!picking) {
                    val meta = currentMeta(context, level)
                    // A phone with no file picker (some TV and Go builds) throws ActivityNotFoundException here.
                    picking = true
                    try {
                        picker.launch(exportFileName(meta.deviceModel, meta.exportedAt, format))
                    } catch (t: Exception) {
                        picking = false
                        error = t.toString()
                    }
                  }
                },
                enabled = !working) {
                Text(stringResource(R.string.export_save))
            }
            TextButton(
                onClick = {
                    generate { text, name ->
                        val uri = withContext(Dispatchers.IO) { prepareShare(context, name, text) }
                        offerShare(context, uri, format.mime, name)
                    }
                },
                enabled = !working,
            ) { Text(stringResource(R.string.export_share)) }
            if (working) {
                CircularProgressIndicator(Modifier.padding(start = 8.dp).size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(R.string.export_working), Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
        error?.let {
            Text(stringResource(R.string.export_failed, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun Heading(res: Int) {
    Text(
        stringResource(res),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp).semantics { heading() },
    )
}

@Composable
private fun ChoiceRow(selected: Boolean, onSelect: () -> Unit, title: Int, hint: Int?) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = selected, onClick = onSelect, role = Role.RadioButton).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            if (hint != null) Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
