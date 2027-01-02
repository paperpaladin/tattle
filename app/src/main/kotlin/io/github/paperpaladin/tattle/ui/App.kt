// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.elevated.ElevatedControls
import io.github.paperpaladin.tattle.export.ExportScreen
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import io.github.paperpaladin.tattle.export.offerShare
import io.github.paperpaladin.tattle.export.prepareShare
import io.github.paperpaladin.tattle.hwtest.HardwareTestsScreen
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import io.github.paperpaladin.tattle.model.groupFields
import io.github.paperpaladin.tattle.model.groupHeading
import io.github.paperpaladin.tattle.model.SearchIndex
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
    var page by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val homeLists = rememberHomeLists()
    val resources = LocalResources.current
    // The exposure view is worked out from the finished sections, so it appears once loading ends. During a reload
    // the last one is kept: emptying it closed the open section. While one of its pages is open it is worked out
    // as each section arrives instead (sections only ever replace one another), so a value granted from inside
    // it shows at once. Working it out for every arrival would cost more than it is worth.
    val keptExposure = remember { arrayOf(emptyList<Section>()) }
    val inExposure = openId?.startsWith("exposure.") == true
    val exposure = remember(sections, loading, inExposure) {
        if (loading && !inExposure) keptExposure[0] else exposureSections(sections, resources).also { keptExposure[0] = it }
    }
    val open = (exposure + sections).firstOrNull { it.id == openId }
    // A tool is a screen of its own, not a list of fields. Its id starts with "tool.".
    val tool = openId?.takeIf { it.startsWith("tool.") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    // A section that is still loading, or that no longer exists, is not the home page: Back and the arrow must
    // still leave it.
    val home = openId == null
    LaunchedEffect(loading, open, tool, openId) { if (!loading && openId != null && open == null && tool == null) openId = null }
    // The search runs off the main thread, 150 ms after the last keystroke: run on every keystroke over every
    // section (12,000 rows on a Pixel 7a) it held up the keyboard, so letters arrived late or were dropped. A new
    // keystroke cancels a search still running, and the last results stay on screen until the next are ready.
    // The index is built as soon as the search opens, while the first letter is being typed.
    var index by remember { mutableStateOf<SearchIndex?>(null) }
    var found by remember { mutableStateOf<List<Section>?>(null) }
    LaunchedEffect(searching, open, sections) {
        // The last results stay on screen while the index is rebuilt, as sections arrive during a load; without
        // this the list went back to "Loading" at every arrival.
        index = null
        if (searching) index = withContext(Dispatchers.Default) { SearchIndex(if (open != null) listOf(open) else sections) }
    }
    LaunchedEffect(query, index) {
        val all = index
        if (query.isBlank()) { found = null; return@LaunchedEffect }
        if (all == null) return@LaunchedEffect
        delay(150)
        found = withContext(Dispatchers.Default) { all.search(query) }
    }
    // Back closes the search, then the open section or tool, then returns to the dashboard.
    BackHandler(enabled = !home || searching || page != 0) {
        when {
            searching -> { searching = false; query = "" }
            !home -> openId = null
            else -> page = 0
        }
    }

    Scaffold(
        topBar = {
            // The side insets too, as the content below has them: in landscape the navigation bar or a camera
            // cut-out can sit at the side, and the title and buttons went under it.
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!home) {
                        // Leaving a section ends a search made inside it.
                        IconButton(onClick = { openId = null; searching = false; query = "" }) {
                            Icon(painterResource(R.drawable.ic_arrow_back), stringResource(R.string.back))
                        }
                    }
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
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() },
                    )
                    if (tool == null) {
                        IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                            Icon(painterResource(R.drawable.ic_search), stringResource(R.string.search))
                        }
                    }
                    if (home) {
                        IconButton(onClick = onRefresh, enabled = !loading) { Icon(painterResource(R.drawable.ic_refresh), stringResource(R.string.refresh)) }
                    }
                    if (open != null) {
                        // What is on screen: with a search open inside the section, only the rows it found. Sending
                        // the whole section sent values, identifiers among them, that were not shown.
                        // Worked out when tapped, from the query as it is then, not on every keystroke.
                        fun shown() = if (query.isBlank()) open else search(listOf(open), query).firstOrNull() ?: open.copy(fields = emptyList())
                        IconButton(onClick = { copySection(context, shown()) }) {
                            Icon(painterResource(R.drawable.ic_content_copy), stringResource(R.string.copy))
                        }
                        // A second tap while the first is still building the text would open a second chooser.
                        IconButton(onClick = { if (!sharing) { sharing = true; scope.launch { try { share(context, shown()) } finally { sharing = false } } } }) { Icon(painterResource(R.drawable.ic_ios_share), stringResource(R.string.share)) }
                    }
                }
                if (tool == null && searching) {
                    // The field takes the keyboard as soon as the search opens.
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.search_hint)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (home && !searching) HomeTabs(page) { page = it }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                tool == TOOL_MONITOR -> MonitorScreen()
                // After the app was killed in the background it comes back here while the sections are still
                // being read. An export made then would be a partial report that looks complete.
                tool == TOOL_EXPORT -> if (loading) Loading() else ExportScreen(sections)
                tool == TOOL_OVERLAY -> OverlayControls()
                tool == TOOL_HWTEST -> HardwareTestsScreen()
                tool == TOOL_ELEVATED -> ElevatedControls()
                tool == TOOL_SETTINGS -> AppSettingsScreen()
                // Inside a section the search stays in it. From a home page it covers every section.
                query.isNotBlank() -> found?.let { FieldList(it, showHeaders = open == null) } ?: Loading()
                open != null -> GroupedFieldList(open)
                openId != null -> Loading()
                else -> HomePage(page, exposure, sections, loading, amoled, onAmoled, homeLists) {
                    // A card tapped while the search field is open and empty: the search is over.
                    searching = false
                    openId = it
                }
            }
        }
    }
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
    // Expanding a group recomposes this; regrouping thousands of rows each time was wasted work.
    val groups = remember(section.fields) { groupFields(section.fields) }
    if (section.fields.size <= 40 || groups.size < 2) {
        FieldList(listOf(section), showHeaders = false)
        return
    }
    var expanded by rememberSaveable(section.id) { mutableStateOf(emptyList<String>()) }
    // In a section about one thing, such as the GPU, the headings need not repeat it.
    val sameHead = groups.map { it.first.substringBefore('.') }.distinct().size == 1
    LazyColumn(Modifier.fillMaxSize()) {
        // The CPU page opens with a drawing of the chip's clusters, read from the kernel like the rows below.
        // At least a pixel high: while the drawing reads its data it is empty, and an empty first item was never
        // fully placed by the list, so its read never started and the drawing never appeared.
        when (section.id) {
            "cpu" -> item(key = "diagram:cpu") { Box(Modifier.heightIn(min = 1.dp)) { CpuClusterDiagram() } }
            "camera" -> item(key = "diagram:camera") { Box(Modifier.heightIn(min = 1.dp)) { CameraFanDiagram() } }
            "display" -> item(key = "diagram:display") { Box(Modifier.heightIn(min = 1.dp)) { DisplayDiagram() } }
            "memory" -> item(key = "diagram:memory") { Box(Modifier.heightIn(min = 1.dp)) { MemoryDiagram() } }
            "battery" -> item(key = "diagram:battery") { Box(Modifier.heightIn(min = 1.dp)) { BatteryDiagram(section.fields) } }
            "network" -> item(key = "diagram:network") { Box(Modifier.heightIn(min = 1.dp)) { WifiBandsDiagram(section.fields) } }
            "codec" -> item(key = "diagram:codec") { Box(Modifier.heightIn(min = 1.dp)) { CodecDiagram() } }
            "sensor" -> {
                item(key = "diagram:sensor") { Box(Modifier.heightIn(min = 1.dp)) { SensorDiagram() } }
                item(key = "live:sensor") { LiveSensorsPanel() }
            }
            "gpu" -> item(key = "diagram:gpu") { Box(Modifier.heightIn(min = 1.dp)) { GpuDiagram() } }
            "audio" -> item(key = "diagram:audio") { Box(Modifier.heightIn(min = 1.dp)) { AudioDiagram() } }
            "radio" -> item(key = "diagram:radio") { Box(Modifier.heightIn(min = 1.dp)) { RadioDiagram() } }
        }
        groups.forEach { (name, fields) ->
            if (fields.size <= 3) {
                items(fields, key = { "${section.id}:${it.id}" }) { FieldRow(it) }
                return@forEach
            }
            val open = name in expanded
            item(key = "group:$name") {
                val groupState = stringResource(if (open) R.string.group_open else R.string.group_closed)
                Surface(
                    onClick = { expanded = if (open) expanded - name else expanded + name },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).semantics { stateDescription = groupState },
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(groupHeading(name, fields, dropHead = sameHead), style = MaterialTheme.typography.titleSmall)
                            Text(
                                pluralStringResource(R.plurals.menu_count, fields.size, fields.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            painterResource(R.drawable.ic_expand_more),
                            null,
                            Modifier.rotate(if (open) 180f else 0f),
                        )
                    }
                }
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
            // Most rows need no permission, so a tag saying so would be on nearly every row and tell nothing;
            // only rows that do need something carry one.
            if (field.access != Access.None) AccessChip(field.access)
        }
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            // Not red: a missing value is usually normal for the phone (no external screen, a newer Android feature),
            // and red reads to most people as something wrong with it.
            color = if (field.value is FieldValue.Ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            // A long value, such as a list of 200 properties, is cut to a few lines until the row is tapped.
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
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
    try {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    } catch (e: Exception) {
        // A clipboard refused by the system, or text past Binder's limit: say so rather than crash.
        Toast.makeText(context, e.toString(), Toast.LENGTH_LONG).show()
        return
    }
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

/**
 * Text handed to another app goes through Binder, which refuses about 1 MB (two bytes a character).
 * The Apps section on a phone with many apps is past that, and the refusal crashed the app.
 * Up to this many characters a section goes as text; past it, Share sends a file and Copy declines.
 */
private const val INLINE_TEXT_LIMIT = 100_000

private fun copySection(context: Context, section: Section) {
    val text = section.asText(context.resources)
    if (text.length > INLINE_TEXT_LIMIT) {
        Toast.makeText(context, R.string.copy_too_large, Toast.LENGTH_LONG).show()
        return
    }
    copy(context, section.title, text, section.fields.any { it.sensitive })
}

private suspend fun share(context: Context, section: Section) {
    val text = withContext(Dispatchers.Default) { section.asText(context.resources) }
    val error = if (text.length > INLINE_TEXT_LIMIT) {
        try {
            val name = "tattle-" + section.id.replace(Regex("[^A-Za-z0-9]+"), "-") + ".txt"
            val uri = withContext(Dispatchers.IO) { prepareShare(context, name, text) }
            offerShare(context, uri, "text/plain", name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.toString()
        }
    } else {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, section.title)
            .putExtra(Intent.EXTRA_TEXT, text)
        try {
            context.startActivity(Intent.createChooser(send, null))
            null
        } catch (e: Exception) {
            e.toString()
        }
    }
    if (error != null) Toast.makeText(context, error, Toast.LENGTH_LONG).show()
}
