// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.paperpaladin.tattle.export.clearOldExports
import io.github.paperpaladin.tattle.model.FieldValue
import io.github.paperpaladin.tattle.model.Section
import io.github.paperpaladin.tattle.providers.loadSections
import io.github.paperpaladin.tattle.providers.replaceSection
import io.github.paperpaladin.tattle.ui.LocalGrant
import io.github.paperpaladin.tattle.ui.TattleApp
import io.github.paperpaladin.tattle.ui.TattleTheme
import io.github.paperpaladin.tattle.widget.WidgetRefresh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val prefs = getPreferences(MODE_PRIVATE)
        clearOldExports(this)
        setContent {
            var amoled by remember { mutableStateOf(prefs.getBoolean("amoled", false)) }
            var sections by remember { mutableStateOf(emptyList<Section>()) }
            var loading by remember { mutableStateOf(true) }
            var reload by remember { mutableIntStateOf(0) }
            var waiting by remember { mutableStateOf(emptySet<String>()) }
            LaunchedEffect(reload) {
                loading = true
                // Sections show as they arrive; on a reload each keeps its old rows until its new ones are ready.
                val fresh = withContext(Dispatchers.Default) {
                    // A reload cancels this, but the reads already under way run to their end. Once cancelled
                    // they must add nothing: a section listed twice is a duplicate key, which stops the list.
                    val job = coroutineContext.job
                    // Each section replaces its old copy as soon as it is read, so a granted value appears at once.
                    loadSections(applicationContext, waiting) { if (job.isActive) sections = replaceSection(sections, it) }
                }
                sections = fresh
                loading = false
            }
            val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
                if (results.values.any { it }) reload++ else Toast.makeText(this, R.string.not_granted, Toast.LENGTH_LONG).show()
            }
            TattleTheme(amoled) {
                CompositionLocalProvider(
                    LocalGrant provides { perm ->
                        waiting = sections.filter { s -> s.fields.any { (it.value as? FieldValue.NeedsPermission)?.permission == perm } }
                            .map { it.id }.toSet()
                        // Android 12 and later ignore a request for precise location on its own.
                        permission.launch(
                            if (perm == Manifest.permission.ACCESS_FINE_LOCATION) {
                                arrayOf(perm, Manifest.permission.ACCESS_COARSE_LOCATION)
                            } else {
                                arrayOf(perm)
                            },
                        )
                    },
                ) {
                    TattleApp(
                        sections, loading, amoled,
                        onAmoled = {
                            amoled = it
                            prefs.edit().putBoolean("amoled", it).apply()
                        },
                        onRefresh = { reload++ },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Home-screen widgets otherwise update only when tapped and about every 30 minutes.
        WidgetRefresh.requestAll(this)
    }
}
