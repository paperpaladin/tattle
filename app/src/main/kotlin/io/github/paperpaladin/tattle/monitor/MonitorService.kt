// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.paperpaladin.tattle.monitor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import io.github.paperpaladin.tattle.MainActivity
import io.github.paperpaladin.tattle.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Samples once a second and pushes into [MonitorState]. [MonitorState.acquire] starts it and
 * [MonitorState.release] stops it, so it runs only while something is showing the samples. The
 * ongoing notification names what is sampled and has a Stop action.
 */
class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            MonitorState.markStopped()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            goForeground()
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException on Android 12 and later. The screen samples for itself.
            MonitorState.refuse(e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (job == null) {
            job = scope.launch {
                val sampler = Sampler(this@MonitorService)
                MonitorState.setRunning(true)
                while (isActive) {
                    try {
                        MonitorState.push(sampler.sample())
                    } catch (e: Exception) {
                        // Sampler wraps every read, so this is a bug; skip the tick rather than kill the service.
                    }
                    delay(INTERVAL_MILLIS)
                }
            }
        }
        // Not sticky: if the system kills it, nothing is showing the samples any more.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        MonitorState.setRunning(false)
        super.onDestroy()
    }

    private fun goForeground() {
        val notification = notification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            // 26 to 33: no type argument. From 29 the manifest's type applies, and it is not enforced before 34.
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.monitor_channel_name), NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, MonitorService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
            .setContentTitle(getString(R.string.monitor_notification_title))
            .setContentText(getString(R.string.monitor_notification_text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    getString(R.string.monitor_notification_stop), stop,
                ).build(),
            )
            .build()
    }

    private companion object {
        const val CHANNEL_ID = "monitor"
        const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "io.github.paperpaladin.tattle.monitor.STOP"
        const val INTERVAL_MILLIS = 1000L
    }
}
