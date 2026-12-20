// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.paperpaladin.tattle.model.Section
import io.github.paperpaladin.tattle.providers.loadSections
import io.github.paperpaladin.tattle.ui.TattleApp
import io.github.paperpaladin.tattle.ui.TattleTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val prefs = getPreferences(MODE_PRIVATE)
        setContent {
            var amoled by remember { mutableStateOf(prefs.getBoolean("amoled", false)) }
            var sections by remember { mutableStateOf(emptyList<Section>()) }
            var loading by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) {
                withContext(Dispatchers.Default) { loadSections(applicationContext) { sections = sections + it } }
                loading = false
            }
            TattleTheme(amoled) {
                TattleApp(sections, loading, amoled) {
                    amoled = it
                    prefs.edit().putBoolean("amoled", it).apply()
                }
            }
        }
    }
}
