// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.providers

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import androidx.annotation.ChecksSdkIntAtLeast
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field
import io.github.paperpaladin.tattle.model.toFieldValue
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

// The fingerprint tab: the values that device-fingerprinting code collects and that no other
// tab shows yet. Every id starts with "fp.". docs/fingerprint-coverage.md lists each signal
// with its source and says which tab covers it.
//
// API levels were checked against the SDK's api-versions.xml (platform 37.2) and permissions
// against developer.android.com in December 2026. Nothing here needs a runtime permission.
// Two normal permissions are used: USE_BIOMETRIC and USE_FINGERPRINT, for the enrolment state.
// Restrictions that depend on targetSdk (this app targets 37) are noted next to each read.

fun fingerprintFields(context: Context): List<Field> {
    val rows = hardwareFields(context) + glFields(context) + personalFields(context) +
        settingsFields(context) + instanceFields(context)
    return combinedFields(context, rows) + rows
}

/**
 * The combined hashes. Their inputs are Field ids. Most are rows of this tab. A few belong to
 * other tabs, and are read again here so that this provider does not have to run those tabs.
 */
private fun combinedFields(context: Context, rows: List<Field>): List<Field> {
    val borrowed = listOf(
        field("build.manufacturer", "", "") { Build.MANUFACTURER },
        field("build.model", "", "") { Build.MODEL },
        field("build.abis", "", "") { Build.SUPPORTED_ABIS },
        field("build.fingerprint", "", "") { Build.FINGERPRINT },
        field("build.version.release", "", "") { Build.VERSION.RELEASE },
        field("build.version.sdk", "", "") { Build.VERSION.SDK_INT },
        field("build.version.security_patch", "", "") { Build.VERSION.SECURITY_PATCH },
        field("kernel.os_version", "", "") { System.getProperty("os.version") },
        field("id.other.total_storage_bytes", "", "") { StatFs(Environment.getDataDirectory().path).totalBytes },
    )
    val all = rows + borrowed
    fun hash(id: String, label: Int, inputs: List<String>, stability: Stability) = field(
        id, context.getString(label), "SHA-256 over one \"id=value\" line for each of: ${inputs.joinToString(", ")}",
        stability = stability, sensitive = true,
    ) {
        context.getString(
            R.string.fp_hash_value, FingerprintHash.fingerprint(inputs, all), FingerprintHash.present(inputs, all), inputs.size,
        )
    }
    return listOf(
        hash("fp.hash.hardware", R.string.fp_hash_hardware, FingerprintHash.HARDWARE, Stability.PERMANENT_HARDWARE),
        hash("fp.hash.reinstall", R.string.fp_hash_reinstall, FingerprintHash.REINSTALL, Stability.USER_CHANGEABLE),
        hash("fp.hash.everything", R.string.fp_hash_everything, FingerprintHash.EVERYTHING, Stability.USER_CHANGEABLE),
    )
}

/** Runs a call that may hang on a worker thread and gives up after the limit. */
internal fun <T> withTimeout(seconds: Long = 3, block: () -> T): T {
    val worker = Executors.newSingleThreadExecutor()
    try {
        return worker.submit(Callable(block)).get(seconds, TimeUnit.SECONDS)
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    } catch (e: TimeoutException) {
        throw TimeoutException("no answer within $seconds s")
    } finally {
        worker.shutdownNow()
    }
}

/**
 * A list as a tracker would keep it: one summary row with the count and a SHA-256 over the
 * sorted "name=value" entries, then one row per entry unless rows is false. The entry rows
 * are built from what the summary read, so a failed read leaves the one Blocked summary row.
 */
// The annotation tells lint that the read only runs when the device is at minSdk or later.
@ChecksSdkIntAtLeast(parameter = 8, lambda = 10)
internal inline fun listRows(
    context: Context,
    id: String,
    label: String,
    source: String,
    stability: Stability? = null,
    sensitive: Boolean = false,
    access: Access = Access.None,
    rows: Boolean = true,
    minSdk: Int = 0,
    sdkInt: Int = Build.VERSION.SDK_INT,
    read: () -> List<Pair<String, String>>,
): List<Field> {
    var entries = emptyList<Pair<String, String>>()
    val summary = field(id, label, source, access, stability, sensitive, minSdk, sdkInt) {
        entries = read().sortedBy { it.first }
        FingerprintHash.listSummary(context, entries.map { "${it.first}=${it.second}" })
    }
    if (!rows) return listOf(summary)
    val ids = FingerprintHash.uniqueIds("$id.entry", entries.map { it.first })
    return listOf(summary) + entries.mapIndexed { i, (name, value) ->
        Field(ids[i], name.ifBlank { "unnamed" }, toFieldValue(value), source, access, stability, sensitive)
    }
}
