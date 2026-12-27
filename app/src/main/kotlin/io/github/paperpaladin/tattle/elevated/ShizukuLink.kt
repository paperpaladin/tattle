// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.elevated

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.IBinder
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// Written against the Shizuku-API README (github.com/RikkaApps/Shizuku-API, read for 13.1.5) and the class
// signatures in the 13.1.5 api artifact:
//  - ShizukuProvider in the manifest receives Shizuku's binder. No Application code is needed for that.
//  - A user service is bound with Shizuku.bindUserService(UserServiceArgs, ServiceConnection). The service class
//    must be an IBinder; here it is ElevatedService, which extends the AIDL Stub.
//  - unbindUserService does not end the process by itself, so the service implements destroy().
//  - Without an explicit tag, the class name is the tag, which R8 can change. A tag is set.
// The README says nothing about <queries> or ProGuard rules beyond the tag, and the app holds QUERY_ALL_PACKAGES.

private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
private const val SERVICE_VERSION = 1

/** Where the user stands with Shizuku. Reading this runs nothing elevated. */
enum class ShizukuStage { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, READY }

data class ShizukuState(
    val installed: Boolean,
    val appVersion: String?,
    val running: Boolean,
    /** The Shizuku server's API version, when it is running. */
    val serverVersion: Int?,
    /** 0 when the server runs as root, 2000 when it runs as shell. */
    val serverUid: Int?,
    val permissionGranted: Boolean,
    /** Set when asking Shizuku a question threw. */
    val error: String? = null,
) {
    val stage: ShizukuStage
        get() = when {
            !running && !installed -> ShizukuStage.NOT_INSTALLED
            !running -> ShizukuStage.NOT_RUNNING
            !permissionGranted -> ShizukuStage.NO_PERMISSION
            else -> ShizukuStage.READY
        }
}

/** Reads the Shizuku state with package-manager and binder-ping calls only. Safe on any thread, runs no command. */
fun shizukuState(context: Context): ShizukuState {
    var installed = false
    var appVersion: String? = null
    try {
        appVersion = context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0).versionName
        installed = true
    } catch (_: PackageManager.NameNotFoundException) {
    } catch (_: Exception) {
    }
    var error: String? = null
    var running = false
    var version: Int? = null
    var uid: Int? = null
    var granted = false
    try {
        running = Shizuku.pingBinder()
        if (running) {
            version = Shizuku.getVersion()
            uid = Shizuku.getUid()
            granted = !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }
    } catch (t: Throwable) {
        error = t.toString()
    }
    return ShizukuState(installed, appVersion, running, version, uid, granted, error)
}

/** A sentence for each stage that stops a command, or null when ready. */
fun shizukuBlocker(state: ShizukuState): String? = when {
    state.error != null -> "Shizuku could not be queried: ${state.error}"
    state.stage == ShizukuStage.NOT_INSTALLED -> "Shizuku is not installed"
    state.stage == ShizukuStage.NOT_RUNNING -> "Shizuku is installed but its service is not running; start it from the Shizuku app"
    state.stage == ShizukuStage.NO_PERMISSION -> "Shizuku is running but this app has not been given permission"
    else -> null
}

/**
 * The one cached connection to the user service. Owner: this object. It is opened on the first command, reused
 * for the following ones, and closed by [releaseShizukuService], which ElevatedSettings.setMode calls when the
 * mode leaves SHIZUKU. The service process also ends when this app's process does, since the service is not a
 * daemon. If the binder dies, the next command notices and binds again.
 */
private object ShizukuConnection {
    private val lock = Any()
    @Volatile private var service: IElevatedService? = null
    @Volatile private var connection: android.content.ServiceConnection? = null
    private var args: Shizuku.UserServiceArgs? = null

    fun alive(): IElevatedService? = service?.takeIf { it.asBinder().isBinderAlive }

    /** The connected service, binding it first (and waiting up to [waitMs]) if there is none. Off the main thread only. */
    fun connect(context: Context, waitMs: Long): IElevatedService {
        synchronized(lock) {
            alive()?.let { return it }
            dropLocked()
            val latch = CountDownLatch(1)
            val newConnection = object : android.content.ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder?) {
                    // A late call from a connection already dropped after its timeout must not replace the live one.
                    if (connection !== this) return
                    service = if (binder != null && binder.pingBinder()) IElevatedService.Stub.asInterface(binder) else null
                    latch.countDown()
                }

                override fun onServiceDisconnected(name: ComponentName) {
                    if (connection !== this) return
                    service = null // Shizuku or its service died; the next command binds again
                }
            }
            val newArgs = Shizuku.UserServiceArgs(ComponentName(context.applicationContext.packageName, ElevatedService::class.java.name))
                .daemon(false)
                .processNameSuffix("elevated")
                .tag("tattle-elevated")
                .version(SERVICE_VERSION)
            connection = newConnection
            args = newArgs
            Shizuku.bindUserService(newArgs, newConnection)
            if (!latch.await(waitMs, TimeUnit.MILLISECONDS)) {
                dropLocked()
                throw IllegalStateException("the Shizuku service did not connect within $waitMs ms")
            }
            return service ?: run { dropLocked(); throw IllegalStateException("Shizuku returned a service binder that is not alive") }
        }
    }

    /** Forgets the connection and asks Shizuku to stop the service process. Errors are ignored: it may be gone already. */
    fun drop() = synchronized(lock) { dropLocked() }

    private fun dropLocked() {
        val a = args
        val c = connection
        service = null
        args = null
        connection = null
        if (a != null && c != null) {
            try {
                Shizuku.unbindUserService(a, c, true)
            } catch (_: Throwable) {
            }
        }
    }
}

/** Closes the Shizuku service connection and ends the service process. Safe to call when nothing is open. */
fun releaseShizukuService() {
    // unbindUserService is a binder call into the Shizuku server, so it is kept off the caller's thread.
    Thread { ShizukuConnection.drop() }.apply { isDaemon = true }.start()
}

/** Runs [command] in the Shizuku user service. Off the main thread only (runElevated checks). */
internal fun runViaShizuku(context: Context, command: String, timeoutMs: Long): ElevatedResult {
    val state = shizukuState(context)
    shizukuBlocker(state)?.let { return ElevatedResult.failed(it) }
    var lastError: Throwable? = null
    // One retry: the first attempt may find a connection whose binder died since the last command.
    // Only a connection failure is retried; any other error is about the command, and running it again would not help.
    for (attempt in 0 until 2) {
        try {
            val service = ShizukuConnection.connect(context, 5000)
            return decodeServiceResult(service.run(command, timeoutMs))
        } catch (t: Throwable) {
            lastError = t
            if (t !is android.os.RemoteException && t !is IllegalStateException) break
            ShizukuConnection.drop()
        }
    }
    val e = lastError
    return ElevatedResult.failed(
        if (e is android.os.DeadObjectException || e is android.os.RemoteException) "the Shizuku service died: $e" else "Shizuku failed: $e",
    )
}
