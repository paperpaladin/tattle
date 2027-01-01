// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section

/** A row shown in the card: its field id, a plain name, and one sentence on who can read it and what changes it. */
private class Pick(val id: String, val title: Int, val plain: Int)

// Chosen by hand, not by stability tag: tagging would also pull in camera calibration and kernel files, which
// mean nothing to most people. Each is readable by any app without asking, where the phone allows it at all.
private val PICKS = listOf(
    Pick("id.mediadrm.widevine.device_unique_id", R.string.hard_widevine, R.string.hard_widevine_plain),
    Pick("id.android_id", R.string.hard_android_id, R.string.hard_android_id_plain),
    Pick("id.gms.gsf_id", R.string.hard_gsf_id, R.string.hard_gsf_id_plain),
    Pick("file.sys.devices.soc0.serial_number", R.string.hard_soc_serial, R.string.hard_serial_plain),
    Pick("storage.type.mmc_cid", R.string.hard_storage_serial, R.string.hard_serial_plain),
)

/** Pure, for tests: the picked field ids this phone let Tattle read, in the order above, with their values. */
internal fun hardToChange(sections: List<Section>): List<Pair<String, String>> {
    val byId = sections.asSequence().flatMap { it.fields }.associateBy { it.id }
    return PICKS.mapNotNull { p -> (byId[p.id]?.value as? FieldValue.Ok)?.let { p.id to it.text } }
}

/** The identifiers hardest to change, in plain words, at the top of the Privacy tab. Tapping opens Identifiers. */
@Composable
internal fun HardToChangeCard(sections: List<Section>, onOpen: (String) -> Unit) {
    val rows = hardToChange(sections)
    if (rows.isEmpty()) return
    Surface(
        onClick = { onOpen("identifiers") },
        shape = CardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.hard_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.hard_intro), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
            )
            rows.forEach { (id, value) ->
                val pick = PICKS.first { it.id == id }
                Text(stringResource(pick.title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 14.dp))
                Text(value, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(pick.plain), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Android 10 took these from ordinary apps. Before that, an app could ask for them.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Text(
                    stringResource(R.string.hard_blocked), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 14.dp),
                )
            }
            Text(
                stringResource(R.string.hard_more), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 14.dp),
            )
        }
    }
}
