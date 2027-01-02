// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.paperpaladin.tattle.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

private const val GRANT_REQUEST_CODE = 4601

/**
 * The controls for elevated access: the choice between Off, Shizuku and root, the live state of Shizuku with a
 * button to ask for its permission, and a test that runs the command `id`. Nothing elevated runs until the user
 * picks Shizuku or root, and the test runs only when the user presses it. Place it on a tools screen.
 */
@Composable
fun ElevatedControls() {
    val context = LocalContext.current
    val resources = LocalResources.current
    var mode by remember { mutableStateOf(ElevatedSettings.mode(context)) }
    // Read off the main thread: the calls go over Binder and block when Shizuku hangs. Null until the first read.
    var shizuku by remember { mutableStateOf<ShizukuState?>(null) }
    val scope = rememberCoroutineScope()
    val refresh: () -> Unit = { scope.launch { shizuku = withContext(Dispatchers.IO) { shizukuState(context) } } }
    var grantNote by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var testNote by remember { mutableStateOf<String?>(null) }

    // The state is read again when the user returns from the Shizuku app, where it is started and granted.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    // The answer to the permission dialog arrives here. The listener is removed when the controls leave the screen.
    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { code, result ->
            if (code == GRANT_REQUEST_CODE) {
                val answer = if (result == PackageManager.PERMISSION_GRANTED) R.string.elevated_grant_granted else R.string.elevated_grant_denied
                grantNote = resources.getString(R.string.elevated_grant_result, resources.getString(answer))
                refresh()
            }
        }
        val added = try {
            Shizuku.addRequestPermissionResultListener(listener)
            true
        } catch (_: Throwable) {
            false
        }
        onDispose {
            if (added) try { Shizuku.removeRequestPermissionResultListener(listener) } catch (_: Throwable) {}
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.elevated_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.elevated_summary), style = MaterialTheme.typography.bodyMedium)

        ModeChoice(mode == ElevatedMode.OFF, R.string.elevated_mode_off, R.string.elevated_mode_off_text) {
            mode = ElevatedMode.OFF
            ElevatedSettings.setMode(context, mode)
        }
        ModeChoice(mode == ElevatedMode.SHIZUKU, R.string.elevated_mode_shizuku, R.string.elevated_mode_shizuku_text) {
            mode = ElevatedMode.SHIZUKU
            ElevatedSettings.setMode(context, mode)
            refresh()
        }
        ModeChoice(mode == ElevatedMode.ROOT, R.string.elevated_mode_root, R.string.elevated_mode_root_text) {
            mode = ElevatedMode.ROOT
            ElevatedSettings.setMode(context, mode)
        }

        Text(stringResource(R.string.elevated_shizuku_heading), Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge)
        shizuku?.let { shizuku ->
        val version = shizuku.serverVersion?.toString() ?: stringResource(R.string.elevated_shizuku_unknown_version)
        val uid = when (shizuku.serverUid) {
            0 -> stringResource(R.string.elevated_shizuku_uid_root)
            2000 -> stringResource(R.string.elevated_shizuku_uid_shell)
            null -> "?"
            else -> stringResource(R.string.elevated_shizuku_uid_other, shizuku.serverUid ?: 0)
        }
        Text(
            when (shizuku.stage) {
                ShizukuStage.NOT_INSTALLED -> stringResource(R.string.elevated_shizuku_not_installed)
                ShizukuStage.NOT_RUNNING -> stringResource(R.string.elevated_shizuku_not_running)
                ShizukuStage.NO_PERMISSION -> stringResource(R.string.elevated_shizuku_no_permission, version, uid)
                ShizukuStage.READY -> stringResource(R.string.elevated_shizuku_ready, version, uid)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        shizuku.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        Row {
            if (shizuku.stage == ShizukuStage.NO_PERMISSION) {
                TextButton(onClick = {
                    grantNote = try {
                        Shizuku.requestPermission(GRANT_REQUEST_CODE)
                        null
                    } catch (t: Throwable) {
                        resources.getString(R.string.elevated_grant_failed, t.toString())
                    }
                }) { Text(stringResource(R.string.elevated_grant)) }
            }
            TextButton(onClick = refresh) { Text(stringResource(R.string.elevated_refresh)) }
        }
        }
        grantNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        Text(stringResource(R.string.elevated_root_heading), Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge)
        Text(stringResource(R.string.elevated_root_test_hint), style = MaterialTheme.typography.bodyMedium)
        TextButton(
            enabled = mode != ElevatedMode.OFF && !testing,
            onClick = {
                testing = true
                testNote = resources.getString(R.string.elevated_root_testing)
                // Off the main thread: su can wait for the user to answer the root manager.
                Thread {
                    val r = runElevated(context, "id", 10_000)
                    testNote = r.failure?.let { resources.getString(R.string.elevated_root_test_failed, it) }
                        ?: if (r.ok) resources.getString(R.string.elevated_root_test_output, r.stdout.trim())
                        else resources.getString(R.string.elevated_root_test_failed, "exit code ${r.exitCode}: ${r.stderr.trim()}")
                    testing = false
                }.apply { isDaemon = true }.start()
            },
        ) { Text(stringResource(R.string.elevated_root_test)) }
        testNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

        Text(stringResource(R.string.elevated_note), style = MaterialTheme.typography.bodySmall)
    }
}

/** One radio button with its name and one sentence under it. */
@Composable
private fun ModeChoice(selected: Boolean, title: Int, text: Int, onSelect: () -> Unit) {
    // The whole row selects, so a screen reader reads the name and the sentence with the button.
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = selected, role = Role.RadioButton, onClick = onSelect), verticalAlignment = Alignment.Top) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(12.dp))
        Column(Modifier.padding(top = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
            Text(stringResource(text), style = MaterialTheme.typography.bodySmall)
        }
    }
}
