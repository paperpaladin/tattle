// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The process-wide home of the rolling window and of the sampling service's lifecycle. Anything that
 * wants samples (the monitor screen, later a widget or an overlay) calls [acquire] and later
 * [release]; the service runs while at least one holder is left.
 */
internal object MonitorState {
    /** Ten seconds more than the longest window the screen offers. */
    const val CAPACITY = 300

    private val lock = Any()
    private val ring = RingBuffer<Sample>(CAPACITY)
    private var holders = 0

    private val sampleFlow = MutableStateFlow<List<Sample>>(emptyList())
    private val runningFlow = MutableStateFlow(false)
    private val refusalFlow = MutableStateFlow<String?>(null)
    private val stoppedFlow = MutableStateFlow(false)

    /** The window, oldest first. A new list on every sample. */
    val samples: StateFlow<List<Sample>> = sampleFlow.asStateFlow()

    /** True while the foreground service is sampling. */
    val running: StateFlow<Boolean> = runningFlow.asStateFlow()

    /** The exception text when Android refused to start the foreground service. The holder must then sample for itself. */
    val refusal: StateFlow<String?> = refusalFlow.asStateFlow()

    /** True after the user pressed Stop in the notification while a holder was still waiting. */
    val stoppedByUser: StateFlow<Boolean> = stoppedFlow.asStateFlow()

    fun push(sample: Sample) {
        synchronized(lock) {
            ring.append(sample)
            sampleFlow.value = ring.snapshot()
        }
    }

    fun acquire(context: Context) {
        val first = synchronized(lock) { holders++ == 0 }
        if (first) {
            synchronized(lock) { ring.clear(); sampleFlow.value = emptyList() }
            start(context)
        }
    }

    fun release(context: Context) {
        val last = synchronized(lock) {
            if (holders > 0) holders--
            holders == 0
        }
        if (last) {
            runCatching { context.applicationContext.stopService(Intent(context.applicationContext, MonitorService::class.java)) }
            refusalFlow.value = null
            stoppedFlow.value = false
        }
    }

    /** Starts the service again after the user stopped it from the notification. */
    fun restart(context: Context) = start(context)

    internal fun setRunning(value: Boolean) { runningFlow.value = value }

    internal fun markStopped() { stoppedFlow.value = true }

    /** Recorded by the service when it cannot go foreground, and by [start] when the start itself fails. */
    internal fun refuse(e: Exception) { refusalFlow.value = "${e.javaClass.simpleName}: ${e.message}" }

    private fun start(context: Context) {
        refusalFlow.value = null
        stoppedFlow.value = false
        val app = context.applicationContext
        try {
            app.startForegroundService(Intent(app, MonitorService::class.java))
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException on Android 12 and later, IllegalStateException before.
            refuse(e)
        }
    }
}
