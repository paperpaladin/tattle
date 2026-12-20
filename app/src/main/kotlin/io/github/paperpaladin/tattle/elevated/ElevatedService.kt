// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import android.content.Context
import kotlin.system.exitProcess

/**
 * The code that Shizuku runs in its own process, as the shell uid (or root, if Shizuku was started by root).
 * Shizuku v13 tries the constructor that takes a Context first and falls back to the empty one. That Context is not
 * a normal app Context, so this class does not use it.
 *
 * The reply travels through one Binder transaction, whose buffer is about 1 MB shared by all transactions. Strings
 * cross as UTF-16, so the output is capped at 300,000 characters and the error text at 8,000, well under that.
 */
class ElevatedService() : IElevatedService.Stub() {
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this()

    override fun run(command: String, timeoutMs: Long): String {
        val r = try {
            runProcess(listOf("sh", "-c", command), timeoutMs, SERVICE_OUTPUT_CAP)
        } catch (t: Throwable) {
            ElevatedResult.failed("the service could not run the command: $t")
        }
        return encodeServiceResult(r.copy(stderr = r.stderr.take(SERVICE_ERROR_CAP)))
    }

    override fun destroy() {
        exitProcess(0)
    }

    private companion object {
        const val SERVICE_OUTPUT_CAP = 300_000
        const val SERVICE_ERROR_CAP = 8_000
    }
}
