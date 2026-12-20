// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Build
import android.os.PersistableBundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.elevated.ElevatedControls
import io.github.paperpaladin.tattle.export.ExportScreen
import io.github.paperpaladin.tattle.hwtest.HardwareTestsScreen
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import io.github.paperpaladin.tattle.model.groupFields
import io.github.paperpaladin.tattle.model.search
import io.github.paperpaladin.tattle.monitor.MonitorScreen
import io.github.paperpaladin.tattle.overlay.OverlayControls

/** Asks the system for one runtime permission. Set by the activity; a row calls it from "Grant to reveal". */
val LocalGrant = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
fun TattleApp(
    sections: List<Section>,
    loading: Boolean,
    amoled: Boolean,
    onAmoled: (Boolean) -> Unit,
    onRefresh: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val resources = LocalResources.current
    // The exposure view is worked out from the finished sections, so it appears once loading ends.
    val exposure = remember(sections, loading) { if (loading) emptyList() else exposureSections(sections, resources) }
    val open = (exposure + sections).firstOrNull { it.id == openId }
    // A tool is a screen of its own, not a list of fields. Its id starts with "tool.".
    val tool = openId?.takeIf { it.startsWith("tool.") }
    val context = LocalContext.current
    BackHandler(enabled = open != null || tool != null || query.isNotEmpty()) {
        if (query.isNotEmpty()) query = "" else openId = null
    }

    Scaffold(
        topBar = {
            Column(Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (open != null || tool != null) TextButton(onClick = { openId = null }) { Text(stringResource(R.string.back)) }
                    Text(
                        open?.title ?: stringResource(
                            when (tool) {
                                TOOL_MONITOR -> R.string.monitor_title
                                TOOL_EXPORT -> R.string.export_title
                                TOOL_OVERLAY -> R.string.overlay_title
                                TOOL_HWTEST -> R.string.hwtest_title
                                TOOL_ELEVATED -> R.string.elevated_title
                                TOOL_SETTINGS -> R.string.settings_title
                                else -> R.string.app_name
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                    )
                    if (open == null && tool == null) TextButton(onClick = onRefresh, enabled = !loading) { Text(stringResource(R.string.refresh)) }
                    if (open != null) {
                        TextButton(onClick = { copy(context, open.title, open.asText(resources), false) }) {
                            Text(stringResource(R.string.copy))
                        }
                        TextButton(onClick = { share(context, open) }) { Text(stringResource(R.string.share)) }
                    }
                }
                if (tool == null) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.search_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                tool == TOOL_MONITOR -> MonitorScreen()
                tool == TOOL_EXPORT -> ExportScreen(sections)
                tool == TOOL_OVERLAY -> OverlayControls()
                tool == TOOL_HWTEST -> HardwareTestsScreen()
                tool == TOOL_ELEVATED -> ElevatedControls()
                tool == TOOL_SETTINGS -> AppSettingsScreen()
                query.isNotBlank() -> FieldList(search(sections, query), showHeaders = true)
                open != null -> GroupedFieldList(open)
                else -> SectionList(exposure, sections, loading, amoled, onAmoled) { openId = it }
            }
        }
    }
}

@Composable
private fun SectionList(
    exposure: List<Section>,
    sections: List<Section>,
    loading: Boolean,
    amoled: Boolean,
    onAmoled: (Boolean) -> Unit,
    onOpen: (String) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "heading:tools") { ListHeading(stringResource(R.string.tools_heading)) }
        item(key = TOOL_MONITOR) { ToolRow(stringResource(R.string.monitor_title)) { onOpen(TOOL_MONITOR) } }
        item(key = TOOL_HWTEST) { ToolRow(stringResource(R.string.hwtest_title)) { onOpen(TOOL_HWTEST) } }
        item(key = TOOL_OVERLAY) { ToolRow(stringResource(R.string.overlay_title)) { onOpen(TOOL_OVERLAY) } }
        item(key = TOOL_ELEVATED) { ToolRow(stringResource(R.string.elevated_title)) { onOpen(TOOL_ELEVATED) } }
        item(key = TOOL_SETTINGS) { ToolRow(stringResource(R.string.settings_title)) { onOpen(TOOL_SETTINGS) } }
        // Export needs the finished sections, so it appears once loading ends.
        if (!loading) item(key = TOOL_EXPORT) { ToolRow(stringResource(R.string.export_title)) { onOpen(TOOL_EXPORT) } }
        if (exposure.isNotEmpty()) {
            item(key = "heading:exposure") { ListHeading(stringResource(R.string.exposure_heading)) }
            items(exposure, key = { it.id }) { SectionRow(it, onOpen) }
            item(key = "heading:sections") { ListHeading(stringResource(R.string.sections_heading)) }
        }
        items(sections, key = { it.id }) { SectionRow(it, onOpen) }
        // Sections appear as their reads finish. Some, such as key attestation, take a few seconds.
        if (loading) item { CircularProgressIndicator(Modifier.padding(16.dp).size(20.dp), strokeWidth = 2.dp) }
        item {
            Row(
                Modifier.fillMaxWidth().clickable { onAmoled(!amoled) }.padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.amoled), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = amoled, onCheckedChange = onAmoled)
            }
        }
    }
}

