package com.example.live

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R

data class BubblePublishResult(
    val published: Boolean,
    val message: String,
)

/**
 * Coordinates native Android 11+ Floating App Bubbles (`NotificationCompat.BubbleMetadata`
 * + long-lived `ShortcutInfoCompat`) backed by `ZioBubbleActivity` with graceful fallback
 * when notification permission or system bubble settings are unavailable.
 */
object ZioBubbleHelper {

    const val BUBBLE_CHANNEL_ID = "zio_floating_bubble_channel"
    const val BUBBLE_SHORTCUT_ID = "zio_bubble_shortcut"
    const val BUBBLE_NOTIF_ID = 7420
    const val EXTRA_FROM_BUBBLE = "extra_from_bubble"

    fun isBubbleSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    fun buildBubbleLaunchIntent(context: Context): Intent {
        return Intent(context, ZioBubbleActivity::class.java).apply {
            action = Intent.ACTION_VIEW
        }
    }

    @SuppressLint("MissingPermission")
    fun dockAsFloatingBubble(context: Context): BubblePublishResult {
        if (!isBubbleSupported()) {
            return BubblePublishResult(
                published = false,
                message = "Native Floating Bubbles require Android 11 or newer. Opening compact overlay instead.",
            )
        }
        val hasNotifPerm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        if (!hasNotifPerm) {
            return BubblePublishResult(
                published = false,
                message = "Grant Notification permission first so Z.I.O can dock a system bubble.",
            )
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return BubblePublishResult(false, "Notification service unavailable.")
        ensureBubbleChannel(nm)

        val icon = IconCompat.createWithResource(context, R.mipmap.ic_launcher)
        val person = Person.Builder()
            .setName("Z.I.O")
            .setIcon(icon)
            .setImportant(true)
            .build()

        val bubbleIntent = buildBubbleLaunchIntent(context)
        val shortcut = ShortcutInfoCompat.Builder(context, BUBBLE_SHORTCUT_ID)
            .setShortLabel("Z.I.O Bubble")
            .setLongLabel("Z.I.O Floating Assistant")
            .setIcon(icon)
            .setLongLived(true)
            .setPerson(person)
            .setIntent(bubbleIntent)
            .build()
        try {
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
        } catch (_: Exception) {
        }

        val bubblePendingIntent = PendingIntent.getActivity(
            context,
            BUBBLE_NOTIF_ID,
            bubbleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

        val bubbleMeta = NotificationCompat.BubbleMetadata.Builder(bubblePendingIntent, icon)
            .setDesiredHeight(520)
            .setAutoExpandBubble(true)
            .setSuppressNotification(false)
            .build()

        val contentIntent = PendingIntent.getActivity(
            context,
            BUBBLE_NOTIF_ID + 1,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_FROM_BUBBLE, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notif = NotificationCompat.Builder(context, BUBBLE_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Z.I.O Floating HUD")
            .setContentText("Tap to expand compact Z.I.O voice & chat bubble.")
            .setShortcutId(BUBBLE_SHORTCUT_ID)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setStyle(
                NotificationCompat.MessagingStyle(person)
                    .setConversationTitle("Z.I.O Quick Bubble")
                    .addMessage("Ready at your service.", System.currentTimeMillis(), person),
            )
            .setBubbleMetadata(bubbleMeta)
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .build()

        return try {
            nm.notify(BUBBLE_NOTIF_ID, notif)
            BubblePublishResult(
                published = true,
                message = "Z.I.O docked as a floating bubble. Tap the edge bubble anytime.",
            )
        } catch (e: Exception) {
            BubblePublishResult(
                published = false,
                message = "Could not dock floating bubble: ${e.message ?: "permission denied"}",
            )
        }
    }

    private fun ensureBubbleChannel(nm: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val existing = nm.getNotificationChannel(BUBBLE_CHANNEL_ID)
            if (existing == null) {
                val ch = NotificationChannel(
                    BUBBLE_CHANNEL_ID,
                    "Z.I.O Floating Bubbles",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Interactive floating Z.I.O assistant bubbles."
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setAllowBubbles(true)
                    }
                }
                nm.createNotificationChannel(ch)
            }
        }
    }
}
