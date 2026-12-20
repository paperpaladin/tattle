// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

/** A read that failed for a reason the code already knows, so [message] is the whole explanation. */
internal class Unreadable(message: String) : Exception(message)

/**
 * Wraps each read of one tick. A failure becomes null and a reason under the metric's key; the
 * first reason for a key wins. Nothing thrown inside a read escapes.
 */
internal class ReadLog {
    private val reasons = HashMap<String, String>()

    fun <T> read(key: String, block: () -> T): T? = try {
        block()
    } catch (e: Exception) {
        fail(key, e)
        null
    }

    fun fail(key: String, e: Exception) {
        reasons.putIfAbsent(key, if (e is Unreadable) e.message.orEmpty() else "${e.javaClass.simpleName}: ${e.message}")
    }

    fun note(key: String, reason: String) {
        reasons.putIfAbsent(key, reason)
    }

    fun reasons(): Map<String, String> = HashMap(reasons)
}
