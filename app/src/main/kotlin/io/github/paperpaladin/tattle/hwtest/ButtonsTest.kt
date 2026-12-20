// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.view.KeyEvent
import android.view.Window
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import io.github.paperpaladin.tattle.R

private const val LOG_LINES = 12

/**
 * Shows each key press as it arrives. Two listeners run side by side so the screen answers by itself whether
 * Compose is given volume keys: a Compose key handler on a focused box, and a wrapper around the activity
 * window's callback, which sees every key before any view does. Pass needs both volume keys seen by either.
 */
@Composable
internal fun ButtonsTest(finish: Finish) {
    val activity = LocalContext.current.findActivity()
    val log = remember { mutableStateListOf<String>() }
    var seen by remember { mutableStateOf(emptySet<Int>()) }
    var windowCount by remember { mutableIntStateOf(0) }
    var composeCount by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val composeTag = stringResource(R.string.hwtest_buttons_source_compose)
    val resources = LocalResources.current
    fun yes(code: Int) = resources.getString(if (code in seen) R.string.hwtest_seen else R.string.hwtest_not_seen)
    val windowTag = stringResource(R.string.hwtest_buttons_source_window)

    fun record(tag: String, e: KeyEvent) {
        if (e.action != KeyEvent.ACTION_DOWN || e.repeatCount > 0) return
        seen = seen + e.keyCode
        log.add(0, "$tag  ${KeyEvent.keyCodeToString(e.keyCode)}")
        while (log.size > LOG_LINES) log.removeAt(log.lastIndex)
    }

    DisposableEffect(activity) {
        val window = activity?.window
        val original = window?.callback
        val wrapper = original?.let {
            object : Window.Callback by it {
                override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) windowCount++
                    record(windowTag, event)
                    return it.dispatchKeyEvent(event)
                }
            }
        }
        if (wrapper != null) window.callback = wrapper
        onDispose { if (wrapper != null && window.callback === wrapper) window.callback = original }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val volumeBoth = KeyEvent.KEYCODE_VOLUME_UP in seen && KeyEvent.KEYCODE_VOLUME_DOWN in seen
    TestFrame(
        stringResource(R.string.hwtest_buttons_help),
        finish,
        note = {
            val others = seen.filter { it != KeyEvent.KEYCODE_VOLUME_UP && it != KeyEvent.KEYCODE_VOLUME_DOWN }
            listOf(
                resources.getString(R.string.hwtest_buttons_note_volume, yes(KeyEvent.KEYCODE_VOLUME_UP), yes(KeyEvent.KEYCODE_VOLUME_DOWN)),
                others.takeIf { it.isNotEmpty() }?.joinToString(", ") { KeyEvent.keyCodeToString(it).removePrefix("KEYCODE_") },
            ).filterNotNull().joinToString("; ")
        },
        passEnabled = volumeBoth,
    ) {
        Box(
            Modifier.fillMaxSize().focusRequester(focus).focusable().onPreviewKeyEvent { e ->
                val native = e.nativeKeyEvent
                if (native.action == KeyEvent.ACTION_DOWN && native.repeatCount == 0) composeCount++
                record(composeTag, native)
                // Back must still leave the test.
                native.keyCode != KeyEvent.KEYCODE_BACK
            },
        ) {
            Column {
                Text(
                    stringResource(R.string.hwtest_buttons_status, yes(KeyEvent.KEYCODE_VOLUME_UP), yes(KeyEvent.KEYCODE_VOLUME_DOWN)),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(stringResource(R.string.hwtest_buttons_counts, windowCount, composeCount), style = MaterialTheme.typography.bodySmall)
                log.forEach { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
