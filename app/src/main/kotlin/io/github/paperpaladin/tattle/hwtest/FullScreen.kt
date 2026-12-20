// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * A panel over the whole screen, system bars hidden, screen kept on while it is open. It is a dialog window,
 * so it covers the app's own title bar too. [onTap] gets every tap; when [verdict] is true Pass, Fail and
 * Skip are drawn over everything. Leaving with Back records nothing. System brightness is never touched.
 */
@Composable
internal fun FullScreenPanel(
    finish: Finish,
    verdict: Boolean,
    onTap: () -> Unit,
    note: () -> String? = { null },
    content: @Composable BoxScope.() -> Unit,
) {
    WithActivity(finish) { activity ->
        DisposableEffect(activity) {
            val window = activity.window
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        Dialog(
            onDismissRequest = { finish(TestResult.NOT_RUN, null) },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            val view = LocalView.current
            val window = (view.parent as? DialogWindowProvider)?.window
            LaunchedEffect(window) {
                // Cosmetic only: if any of this is refused the panel still works, just with the bars showing.
                runCatching {
                    if (window != null) {
                        if (Build.VERSION.SDK_INT >= 28) {
                            window.attributes = window.attributes.apply {
                                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                            }
                        }
                        WindowCompat.setDecorFitsSystemWindows(window, false)
                        WindowInsetsControllerCompat(window, view).apply {
                            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            hide(WindowInsetsCompat.Type.systemBars())
                        }
                    }
                }
            }
            Box(
                Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap),
            ) {
                content()
                if (verdict) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.padding(24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                            VerdictRow(finish, note)
                        }
                    }
                }
            }
        }
    }
}

/**
 * A full-screen test of [count] steps. The first tap hides [instruction], each later tap moves to the next
 * step, and after the last the verdict buttons appear. [draw] fills the panel for a step.
 */
@Composable
internal fun StepsPanel(finish: Finish, instruction: String, count: Int, draw: @Composable BoxScope.(step: Int) -> Unit) {
    var started by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }
    FullScreenPanel(
        finish,
        verdict = step >= count,
        onTap = { if (!started) started = true else step++ },
    ) {
        if (step < count) draw(step)
        if (!started) InstructionChip(instruction)
    }
}

/** Plain text on a surface, so it can be read over any colour. */
@Composable
internal fun BoxScope.InstructionChip(text: String, modifier: Modifier = Modifier) {
    Surface(modifier.align(Alignment.Center).padding(24.dp), shape = MaterialTheme.shapes.medium) {
        Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
