// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
            val sections by produceState<List<Section>?>(null) {
                value = withContext(Dispatchers.Default) { loadSections(applicationContext) }
            }
            TattleTheme(amoled) {
                TattleApp(sections, amoled) {
                    amoled = it
                    prefs.edit().putBoolean("amoled", it).apply()
                }
            }
        }
    }
}
