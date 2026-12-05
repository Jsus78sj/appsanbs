package com.repostzap.feature.cleaner.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.repostzap.core.model.CleanerPhase
import com.repostzap.core.model.CleanerProgress
import com.repostzap.feature.cleaner.R
import com.repostzap.feature.cleaner.coordinator.CleanerRunCoordinator
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@AndroidEntryPoint
class CleanerForegroundService : Service() {

    @Inject
    lateinit var coordinator: CleanerRunCoordinator

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val isDemo = intent.getBooleanExtra(EXTRA_DEMO_MODE, true)
                promoteToForeground(coordinator.progress.value)
                observeAndUpdateNotifications()
                coordinator.startRun(
                    scope = serviceScope,
                    isDemoMode = isDemo,
                    onRunTerminated = {
                        stopForeground(STOP_FOREGROUND_DETACH)
                        stopSelf()
                    },
                )
            }
            ACTION_PAUSE -> coordinator.pause()
            ACTION_RESUME -> coordinator.resume()
            ACTION_STOP -> {
                coordinator.stopRun()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observeAndUpdateNotifications() {
        serviceScope.launch {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            coordinator.progress.collect { progress ->
                if (progress.phase != CleanerPhase.IDLE) {
                    manager.notify(NOTIFICATION_ID, buildNotification(progress))
                }
            }
        }
    }

    private fun promoteToForeground(progress: CleanerProgress) {
        val notification = buildNotification(progress)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun buildNotification(progress: CleanerProgress): Notification {
        val title = when (progress.phase) {
            CleanerPhase.PAUSED -> getString(R.string.cleaner_notif_title_paused)
            CleanerPhase.COOLING_DOWN, CleanerPhase.ERROR -> getString(R.string.cleaner_notif_title_safety)
            else -> getString(R.string.cleaner_notif_title_running)
        }
        val body = getString(R.string.cleaner_notif_body_progress, progress.removedCount, progress.totalPlanned)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_delete)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(progress.phase == CleanerPhase.RUNNING || progress.phase == CleanerPhase.PAUSED)
            .setOnlyAlertOnce(true)
            .setProgress(progress.totalPlanned.coerceAtLeast(1), progress.removedCount, progress.totalPlanned == 0)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.cleaner_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = getString(R.string.cleaner_channel_desc) }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "repostzap_cleaner_progress"
        const val NOTIFICATION_ID = 4201
        const val ACTION_START = "com.repostzap.cleaner.ACTION_START"
        const val ACTION_PAUSE = "com.repostzap.cleaner.ACTION_PAUSE"
        const val ACTION_RESUME = "com.repostzap.cleaner.ACTION_RESUME"
        const val ACTION_STOP = "com.repostzap.cleaner.ACTION_STOP"
        const val EXTRA_DEMO_MODE = "extra_demo_mode"

        fun start(context: Context, isDemoMode: Boolean) {
            val intent = Intent(context, CleanerForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_DEMO_MODE, isDemoMode)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, CleanerForegroundService::class.java).apply { action = ACTION_STOP }
            context.startService(intent)
        }
    }
}
