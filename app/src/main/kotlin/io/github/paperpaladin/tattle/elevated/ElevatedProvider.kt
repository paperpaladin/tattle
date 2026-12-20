// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import android.content.Context
import android.os.SystemClock
import io.github.paperpaladin.tattle.R
import io.github.paperpaladin.tattle.model.Access
import io.github.paperpaladin.tattle.model.Field
import io.github.paperpaladin.tattle.model.Stability
import io.github.paperpaladin.tattle.model.field

// The Elevated section. Ids start with "elevated.". Register it in Sections.kt as
//     Triple("elevated", R.string.section_elevated, ::elevatedFields)
// With the mode Off it reads only unprivileged state and runs nothing. With a mode on, every row is tagged Shizuku
// or Root and comes from one fixed command, run one after another inside a total budget.

/** The whole section is allowed about this long. Commands that start after it is spent say so. */
private const val SECTION_BUDGET_MS = 15_000L

fun elevatedFields(context: Context): List<Field> {
    val mode = ElevatedSettings.mode(context)
    if (mode == ElevatedMode.OFF) return offFields(context)
    val run = ElevatedRun(context, if (mode == ElevatedMode.SHIZUKU) Access.Shizuku else Access.Root, SECTION_BUDGET_MS)
    val via = context.getString(if (mode == ElevatedMode.SHIZUKU) R.string.elevated_via_shizuku else R.string.elevated_via_root)
    val status = run.row("elevated.status", context.getString(R.string.elevated_status), "ElevatedSettings.mode") {
        context.getString(R.string.elevated_status_on, via)
    }
    return listOf(status) + getpropRows(run) + cpuLoadRows(run) + thermalRows(run) + gpuSysfsRows(run) + identityRows(run) + settingsRows(run) + featureRows(run) + dumpsysRows(run) + processRows(run)
}

/** One section's worth of elevated commands: the access to tag rows with and what is left of the time budget. */
internal class ElevatedRun(val context: Context, val access: Access, private val budgetMs: Long) {
    private val started = SystemClock.elapsedRealtime()

    private fun remaining() = budgetMs - (SystemClock.elapsedRealtime() - started)

    /** Runs [command] with the smaller of [timeoutMs] and the time left. Never throws. */
    fun run(command: String, timeoutMs: Long = 5000): ElevatedResult {
        val left = remaining()
        if (left <= 0) return ElevatedResult.failed(context.getString(R.string.elevated_budget_spent))
        return runElevated(context, command, minOf(timeoutMs, left))
    }

    /** The output of [command], or an exception (turned into a Blocked row) saying why there is none. */
    fun text(command: String, timeoutMs: Long = 5000): String = run(command, timeoutMs).stdoutOrThrow()

    fun row(
        id: String,
        label: String,
        source: String,
        stability: Stability? = null,
        sensitive: Boolean = false,
        read: () -> Any?,
    ): Field = field(id, label, source, access, stability, sensitive, read = read)
}

/** The short list shown while access is off: what to do, and the state of Shizuku and su, all read without running anything. */
private fun offFields(context: Context): List<Field> {
    fun s(id: Int, vararg args: Any) = context.getString(id, *args)
    val state = shizukuState(context)
    fun uid(u: Int?) = when (u) {
        0 -> s(R.string.elevated_shizuku_uid_root)
        2000 -> s(R.string.elevated_shizuku_uid_shell)
        null -> "?"
        else -> s(R.string.elevated_shizuku_uid_other, u)
    }
    return listOf(
        field("elevated.status", s(R.string.elevated_status), "ElevatedSettings.mode") { s(R.string.elevated_status_off) },
        field("elevated.shizuku.installed", s(R.string.elevated_shizuku_installed), "PackageManager.getPackageInfo(moe.shizuku.privileged.api)") {
            if (state.installed) s(R.string.elevated_shizuku_installed_yes, state.appVersion ?: "?") else s(R.string.elevated_shizuku_installed_no)
        },
        field("elevated.shizuku.running", s(R.string.elevated_shizuku_running), "Shizuku.pingBinder(), Shizuku.getVersion()") {
            state.error?.let { throw IllegalStateException(it) }
            if (state.running) s(R.string.elevated_shizuku_running_yes, state.serverVersion?.toString() ?: "?", uid(state.serverUid))
            else s(R.string.elevated_shizuku_running_no)
        },
        field("elevated.shizuku.permission", s(R.string.elevated_shizuku_permission), "Shizuku.checkSelfPermission()") {
            when {
                !state.running -> s(R.string.elevated_shizuku_permission_unknown)
                state.permissionGranted -> s(R.string.elevated_shizuku_permission_granted)
                else -> s(R.string.elevated_shizuku_permission_not_granted)
            }
        },
        field("elevated.su.binary", s(R.string.elevated_su_binary), "File.exists() on each PATH directory and the usual places") {
            val found = findSu(System.getenv("PATH"))
            if (found.isEmpty()) s(R.string.elevated_su_missing) else s(R.string.elevated_su_found, found.joinToString(", "))
        },
    )
}
