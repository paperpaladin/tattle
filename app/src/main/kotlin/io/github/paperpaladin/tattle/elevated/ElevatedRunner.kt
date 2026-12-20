// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import android.content.Context
import android.os.Looper

/**
 * Runs one shell command with the access the user chose, and returns what it printed or why it could not run.
 * Blocking: it waits for the process, so it must not be called on the main thread. Called there, it returns a
 * failure instead of freezing the screen.
 *
 * [command] is fixed text chosen by this app. It is handed to a shell as it is, so it must never contain text a
 * user typed, nor text read from another app, a file or the network.
 *
 * Nothing runs while the mode is OFF.
 *
 * Root uses a plain `su -c` process and no library. The spec names libsu, but libsu is published only on JitPack,
 * and this project takes dependencies from Maven Central and Google's Maven only. A fresh su process per command
 * costs some milliseconds, which is acceptable for a few dozen commands.
 */
fun runElevated(context: Context, command: String, timeoutMs: Long = 5000): ElevatedResult {
    if (Looper.myLooper() == Looper.getMainLooper()) return ElevatedResult.failed("elevated commands must not run on the main thread")
    return when (ElevatedSettings.mode(context)) {
        ElevatedMode.OFF -> ElevatedResult.failed("elevated access is off")
        ElevatedMode.ROOT -> runAsRoot(command, timeoutMs)
        ElevatedMode.SHIZUKU -> runViaShizuku(context, command, timeoutMs)
    }
}

private fun runAsRoot(command: String, timeoutMs: Long): ElevatedResult {
    val result = runProcess(listOf("su", "-c", command), timeoutMs)
    val failure = result.failure
    if (failure != null) {
        // ProcessBuilder says "error=2, No such file or directory" when there is no su on the PATH.
        return if (failure.contains("No such file") || failure.contains("error=2")) {
            ElevatedResult.failed("no su binary found on this device ($failure)")
        } else if (failure.startsWith("timed out")) {
            result.copy(failure = "$failure; su may be waiting for an answer in the root manager")
        } else {
            result
        }
    }
    classifySuFailure(result.exitCode, result.stderr)?.let { return result.copy(failure = it) }
    return result
}

// Replaced by the Shizuku user service in the next change.
private fun runViaShizuku(context: Context, command: String, timeoutMs: Long): ElevatedResult =
    ElevatedResult.failed("the Shizuku route is not built yet")
