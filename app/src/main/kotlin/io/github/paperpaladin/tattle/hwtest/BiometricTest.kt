// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.hwtest

import android.app.Activity
import android.content.DialogInterface
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.paperpaladin.tattle.R

/** Errors that mean there is nothing to test: no sensor, none enrolled, or the sensor is not usable now. */
internal fun biometricErrorMeansUnavailable(code: Int): Boolean = code in UNAVAILABLE_CODES

// BIOMETRIC_ERROR_HW_UNAVAILABLE, ERROR_LOCKOUT, ERROR_LOCKOUT_PERMANENT, ERROR_NO_BIOMETRICS, ERROR_HW_NOT_PRESENT.
private val UNAVAILABLE_CODES = setOf(1, 7, 9, 11, 12)

/** The system biometric prompt with a negative button. Android 9 and later; earlier versions have no platform prompt. */
@Composable
internal fun BiometricTest(finish: Finish) {
    if (Build.VERSION.SDK_INT < 28) {
        UnavailableFrame(stringResource(R.string.hwtest_biometric_unsupported, Build.VERSION.SDK_INT), finish)
        return
    }
    WithActivity(finish) { BiometricBody(it, finish) }
}

@RequiresApi(28)
@Composable
private fun BiometricBody(activity: Activity, finish: Finish) {
    val resources = LocalResources.current
    var outcome by remember { mutableStateOf<String?>(null) }
    var rejected by remember { mutableIntStateOf(0) }
    val signal = remember { arrayOfNulls<CancellationSignal>(1) }
    DisposableEffect(Unit) { onDispose { runCatching { signal[0]?.cancel() } } }

    fun start() {
        outcome = null
        try {
            val executor = activity.mainExecutor
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle(resources.getString(R.string.hwtest_biometric_title))
                .setNegativeButton(resources.getString(R.string.hwtest_biometric_negative), executor, DialogInterface.OnClickListener { _, _ ->
                    // The button calls only this listener, not onAuthenticationError, so the outcome is set here.
                    outcome = resources.getString(R.string.hwtest_biometric_cancelled)
                })
                .build()
            val cancel = CancellationSignal()
            signal[0] = cancel
            prompt.authenticate(
                cancel, executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        finish(TestResult.PASS, resources.getString(R.string.hwtest_biometric_note_ok))
                    }

                    override fun onAuthenticationFailed() {
                        rejected++
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (biometricErrorMeansUnavailable(errorCode)) {
                            finish(TestResult.SKIP, resources.getString(R.string.hwtest_biometric_unavailable, errString.toString()))
                        } else {
                            outcome = resources.getString(R.string.hwtest_biometric_error, errorCode, errString.toString())
                        }
                    }
                },
            )
        } catch (t: Throwable) {
            outcome = t.toString()
        }
    }

    TestFrame(stringResource(R.string.hwtest_biometric_help), finish, passEnabled = false) {
        TextButton(onClick = ::start) { Text(stringResource(R.string.hwtest_biometric_show)) }
        if (rejected > 0) Text(pluralStringResource(R.plurals.hwtest_biometric_rejected, rejected, rejected))
        outcome?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}
