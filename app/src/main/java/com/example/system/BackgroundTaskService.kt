package com.example.system

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service keeping Z.I.O multi-step background tasks (macros, document analysis,
 * notification digests, routines, webhooks) alive when Live Voice ends or the screen locks.
 */
class BackgroundTaskService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
        observeTaskLifecycle()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val activeTitle = intent?.getStringExtra(EXTRA_TASK_TITLE)?.takeIf { it.isNotBlank() }
            ?: "Running Z.I.O background task"
        val notification = buildOngoingNotification(this, activeTitle)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    ONGOING_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(ONGOING_NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // Foreground restrictions in headless tests / background limits
        }
        return START_NOT_STICKY
    }

    private fun observeTaskLifecycle() {
        serviceScope.launch {
            BackgroundTaskOrchestrator.tasks.collectLatest { tasks ->
                val active = tasks.filter { !it.isTerminal }
                if (active.isEmpty()) {
                    try {
                        ServiceCompat.stopForeground(this@BackgroundTaskService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    } catch (_: Exception) {
                    }
                    stopSelf()
                } else {
                    val top = active.first()
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(
                        ONGOING_NOTIFICATION_ID,
                        buildOngoingNotification(
                            this@BackgroundTaskService,
                            "${top.title} (${top.completedSteps}/${top.totalSteps}) · ${top.currentStepLabel}",
                        ),
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL_ONGOING_ID = "zio_background_tasks"
        private const val CHANNEL_ALERTS_ID = "zio_background_tasks_alerts"
        private const val ONGOING_NOTIFICATION_ID = 4109
        private const val EXTRA_TASK_TITLE = "extra_task_title"

        fun startOrUpdate(context: Context, taskTitle: String) {
            try {
                ensureChannels(context)
                val intent = Intent(context, BackgroundTaskService::class.java).apply {
                    putExtra(EXTRA_TASK_TITLE, taskTitle)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
                // Non-fatal in test/restricted environments; orchestrator coroutine still runs.
            }
        }

        fun postCompletionAlert(context: Context, record: BackgroundTaskRecord) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) return
                }
                ensureChannels(context)
                val launchIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pi = PendingIntent.getActivity(
                    context,
                    record.id.hashCode(),
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val title = if (record.status == BackgroundTaskStatus.COMPLETED) {
                    "Z.I.O Task Finished: ${record.title}"
                } else {
                    "Z.I.O Task Update: ${record.title}"
                }
                val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS_ID)
                    .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
                    .setContentTitle(title)
                    .setContentText(record.resultSummary.ifBlank { record.currentStepLabel })
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build()
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(record.id.hashCode(), notification)
            } catch (_: Exception) {
            }
        }

        private fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (nm.getNotificationChannel(CHANNEL_ONGOING_ID) == null) {
                    nm.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ONGOING_ID,
                            "Z.I.O Background Activity",
                            NotificationManager.IMPORTANCE_LOW,
                        ),
                    )
                }
                if (nm.getNotificationChannel(CHANNEL_ALERTS_ID) == null) {
                    nm.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ALERTS_ID,
                            "Z.I.O Task Completions",
                            NotificationManager.IMPORTANCE_DEFAULT,
                        ),
                    )
                }
            }
        }

        private fun buildOngoingNotification(context: Context, subtitle: String) =
            NotificationCompat.Builder(context, CHANNEL_ONGOING_ID)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("Z.I.O Activity Manager")
                .setContentText(subtitle)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
    }
}
