package com.example.system

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

enum class LiveUpdateChannelMode {
    PROMOTED_PROGRESS_STYLE,
    STANDARD_ONGOING_PROGRESS,
    PERMISSION_UNAVAILABLE,
}

data class LiveUpdateSpec(
    val key: String,
    val notificationId: Int,
    val title: String,
    val stepText: String,
    val completedUnits: Int,
    val totalUnits: Int,
    val chipShortText: String = "",
    val paused: Boolean = false,
    val categoryTag: String = "ZIO",
    val canPauseResume: Boolean = true,
) {
    val progressPercent: Int
        get() = if (totalUnits <= 0) 0 else ((completedUnits.toFloat() / totalUnits.toFloat()) * 100f).toInt().coerceIn(0, 100)
}

/**
 * Coordinates Android 16/17 Live Update Status-Bar Chips (`Notification.ProgressStyle`
 * with `setRequestPromotedOngoing(true)` on API 36+) and falls back cleanly on Android 13-15
 * (and older APIs) to standard ongoing progress notifications with step text and Pause/Cancel controls.
 */
object LiveUpdateNotificationManager {

    const val CHANNEL_ID = "zio_live_updates_channel"
    const val ACTION_PAUSE_TASK = "com.example.liveupdate.ACTION_PAUSE"
    const val ACTION_RESUME_TASK = "com.example.liveupdate.ACTION_RESUME"
    const val ACTION_CANCEL_TASK = "com.example.liveupdate.ACTION_CANCEL"
    const val EXTRA_TASK_KEY = "extra_live_update_task_key"
    const val EXTRA_NOTIFICATION_ID = "extra_live_update_notif_id"

    private const val FOCUS_GUARD_NOTIF_ID = 7401
    private const val MACRO_NOTIF_ID = 7402

    fun resolveDeliveryMode(context: Context): LiveUpdateChannelMode {
        val sdk = Build.VERSION.SDK_INT
        return resolveDeliveryModeForSdk(
            sdkInt = sdk,
            hasPostNotifications = hasPostNotificationPermission(context),
            canPostPromoted = canPostPromotedNotifications(context),
        )
    }

    internal fun resolveDeliveryModeForSdk(
        sdkInt: Int,
        hasPostNotifications: Boolean,
        canPostPromoted: Boolean,
    ): LiveUpdateChannelMode {
        if (!hasPostNotifications) return LiveUpdateChannelMode.PERMISSION_UNAVAILABLE
        return if (sdkInt >= 36 && canPostPromoted) {
            LiveUpdateChannelMode.PROMOTED_PROGRESS_STYLE
        } else {
            LiveUpdateChannelMode.STANDARD_ONGOING_PROGRESS
        }
    }

