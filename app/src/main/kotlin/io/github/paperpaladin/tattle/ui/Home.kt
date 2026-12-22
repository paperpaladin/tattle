// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Area
import io.github.paperpaladin.tattle.model.Section
import io.github.paperpaladin.tattle.model.menuGroups

// A tool is a screen of its own, not a list of fields. Its id starts with "tool.".
internal const val TOOL_MONITOR = "tool.monitor"
internal const val TOOL_EXPORT = "tool.export"
internal const val TOOL_OVERLAY = "tool.overlay"
internal const val TOOL_HWTEST = "tool.hwtest"
internal const val TOOL_ELEVATED = "tool.elevated"
internal const val TOOL_SETTINGS = "tool.settings"

internal val CardShape = RoundedCornerShape(20.dp)
private val PagePadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 16.dp)

private val PAGES = listOf(
    R.string.nav_dashboard to R.drawable.ic_dashboard,
    R.string.nav_device to R.drawable.ic_smartphone,
    R.string.nav_privacy to R.drawable.ic_shield,
    R.string.nav_tools to R.drawable.ic_handyman,
)

/** The bar along the bottom that switches between the four home pages. */
@Composable
internal fun HomeBar(page: Int, onPage: (Int) -> Unit) {
    NavigationBar {
        PAGES.forEachIndexed { index, (label, icon) ->
            NavigationBarItem(
                selected = page == index,
                onClick = { onPage(index) },
                icon = { Icon(painterResource(icon), contentDescription = null) },
                // One line at any font size: a label that wraps pushes the bar taller and breaks mid-word.
                label = { Text(stringResource(label), maxLines = 1, softWrap = false) },
            )
        }
    }
}

/** One of the four home pages. [onOpen] takes a section id or a tool id. */
@Composable
internal fun HomePage(
    page: Int,
    exposure: List<Section>,
    sections: List<Section>,
    loading: Boolean,
    amoled: Boolean,
    onAmoled: (Boolean) -> Unit,
    onOpen: (String) -> Unit,
) {
    val groups = menuGroups(sections)
    when (page) {
        0 -> Dashboard(onOpen)
        1 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PagePadding) {
            area(R.string.area_device, groups[Area.DEVICE], onOpen)
            area(R.string.area_hardware, groups[Area.HARDWARE], onOpen)
            area(R.string.area_connectivity, groups[Area.CONNECTIVITY], onOpen)
            if (loading) item { Loading() }
        }
        2 -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PagePadding) {
            item {
                Text(
                    stringResource(R.string.privacy_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            // The exposure view is worked out from the finished sections, so it appears once loading ends.
            if (exposure.isNotEmpty()) {
                item { Heading(stringResource(R.string.exposure_heading)) }
                items(exposure, key = { it.id }) {
                    WideCard(sectionIcon(it.id), it.title, stringResource(R.string.menu_count, it.fields.size)) { onOpen(it.id) }
                }
            }
            area(R.string.area_privacy, groups[Area.PRIVACY], onOpen)
            if (loading) item { Loading() }
        }
        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PagePadding) {
            item { Heading(stringResource(R.string.tools_heading)) }
            tool(TOOL_MONITOR, R.drawable.ic_monitoring, R.string.monitor_title, R.string.tool_monitor_hint, onOpen)
            tool(TOOL_HWTEST, R.drawable.ic_fact_check, R.string.hwtest_title, R.string.tool_hwtest_hint, onOpen)
            tool(TOOL_OVERLAY, R.drawable.ic_layers, R.string.overlay_title, R.string.tool_overlay_hint, onOpen)
            // Export needs the finished sections, so it appears once loading ends.
            if (!loading) tool(TOOL_EXPORT, R.drawable.ic_ios_share, R.string.export_title, R.string.tool_export_hint, onOpen)
            tool(TOOL_ELEVATED, R.drawable.ic_terminal, R.string.elevated_title, R.string.tool_elevated_hint, onOpen)
            tool(TOOL_SETTINGS, R.drawable.ic_settings, R.string.settings_title, R.string.tool_settings_hint, onOpen)
            area(R.string.area_advanced, groups[Area.ADVANCED], onOpen)
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.amoled), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = amoled, onCheckedChange = onAmoled)
                }
            }
        }
    }
}

// Sections appear as their reads finish. Some, such as key attestation, take a few seconds.
@Composable
internal fun Loading() = CircularProgressIndicator(Modifier.padding(16.dp).size(20.dp), strokeWidth = 2.dp)

@Composable
internal fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
}

/** A heading and its sections as cards, two across. Nothing when the area has no section yet. */
private fun LazyListScope.area(title: Int, sections: List<Section>?, onOpen: (String) -> Unit) {
    if (sections.isNullOrEmpty()) return
    item(key = "area:$title") { Heading(stringResource(title)) }
    items(sections.chunked(2), key = { it.first().id }) { pair ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            pair.forEach { section ->
                Surface(
                    onClick = { onOpen(section.id) },
                    shape = CardShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        IconBadge(sectionIcon(section.id))
                        Text(section.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                        Text(
                            stringResource(R.string.menu_count, section.fields.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            // An odd count leaves the last cell empty, so every card has the same width.
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

private fun LazyListScope.tool(id: String, icon: Int, title: Int, hint: Int, onOpen: (String) -> Unit) {
    item(key = id) { WideCard(icon, stringResource(title), stringResource(hint)) { onOpen(id) } }
}

/** A card the width of the page: an icon, a title and one line under it. */
@Composable
internal fun WideCard(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon)
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun IconBadge(icon: Int) {
    Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

internal fun sectionIcon(id: String): Int = when (id) {
    "device" -> R.drawable.ic_smartphone
    "system" -> R.drawable.ic_settings_applications
    "cpu" -> R.drawable.ic_memory
    "gpu" -> R.drawable.ic_developer_board
    "memory" -> R.drawable.ic_sd_card
    "battery" -> R.drawable.ic_battery_full
    "display" -> R.drawable.ic_aspect_ratio
    "camera" -> R.drawable.ic_photo_camera
    "audio" -> R.drawable.ic_volume_up
    "codec" -> R.drawable.ic_movie
    "sensor" -> R.drawable.ic_sensors
    "network" -> R.drawable.ic_wifi
    "cellular" -> R.drawable.ic_signal_cellular_alt
    "radio" -> R.drawable.ic_bluetooth
    "input" -> R.drawable.ic_keyboard
    "settings" -> R.drawable.ic_tune
    "security" -> R.drawable.ic_lock
    "apps" -> R.drawable.ic_apps
    "identifiers" -> R.drawable.ic_badge
    "fingerprint" -> R.drawable.ic_fingerprint
    "web" -> R.drawable.ic_language
    "elevated" -> R.drawable.ic_terminal
    "exposure.lab" -> R.drawable.ic_science
    else -> if (id.startsWith("exposure.")) R.drawable.ic_visibility else R.drawable.ic_apps
}
