// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

// Pure helpers for the <Tab>AuditRows.kt files. No Android imports, so they run in plain JUnit.

/** The name of an SdkExtensions key. The numbers are the VERSION_CODES of the release each extension began at. */
fun auditExtensionName(key: Int): String = when (key) {
    30 -> "R extensions"
    31 -> "S extensions"
    33 -> "T extensions"
    34 -> "U extensions"
    1_000_000 -> "Ad services"
    else -> "extension $key"
}

/** All extension versions as "name version" pairs, in key order. */
fun auditExtensionList(versions: Map<Int, Int>): String =
    versions.toSortedMap().entries.joinToString(", ") { "${auditExtensionName(it.key)} ${it.value}" }

/** The mode an AppOpsManager check returns. The numbers are the MODE_* constants. */
fun auditAppOpModeName(mode: Int): String = when (mode) {
    0 -> "allowed (0)"
    1 -> "ignored (1)"
    2 -> "errored (2)"
    3 -> "default (3)"
    4 -> "foreground only (4)"
    else -> "unknown ($mode)"
}

/** Microwatt-seconds as a plain number with its unit, or null where the monitor reports -1 (unavailable). */
fun auditEnergyText(microwattSeconds: Long): String? =
    if (microwattSeconds < 0) null else "$microwattSeconds uWs"

/** A headroom figure: a percentage of the limit, or null for NaN, which is how the platform says "not supported". */
fun auditHeadroomText(value: Float): String? =
    if (value.isNaN()) null else "${"%.1f".format(java.util.Locale.ROOT, value)} (percent of the limit)"

/** A count with one unit word, for example "1 route" or "3 routes". */
fun auditCount(n: Int, singular: String): String = if (n == 1) "1 $singular" else "$n ${singular}s"

/**
 * Runs the block on a helper thread and waits at most [millis]. Returns null if it has not finished by then, and
 * rethrows what the block threw. The helper thread is interrupted on the way out.
 */
fun <T> auditWithTimeout(millis: Long, block: () -> T): T? {
    val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
    try {
        return try {
            pool.submit<T> { block() }.get(millis, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            null
        } catch (e: java.util.concurrent.ExecutionException) {
            throw e.cause ?: e
        }
    } finally {
        pool.shutdownNow()
    }
}