    fun hasPostNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun canPostPromotedNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return false
            val method = nm.javaClass.getMethod("canPostPromotedNotifications")
            (method.invoke(nm) as? Boolean) ?: true
        } catch (_: Exception) {
            // If system allows manifest-declared POST_PROMOTED_NOTIFICATIONS without runtime gate, allow attempt.
            ContextCompat.checkSelfPermission(
                context,
                "android.permission.POST_PROMOTED_NOTIFICATIONS",
            ) == PackageManager.PERMISSION_GRANTED || true
        }
    }

    fun publishBackgroundTask(context: Context, task: BackgroundTaskRecord) {
        val notifId = 7500 + (task.id.hashCode() and 0x03FF)
        if (task.isTerminal || task.isDismissed) {
            dismiss(context, notifId)
            return
        }
        val spec = LiveUpdateSpec(
            key = task.id,
            notificationId = notifId,
            title = task.title,
            stepText = task.currentStepLabel,
            completedUnits = task.completedSteps,
            totalUnits = task.totalSteps,
            chipShortText = "${task.completedSteps}/${task.totalSteps}",
            paused = task.status == BackgroundTaskStatus.PAUSED,
            categoryTag = task.kind.badgeLabel,
            canPauseResume = true,
        )
        publish(context, spec)
    }

    fun publishFocusGuard(context: Context, state: FocusGuardState) {
        if (!state.active) {
            dismiss(context, FOCUS_GUARD_NOTIF_ID)
            return
        }
        val totalSecs = (state.totalMinutes * 60).coerceAtLeast(1)
        val elapsedSecs = (totalSecs - state.remainingSeconds).coerceIn(0, totalSecs)
        val formatted = FocusGuardEngine.formatRemaining(state.remainingSeconds)
        val spec = LiveUpdateSpec(
            key = "focus_guard_active",
            notificationId = FOCUS_GUARD_NOTIF_ID,
            title = "${state.sessionLabel} · $formatted",
            stepText = if (state.blockedLaunchCount > 0) {
                "${state.blockedLaunchCount} distraction(s) shielded"
            } else {
                "Focus Shield active"
            },
            completedUnits = elapsedSecs,
            totalUnits = totalSecs,
            chipShortText = formatted,
            paused = state.isOnTemporaryBreak,
            categoryTag = "FOCUS",
            canPauseResume = false,
        )
        publish(context, spec)
    }

    fun publishMacroProgress(
        context: Context,
        title: String,
        stepLabel: String,
        stepIndex: Int,
        totalSteps: Int,
        active: Boolean,
    ) {
        if (!active) {
            dismiss(context, MACRO_NOTIF_ID)
            return
        }
        val spec = LiveUpdateSpec(
            key = "active_macro",
            notificationId = MACRO_NOTIF_ID,
            title = title,
            stepText = stepLabel,
            completedUnits = stepIndex,
            totalUnits = totalSteps.coerceAtLeast(1),
            chipShortText = "STEP $stepIndex/$totalSteps",
            paused = false,
            categoryTag = "MACRO",
            canPauseResume = false,
        )
        publish(context, spec)
    }

    @SuppressLint("MissingPermission")
    fun publish(context: Context, spec: LiveUpdateSpec) {
        val mode = resolveDeliveryMode(context)
        if (mode == LiveUpdateChannelMode.PERMISSION_UNAVAILABLE) return

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        ensureChannel(nm)

        val notification = if (Build.VERSION.SDK_INT >= 36 && mode == LiveUpdateChannelMode.PROMOTED_PROGRESS_STYLE) {
            buildApi36PromotedNotification(context, spec)
        } else {
            buildLegacyProgressNotification(context, spec)
        }
        try {
            nm.notify(spec.notificationId, notification)
        } catch (_: Exception) {
            // Safe fallback if notification posting is restricted in unit tests or locked profiles.
        }
    }

    fun dismiss(context: Context, notificationId: Int) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.cancel(notificationId)
        } catch (_: Exception) {
        }
    }

    private fun ensureChannel(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val existing = nm.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Z.I.O Live Status Updates",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Ongoing progress chips for background tasks, Focus Guard timers, and screen macros."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    @RequiresApi(36)
    private fun buildApi36PromotedNotification(context: Context, spec: LiveUpdateSpec): Notification {
        val segmentCount = spec.totalUnits.coerceIn(1, 5)
        val segLength = (100 / segmentCount).coerceAtLeast(10)
        val segments = (0 until segmentCount).map { idx ->
            val segColor = if (idx < ((spec.progressPercent * segmentCount) / 100).coerceAtLeast(if (spec.completedUnits > 0) 1 else 0)) {
                Color.parseColor("#FFB300")
            } else {
                Color.parseColor("#3A3A44")
            }
            Notification.ProgressStyle.Segment(segLength).setColor(segColor)
        }
        val points = listOf(
            Notification.ProgressStyle.Point(spec.progressPercent.coerceIn(0, 100))
                .setColor(Color.parseColor("#FFCA28")),
        )
        val progressStyle = Notification.ProgressStyle()
            .setStyledByProgress(true)
            .setProgress(spec.progressPercent)
            .setProgressSegments(segments)
            .setProgressPoints(points)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(spec.title)
            .setContentText(spec.stepText)
            .setSubText(spec.chipShortText.ifBlank { spec.categoryTag })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setColor(Color.parseColor("#FFB300"))
            .setContentIntent(buildOpenAppIntent(context, spec.notificationId))
            .setRequestPromotedOngoing(true)
            .setStyle(progressStyle)

        if (spec.canPauseResume) {
            val action = if (spec.paused) ACTION_RESUME_TASK else ACTION_PAUSE_TASK
            val label = if (spec.paused) "Resume" else "Pause"
            builder.addAction(
                Notification.Action.Builder(
                    null,
                    label,
                    buildBroadcastActionIntent(context, action, spec),
                ).build(),
            )
        }
        builder.addAction(
            Notification.Action.Builder(
                null,
                "Cancel",
                buildBroadcastActionIntent(context, ACTION_CANCEL_TASK, spec),
            ).build(),
        )
        return builder.build()
    }

    private fun buildLegacyProgressNotification(context: Context, spec: LiveUpdateSpec): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(spec.title)
            .setContentText(spec.stepText)
            .setSubText(spec.categoryTag)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, spec.progressPercent, spec.totalUnits <= 0)
            .setContentIntent(buildOpenAppIntent(context, spec.notificationId))

        if (spec.canPauseResume) {
            val action = if (spec.paused) ACTION_RESUME_TASK else ACTION_PAUSE_TASK
            val label = if (spec.paused) "Resume" else "Pause"
            builder.addAction(
                Notification.Action.Builder(
                    null,
                    label,
                    buildBroadcastActionIntent(context, action, spec),
                ).build(),
            )
        }
        builder.addAction(
            Notification.Action.Builder(
                null,
                "Cancel",
                buildBroadcastActionIntent(context, ACTION_CANCEL_TASK, spec),
            ).build(),
        )
        return builder.build()
    }

    private fun buildOpenAppIntent(context: Context, reqCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildBroadcastActionIntent(
        context: Context,
        action: String,
        spec: LiveUpdateSpec,
    ): PendingIntent {
        val intent = Intent(context, LiveUpdateActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_TASK_KEY, spec.key)
            putExtra(EXTRA_NOTIFICATION_ID, spec.notificationId)
        }
        return PendingIntent.getBroadcast(
            context,
            (action.hashCode() * 31 + spec.notificationId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

class LiveUpdateActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(LiveUpdateNotificationManager.EXTRA_TASK_KEY).orEmpty()
        val notifId = intent.getIntExtra(LiveUpdateNotificationManager.EXTRA_NOTIFICATION_ID, -1)
        when (intent.action) {
            LiveUpdateNotificationManager.ACTION_PAUSE_TASK -> {
                if (key.isNotBlank()) BackgroundTaskOrchestrator.pauseTask(key)
            }
            LiveUpdateNotificationManager.ACTION_RESUME_TASK -> {
                if (key.isNotBlank()) BackgroundTaskOrchestrator.resumeTask(key)
            }
            LiveUpdateNotificationManager.ACTION_CANCEL_TASK -> {
                when (key) {
                    "focus_guard_active" -> FocusGuardEngine.stopSession(context)
                    else -> if (key.isNotBlank()) BackgroundTaskOrchestrator.cancelTask(key)
                }
                if (notifId > 0) LiveUpdateNotificationManager.dismiss(context, notifId)
            }
        }
    }
}
