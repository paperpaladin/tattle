// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.ui.LocalGrant
import kotlinx.coroutines.delay

/**
 * How a test reports its end. NOT_RUN means the user left without choosing: nothing is recorded.
 * The note is a short fact for the report, such as "10 touch points".
 */
internal typealias Finish = (TestResult, String?) -> Unit

/**
 * The common layout: an instruction line, the live readout in [content], and Pass, Fail and Skip.
 * [note] is read when Pass or Fail is pressed. Pass can be held back until the criterion is met.
 */
@Composable
internal fun TestFrame(
    instruction: String,
    finish: Finish,
    modifier: Modifier = Modifier,
    note: () -> String? = { null },
    passEnabled: Boolean = true,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text(instruction, style = MaterialTheme.typography.bodyMedium)
        Column(
            Modifier.weight(1f).fillMaxWidth().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
        VerdictRow(finish, note, passEnabled)
    }
}

@Composable
internal fun VerdictRow(finish: Finish, note: () -> String? = { null }, passEnabled: Boolean = true) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        TextButton(onClick = { finish(TestResult.PASS, note()) }, enabled = passEnabled) { Text(stringResource(R.string.hwtest_pass)) }
        TextButton(onClick = { finish(TestResult.FAIL, note()) }) { Text(stringResource(R.string.hwtest_fail)) }
        TextButton(onClick = { finish(TestResult.SKIP, null) }) { Text(stringResource(R.string.hwtest_skip)) }
    }
}

/** A test that cannot run here: the reason, and Skip, which records the reason in the report. */
@Composable
internal fun UnavailableFrame(reason: String, finish: Finish) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { finish(TestResult.SKIP, reason) }) { Text(stringResource(R.string.hwtest_skip)) }
    }
}

/** The Activity behind a context, found through any ContextWrapper layers, or null. */
internal fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Runs [content] with the Activity, or shows why it cannot and offers Skip. */
@Composable
internal fun WithActivity(finish: Finish, content: @Composable (Activity) -> Unit) {
    val activity = LocalContext.current.findActivity()
    if (activity == null) UnavailableFrame(stringResource(R.string.hwtest_no_activity), finish) else content(activity)
}

/** Runs [content] on API [sdk] or later, or says so and offers Skip. */
@Composable
internal fun FromSdk(sdk: Int, finish: Finish, content: @Composable () -> Unit) {
    if (Build.VERSION.SDK_INT >= sdk) content() else UnavailableFrame(stringResource(R.string.hwtest_unsupported_before, sdk, Build.VERSION.SDK_INT), finish)
}

/**
 * Asks for [permission] through LocalGrant if it is not held, then runs [content]. LocalGrant gives no
 * answer back, so the outcome is read from the permission itself: granted when it appears, refused when
 * the activity has been away and back (the system prompt) and the permission is still missing, or when
 * no prompt appeared within two seconds (already refused for good). A refusal skips the test with the reason.
 */
@Composable
internal fun WithPermission(permission: String, finish: Finish, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val grant = LocalGrant.current
    val activity = context.findActivity()
    fun held() = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    var state by remember { mutableStateOf(if (held()) PermState.GRANTED else PermState.WAITING) }
    var awayAndBack by remember { mutableStateOf(false) }
    DisposableEffect(activity) {
        var away = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) away = true
            if (event == Lifecycle.Event.ON_RESUME && away) awayAndBack = true
        }
        activity?.let { (it as? androidx.lifecycle.LifecycleOwner)?.lifecycle?.addObserver(observer) }
        onDispose { activity?.let { (it as? androidx.lifecycle.LifecycleOwner)?.lifecycle?.removeObserver(observer) } }
    }
    LaunchedEffect(Unit) {
        if (state == PermState.GRANTED) return@LaunchedEffect
        grant(permission)
        var waited = 0L
        while (state == PermState.WAITING) {
            delay(250)
            waited += 250
            state = when {
                held() -> PermState.GRANTED
                awayAndBack && waited > 500 -> PermState.REFUSED
                !awayAndBack && waited > 2000 -> PermState.REFUSED
                else -> PermState.WAITING
            }
        }
    }
    when (state) {
        PermState.GRANTED -> content()
        PermState.WAITING -> UnavailableWaiting(permission, finish)
        PermState.REFUSED -> {
            val reason = stringResource(R.string.hwtest_permission_refused, permission.substringAfterLast('.'))
            LaunchedEffect(Unit) { finish(TestResult.SKIP, reason) }
            UnavailableFrame(reason, finish)
        }
    }
}

private enum class PermState { WAITING, GRANTED, REFUSED }

@Composable
private fun UnavailableWaiting(permission: String, finish: Finish) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.hwtest_permission_waiting, permission.substringAfterLast('.')), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { finish(TestResult.SKIP, null) }) { Text(stringResource(R.string.hwtest_skip)) }
    }
}

/** One decimal, with a dot whatever the locale, for the readouts. */
internal fun oneDp(v: Double): String = String.format(java.util.Locale.ROOT, "%.1f", v)

internal fun twoDp(v: Double): String = String.format(java.util.Locale.ROOT, "%.2f", v)