@Composable
private fun ListHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 2.dp),
    )
}

private const val TOOL_MONITOR = "tool.monitor"
private const val TOOL_EXPORT = "tool.export"
private const val TOOL_OVERLAY = "tool.overlay"
private const val TOOL_HWTEST = "tool.hwtest"
private const val TOOL_ELEVATED = "tool.elevated"
private const val TOOL_SETTINGS = "tool.settings"

@Composable
private fun ToolRow(title: String, onOpen: () -> Unit) {
    Text(
        title,
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp),
        style = MaterialTheme.typography.bodyLarge,
    )
    HorizontalDivider()
}

@Composable
private fun SectionRow(section: Section, onOpen: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(section.id) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(section.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(
            section.fields.size.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    HorizontalDivider()
}

@Composable
private fun FieldList(sections: List<Section>, showHeaders: Boolean) {
    if (sections.isEmpty()) {
        Text(stringResource(R.string.no_matches), Modifier.padding(16.dp))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        sections.forEach { section ->
            if (showHeaders) {
                item(key = "header:${section.id}") {
                    Text(
                        section.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 2.dp),
                    )
                }
            }
            items(section.fields, key = { "${section.id}:${it.id}" }) { FieldRow(it) }
        }
    }
}

/** One section. A long one is split into groups that start collapsed, so 2,000 rows stay navigable. */
@Composable
private fun GroupedFieldList(section: Section) {
    val groups = groupFields(section.fields)
    if (section.fields.size <= 40 || groups.size < 2) {
        FieldList(listOf(section), showHeaders = false)
        return
    }
    var expanded by rememberSaveable(section.id) { mutableStateOf(emptyList<String>()) }
    LazyColumn(Modifier.fillMaxSize()) {
        groups.forEach { (name, fields) ->
            if (fields.size <= 3) {
                items(fields, key = { "${section.id}:${it.id}" }) { FieldRow(it) }
                return@forEach
            }
            val open = name in expanded
            item(key = "group:$name") {
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { expanded = if (open) expanded - name else expanded + name }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        name,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(if (open) R.string.group_open else R.string.group_closed, fields.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()
            }
            if (open) items(fields, key = { "${section.id}:${it.id}" }) { FieldRow(it) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FieldRow(field: Field) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var expanded by rememberSaveable(field.id) { mutableStateOf(false) }
    val value = field.value.text(LocalResources.current)
    val small = MaterialTheme.typography.labelSmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth()
            .combinedClickable(
                onClick = { expanded = !expanded },
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    copy(context, field.label, value, field.sensitive)
                },
                onLongClickLabel = stringResource(R.string.copy),
            )
            .padding(horizontal = 16.dp, vertical = 5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(field.label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = muted)
            AccessChip(field.access)
        }
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            color = if (field.value is FieldValue.Ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
        )
        // Special access is switched on in system settings, not through a permission dialog.
        specialAccessAction(field)?.let { action ->
            TextButton(onClick = { openSettings(context, action) }) { Text(stringResource(R.string.open_settings)) }
        }
        // Nothing is granted at start. The row shows what is hidden until the user asks for it here.
        (field.value as? FieldValue.NeedsPermission)?.let { need ->
            val grant = LocalGrant.current
            TextButton(onClick = { grant(need.permission) }) { Text(stringResource(R.string.grant_to_reveal)) }
        }
        if (expanded) {
            explanation(context, field.id)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(stringResource(R.string.detail_source, field.source), style = small, color = muted)
            Text(stringResource(R.string.detail_id, field.id), style = small, color = muted)
            (field.access.permission())?.let { Text(stringResource(R.string.detail_needs, it), style = small, color = muted) }
            field.stability?.let { Text(stringResource(R.string.detail_stability, it.name), style = small, color = muted) }
            if (field.sensitive) Text(stringResource(R.string.detail_sensitive), style = small, color = muted)
        }
    }
}

@Composable
private fun AccessChip(access: Access) {
    val colours = MaterialTheme.colorScheme
    val (bg, fg) = when (access) {
        Access.None -> colours.tertiaryContainer to colours.onTertiaryContainer
        is Access.NormalPermission -> colours.secondaryContainer to colours.onSecondaryContainer
        is Access.RuntimePermission -> colours.primaryContainer to colours.onPrimaryContainer
        is Access.SpecialAccess, Access.Shizuku, Access.Root -> colours.surfaceVariant to colours.onSurfaceVariant
    }
    Text(
        stringResource(access.labelRes()),
        style = MaterialTheme.typography.labelSmall,
        color = fg,
        modifier = Modifier.background(bg, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

private fun Access.labelRes(): Int = when (this) {
    Access.None -> R.string.access_none
    is Access.NormalPermission -> R.string.access_normal
    is Access.RuntimePermission -> R.string.access_runtime
    is Access.SpecialAccess -> R.string.access_special
    Access.Shizuku -> R.string.access_shizuku
    Access.Root -> R.string.access_root
}

private fun Access.permission(): String? = when (this) {
    is Access.NormalPermission -> name
    is Access.RuntimePermission -> name
    is Access.SpecialAccess -> name
    else -> null
}

/** The string explain_<id with dots as underscores>, or that of the nearest parent id. */
@SuppressLint("DiscouragedApi")
private fun explanation(context: Context, id: String): String? {
    var key = id
    while (key.isNotEmpty()) {
        val res = context.resources.getIdentifier("explain_" + key.replace('.', '_'), "string", context.packageName)
        if (res != 0) return context.getString(res)
        key = key.substringBeforeLast('.', "")
    }
    return null
}

fun FieldValue.text(res: Resources): String = when (this) {
    is FieldValue.Ok -> if (unit == null) text else "$text $unit"
    is FieldValue.Unavailable -> res.getString(R.string.value_unavailable, reason)
    is FieldValue.Blocked -> res.getString(R.string.value_blocked, exceptionText)
    is FieldValue.NeedsPermission -> res.getString(R.string.value_needs_permission, permission)
    is FieldValue.Unsupported -> res.getString(R.string.value_unsupported, minSdk)
}

fun Section.asText(res: Resources): String =
    fields.joinToString("\n", prefix = "$title\n") { "${it.label}: ${it.value.text(res)}" }

private fun copy(context: Context, label: String, text: String, sensitive: Boolean) {
    val clip = ClipData.newPlainText(label, text)
    // Keeps identifiers out of the clipboard preview on Android 13 and later.
    if (sensitive) clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    // Android 13 and later show their own confirmation.
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(context, R.string.copied, Toast.LENGTH_SHORT).show()
}

/** The settings screen for a row that is waiting on special access, or null when there is nothing to open. */
private fun specialAccessAction(field: Field): String? {
    val access = field.access as? Access.SpecialAccess ?: return null
    if (field.value is FieldValue.Ok) return null
    return when (access.name) {
        "Usage access" -> Settings.ACTION_USAGE_ACCESS_SETTINGS
        else -> null
    }
}

private fun openSettings(context: Context, action: String) {
    try {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, e.toString(), Toast.LENGTH_LONG).show()
    }
}

private fun share(context: Context, section: Section) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, section.title)
        .putExtra(Intent.EXTRA_TEXT, section.asText(context.resources))
    context.startActivity(Intent.createChooser(send, null))
}
