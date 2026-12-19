package com.example.system

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CapturedNotification(
    val key: String,
    val appLabel: String,
    val title: String,
    val body: String,
    val timestampMillis: Long,
    val category: String = "",
    val isHighPriority: Boolean = false,
)

data class NotificationDigestSummary(
    val urgent: List<CapturedNotification>,
    val silenced: List<CapturedNotification>,
    val spokenText: String,
)

/**
 * Classifies notifications as urgent vs non-urgent based on the user's current busy context,
 * built-in critical keywords, Android notification category/priority, and optional custom keywords.
 */
object NotificationContextFilter {
    private val DEFAULT_URGENT_KEYWORDS = listOf(
        "urgent", "emergency", "asap", "immediately", "critical",
        "security", "failed unlock", "intrusion", "fraud", "alert",
        "otp", "verification code", "2fa", "passcode", "one-time",
        "incoming call", "missed call", "hospital", "doctor", "sos",
    )

    private val URGENT_CATEGORIES = setOf(
        Notification.CATEGORY_CALL,
        Notification.CATEGORY_ALARM,
        Notification.CATEGORY_ERROR,
        Notification.CATEGORY_SYSTEM,
    )

    fun isUrgent(
        notification: CapturedNotification,
        customUrgentKeywords: String = "",
    ): Boolean {
        if (notification.isHighPriority) return true
        if (notification.category in URGENT_CATEGORIES) return true
        val haystack = "${notification.appLabel} ${notification.title} ${notification.body}".lowercase()
        if (DEFAULT_URGENT_KEYWORDS.any { haystack.contains(it) }) return true
        val customTerms = customUrgentKeywords
            .split(',', ';')
            .map { it.trim().lowercase() }
            .filter { it.length >= 2 }
        return customTerms.any { haystack.contains(it) }
    }

    fun summarize(
        notifications: List<CapturedNotification>,
        busyModeEnabled: Boolean,
        busyContext: String,
        customUrgentKeywords: String = "",
    ): NotificationDigestSummary {
        if (notifications.isEmpty()) {
            val base = if (busyModeEnabled && busyContext.isNotBlank()) {
                "Focus mode is active for $busyContext. Zero alerts captured."
            } else {
                "You are all caught up. No new unread notifications captured."
            }
            return NotificationDigestSummary(emptyList(), emptyList(), base)
        }

        if (!busyModeEnabled) {
            val top = notifications.take(4).joinToString(" ") { formatOne(it) }
            val text = "You have ${notifications.size} captured alerts. $top"
            return NotificationDigestSummary(
                urgent = notifications,
                silenced = emptyList(),
                spokenText = text,
            )
        }

        val urgent = mutableListOf<CapturedNotification>()
        val silenced = mutableListOf<CapturedNotification>()
        notifications.forEach { n ->
            if (isUrgent(n, customUrgentKeywords)) urgent.add(n) else silenced.add(n)
        }

        val contextLabel = busyContext.trim().ifEmpty { "busy focus" }
        val text = if (urgent.isEmpty()) {
            "While you are $contextLabel, all ${silenced.size} non-urgent alerts are silenced. No urgent alerts detected."
        } else {
            val urgentTop = urgent.take(3).joinToString(" ") { formatOne(it) }
            val silencedClause = if (silenced.isNotEmpty()) {
                " ${silenced.size} non-urgent alert${if (silenced.size == 1) " is" else "s are"} silenced."
            } else {
                ""
            }
            "While you are $contextLabel, ${urgent.size} urgent alert${if (urgent.size == 1) " needs" else "s need"} attention. $urgentTop$silencedClause"
        }
        return NotificationDigestSummary(urgent = urgent, silenced = silenced, spokenText = text)
    }

    private fun formatOne(n: CapturedNotification): String {
        val preview = if (n.body.isNotBlank()) "${n.title}: ${n.body}." else "${n.title}."
        return "From ${n.appLabel}, $preview"
    }
}

object NotificationFeedStore {
    private const val MAX_ITEMS = 15
    private val _items = MutableStateFlow<List<CapturedNotification>>(emptyList())
    val items: StateFlow<List<CapturedNotification>> = _items.asStateFlow()

    fun isListenerEnabled(context: Context): Boolean {
        return try {
            NotificationManagerCompat.getEnabledListenerPackages(context.applicationContext)
                .contains(context.packageName)
        } catch (_: Exception) {
            false
        }
    }

    fun buildListenerSettingsIntent(): Intent {
        return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun addOrUpdate(entry: CapturedNotification) {
        val current = _items.value.filterNot { it.key == entry.key }
        _items.value = (listOf(entry) + current).take(MAX_ITEMS)
    }

    fun removeByKey(key: String) {
        _items.value = _items.value.filterNot { it.key == key }
    }

    fun clear() {
        _items.value = emptyList()
    }
}

/**
 * Captures incoming non-ongoing notifications (only when user manually grants Android Notification Access)
 * so J.A.R.V.I.S can read and summarize unread alerts hands-free.
 */
class JarvisNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val item = sbn ?: return
        if (item.packageName == packageName) return
        val notif = item.notification ?: return
        if ((notif.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        val appLabel = try {
            val appInfo = packageManager.getApplicationInfo(item.packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            item.packageName.substringAfterLast('.')
        }

        val isHigh = notif.category == Notification.CATEGORY_CALL ||
            notif.category == Notification.CATEGORY_ALARM ||
            (notif.flags and Notification.FLAG_INSISTENT) != 0

        NotificationFeedStore.addOrUpdate(
            CapturedNotification(
                key = item.key,
                appLabel = appLabel,
                title = title.ifEmpty { appLabel },
                body = text.take(160),
                timestampMillis = item.postTime,
                category = notif.category.orEmpty(),
                isHighPriority = isHigh,
            ),
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        NotificationFeedStore.removeByKey(key)
    }
}
