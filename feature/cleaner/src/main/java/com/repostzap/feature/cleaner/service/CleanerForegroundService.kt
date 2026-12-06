package com.repostzap.feature.cleaner.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@AndroidEntryPoint
class CleanerForegroundService : Service() {

    @Inject
    lateinit var coordinator: CleanerRunCoordinator

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var notificationJob: Job? = null

    @Volatile
    private var stoppedByUser = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val isDemo = intent.getBooleanExtra(EXTRA_DEMO_MODE, true)
                stoppedByUser = false
                promoteToForeground(coordinator.progress.value)
                notificationJob?.cancel()
                notificationJob = observeAndUpdateNotifications()
                coordinator.startRun(
                    scope = serviceScope,
                    isDemoMode = isDemo,
                    onRunTerminated = { finishWithFinalNotification() },
                )
            }
            ACTION_PAUSE -> {
                coordinator.pause()
                if (!isCoordinatorActive()) stopSelf()
            }
            ACTION_RESUME -> {
                coordinator.resume()
                if (!isCoordinatorActive()) stopSelf()
            }
            ACTION_STOP -> {
                stoppedByUser = true
                notificationJob?.cancel()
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

    /**
     * Android 15 caps dataSync foreground services at ~6 hours per 24h; when the limit is reached
     * the system calls this and the app crashes unless the service stops itself. End the run the
     * same way a user stop would, leave a final notification, and get off the foreground.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        notificationJob?.cancel()
        coordinator.stopRun()
        stopForeground(STOP_FOREGROUND_DETACH)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildTimeoutNotification())
        stopSelf()
    }

    private fun buildTimeoutNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_delete)
            .setContentTitle(getString(R.string.cleaner_notif_title_timeout))
            .setContentText(getString(R.string.cleaner_notif_body_timeout))
            .setOngoing(false)
            .setAutoCancel(true)
            .build()

    private fun isCoordinatorActive(): Boolean {
        val phase = coordinator.progress.value.phase
        return phase == CleanerPhase.INITIALIZING ||
            phase == CleanerPhase.RUNNING ||
            phase == CleanerPhase.PAUSED
    }

    /**
     * Ends the foreground state without leaving a stuck notification. The observer is cancelled
     * first, because it may still be delivering an older RUNNING state that would be posted after
     * ours. The notification is detached before the final one is posted, so the non-ongoing
     * final state is not overridden by the foreground-service "ongoing" flag.
     */
    private fun finishWithFinalNotification() {
        notificationJob?.cancel()
        val progress = coordinator.progress.value
        val showFinal = !stoppedByUser &&
            progress.phase != CleanerPhase.IDLE &&
            progress.phase != CleanerPhase.INITIALIZING
        if (showFinal) {
            stopForeground(STOP_FOREGROUND_DETACH)
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildNotification(progress))
        } else {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    private fun observeAndUpdateNotifications(): Job =
        serviceScope.launch {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            coordinator.progress.collect { progress ->
                if (progress.phase != CleanerPhase.IDLE) {
                    manager.notify(NOTIFICATION_ID, buildNotification(progress))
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
        val isActive = progress.phase == CleanerPhase.RUNNING ||
            progress.phase == CleanerPhase.PAUSED ||
            progress.phase == CleanerPhase.INITIALIZING
        val title = when (progress.phase) {
            CleanerPhase.PAUSED -> getString(R.string.cleaner_notif_title_paused)
            CleanerPhase.COOLING_DOWN, CleanerPhase.ERROR -> getString(R.string.cleaner_notif_title_safety)
            CleanerPhase.COMPLETED -> getString(R.string.cleaner_notif_title_done)
            else -> getString(R.string.cleaner_notif_title_running)
        }
        val body = getString(
            if (isActive) R.string.cleaner_notif_body_progress else R.string.cleaner_notif_body_final,
            progress.removedCount,
            progress.totalPlanned,
        )
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_delete)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(isActive)
            .setOnlyAlertOnce(true)

        buildContentIntent(progress.isDemo)?.let { builder.setContentIntent(it) }

        if (isActive) {
            builder.setProgress(progress.totalPlanned.coerceAtLeast(1), progress.removedCount, progress.totalPlanned == 0)
            when (progress.phase) {
                CleanerPhase.RUNNING -> {
                    builder.addAction(
                        android.R.drawable.ic_media_pause,
                        getString(R.string.cleaner_notif_action_pause),
                        serviceActionPendingIntent(ACTION_PAUSE, REQUEST_CODE_PAUSE),
                    )
                    builder.addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        getString(R.string.cleaner_notif_action_stop),
                        serviceActionPendingIntent(ACTION_STOP, REQUEST_CODE_STOP),
                    )
                }
                CleanerPhase.PAUSED -> {
                    builder.addAction(
                        android.R.drawable.ic_media_play,
                        getString(R.string.cleaner_notif_action_resume),
                        serviceActionPendingIntent(ACTION_RESUME, REQUEST_CODE_RESUME),
                    )
                    builder.addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        getString(R.string.cleaner_notif_action_stop),
                        serviceActionPendingIntent(ACTION_STOP, REQUEST_CODE_STOP),
                    )
                }
                CleanerPhase.INITIALIZING -> {
                    builder.addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        getString(R.string.cleaner_notif_action_stop),
                        serviceActionPendingIntent(ACTION_STOP, REQUEST_CODE_STOP),
                    )
                }
                else -> Unit
            }
        } else {
            // Final state: no progress bar, no control buttons, and the user can swipe it away.
            builder.setProgress(0, 0, false).setAutoCancel(true)
        }
        return builder.build()
    }

    private fun buildContentIntent(isDemoMode: Boolean): PendingIntent? {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        launchIntent.putExtra(EXTRA_OPEN_CLEANER, true)
        launchIntent.putExtra(EXTRA_DEMO_MODE, isDemoMode)
        return PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_APP,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, CleanerForegroundService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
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
        const val EXTRA_OPEN_CLEANER = "extra_open_cleaner"

        private const val REQUEST_CODE_OPEN_APP = 4200
        private const val REQUEST_CODE_PAUSE = 4202
        private const val REQUEST_CODE_RESUME = 4203
        private const val REQUEST_CODE_STOP = 4204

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
