// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Wallpaper colours on Android 12 and later. Before that, a palette built on the launcher icon's green. */
private val Green = Color(0xFF7CF29A)
private val OlderDark = darkColorScheme(
    primary = Green, onPrimary = Color(0xFF003918), primaryContainer = Color(0xFF00522A), onPrimaryContainer = Color(0xFF98F7B3),
    secondaryContainer = Color(0xFF24402E), onSecondaryContainer = Color(0xFFC8EFD0),
)
private val OlderLight = lightColorScheme(
    primary = Color(0xFF006D36), onPrimary = Color.White, primaryContainer = Color(0xFF98F7B3), onPrimaryContainer = Color(0xFF00210C),
    secondaryContainer = Color(0xFFD3E8D6), onSecondaryContainer = Color(0xFF0E1F13),
)

@Composable
fun TattleTheme(amoled: Boolean, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val dynamic = Build.VERSION.SDK_INT >= 31
    var scheme = when {
        dynamic && dark -> dynamicDarkColorScheme(context)
        dynamic -> dynamicLightColorScheme(context)
        dark -> OlderDark
        else -> OlderLight
    }
    if (dark && amoled) {
        scheme = scheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color.Black,
            surfaceContainer = Color.Black,
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
