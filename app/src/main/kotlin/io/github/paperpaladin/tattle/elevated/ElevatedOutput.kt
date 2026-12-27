// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * What one elevated command gave back. [failure] is set when the command could not be run or did not
 * finish (no su, refused, timeout, Shizuku missing); then [exitCode] may be null. A command that ran and
 * exited non-zero has a null [failure] and its own exit code and stderr.
 */
data class ElevatedResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int?,
    val failure: String?,
    /** True when stdout was cut at the output cap. A note is also appended to stdout. */
    val truncated: Boolean = false,
) {
    val ok: Boolean get() = failure == null && exitCode == 0

    /** The output, or an exception carrying the reason, so a guarded row shows it as text. */
    fun stdoutOrThrow(): String {
        failure?.let { throw IllegalStateException(it) }
        if (exitCode != 0) throw IllegalStateException("exit code $exitCode: ${stderr.trim().ifEmpty { "no error text" }}")
        return stdout
    }

    companion object {
        fun failed(reason: String) = ElevatedResult("", "", null, reason)
    }
}

/** Largest output kept from one command. */
const val OUTPUT_CAP_BYTES = 512 * 1024

/**
 * Reads the stream to its end but keeps only the first [cap] bytes. The rest is read and thrown away, so the
 * writing process never blocks on a full pipe. Returns the text and whether anything was dropped.
 */
fun readCapped(input: InputStream, cap: Int): Pair<String, Boolean> {
    val kept = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var dropped = false
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        val room = cap - kept.size()
        if (room > 0) kept.write(buffer, 0, minOf(n, room))
        if (n > room) dropped = true
    }
    return kept.toString(Charsets.UTF_8.name()) to dropped
}

/**
 * Starts [argv], drains stdout and stderr on two threads at once (so neither pipe can fill and stall the
 * process), waits up to [timeoutMs] and kills the process if it is still running. Blocking: call it off the
 * main thread. [argv] is always fixed text chosen by this app, never user input.
 */
fun runProcess(argv: List<String>, timeoutMs: Long, capBytes: Int = OUTPUT_CAP_BYTES): ElevatedResult {
    val process = try {
        ProcessBuilder(argv).start()
    } catch (e: Exception) {
        return ElevatedResult.failed("could not start ${argv.first()}: $e")
    }
    try {
        process.outputStream.close() // nothing to send; stops a command from waiting on stdin
    } catch (_: Exception) {
    }
    var out = "" to false
    var err = "" to false
    val outThread = Thread { out = try { readCapped(process.inputStream, capBytes) } catch (_: Exception) { out } }
    val errThread = Thread { err = try { readCapped(process.errorStream, capBytes) } catch (_: Exception) { err } }
    outThread.isDaemon = true
    errThread.isDaemon = true
    outThread.start()
    errThread.start()
    return try {
        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) process.destroyForcibly()
        // A killed command can leave a grandchild holding the pipe open, so the join is bounded.
        outThread.join(500)
        errThread.join(500)
        if (!finished) {
            // Closing the pipes ends a reader still blocked on that grandchild, so neither thread nor descriptor is left behind.
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
        }
        val note = if (out.second) "\n[output cut at $capBytes bytes]" else ""
        if (!finished) {
            ElevatedResult(out.first + note, err.first, null, "timed out after $timeoutMs ms and was stopped", out.second)
        } else {
            ElevatedResult(out.first + note, err.first, process.exitValue(), null, out.second)
        }
    } catch (e: InterruptedException) {
        process.destroyForcibly()
        Thread.currentThread().interrupt()
        ElevatedResult.failed("interrupted: $e")
    }
}

/** The words in su's error text that mean the user or the root manager said no. */
// Not "permission": a command that ran as root and was turned away prints "Permission Denial", which is not su refusing.
private val refusalWords = listOf("denied", "not allowed", "refused", "not permitted", "not authorized")

/** A readable reason when su ran but did not run the command, or null when the command itself ran. */
fun classifySuFailure(exitCode: Int?, stderr: String): String? {
    if (exitCode == null || exitCode == 0) return null
    val text = stderr.trim()
    return if (refusalWords.any { text.contains(it, ignoreCase = true) }) "su refused: ${text.lineSequence().first()}" else null
}

/** The directories of a PATH value, with the standard Android places that a restricted PATH may leave out. */
fun suCandidates(pathVariable: String?): List<String> =
    ((pathVariable ?: "").split(':').filter { it.isNotBlank() } + listOf("/system/bin", "/system/xbin", "/sbin", "/su/bin", "/vendor/bin", "/product/bin"))
        .distinct().map { "$it/su" }

/** The su binaries that exist as files. Existence only: nothing is executed. SELinux may hide a file that exists. */
fun findSu(pathVariable: String?, exists: (String) -> Boolean = { File(it).exists() }): List<String> =
    suCandidates(pathVariable).filter { exists(it) }

/**
 * The Shizuku user service returns one string, so the result is packed into it: exit code, truncated flag and
 * failure on the first three lines, the length of stderr on the fourth, then stderr followed by stdout.
 */
fun encodeServiceResult(r: ElevatedResult): String =
    "${r.exitCode ?: ""}\n${if (r.truncated) 1 else 0}\n${r.failure?.replace('\n', ' ') ?: ""}\n${r.stderr.length}\n${r.stderr}${r.stdout}"

fun decodeServiceResult(text: String): ElevatedResult {
    val lines = text.split("\n", limit = 5)
    require(lines.size == 5) { "malformed service reply" }
    val errLength = lines[3].toIntOrNull() ?: throw IllegalArgumentException("malformed service reply")
    val rest = lines[4]
    require(errLength in 0..rest.length) { "malformed service reply" }
    return ElevatedResult(
        stdout = rest.substring(errLength),
        stderr = rest.substring(0, errLength),
        exitCode = lines[0].toIntOrNull(),
        failure = lines[2].ifEmpty { null },
        truncated = lines[1] == "1",
    )
}
