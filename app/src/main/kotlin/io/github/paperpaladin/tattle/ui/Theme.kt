// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.ui

import android.os.Build
import android.text.TextUtils
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import io.github.paperpaladin.tattle.R
import java.util.Locale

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
    // The layout follows the language the app's text is in, not the phone's. With only English text, an Arabic,
    // Hebrew or Persian phone laid English paragraphs out right to left and moved their full stops and numbers.
    // A right-to-left translation changes text_language, and the layout mirrors with it.
    val rtl = TextUtils.getLayoutDirectionFromLocale(Locale.forLanguageTag(stringResource(R.string.text_language))) == View.LAYOUT_DIRECTION_RTL
    CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
