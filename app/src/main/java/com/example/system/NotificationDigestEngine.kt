package com.example.system

import android.content.Context
import com.example.voice.OnDeviceAiProvider
import kotlinx.coroutines.CancellationException
import java.util.Locale

data class AppSenderDigestGroup(
    val appLabel: String,
    val senderLabel: String,
    val count: Int,
    val previews: List<String>,
    val latestTimestampMillis: Long,
)

data class NotificationDigestReport(
    val totalUnread: Int,
    val skippedOtpCount: Int,
    val appFilter: String?,
    val groups: List<AppSenderDigestGroup>,
    val summaryText: String,
    val usedOnlineAi: Boolean,
    val generatedAtMillis: Long = System.currentTimeMillis(),
)

/**
 * Buffers unread notifications in a rolling 24-hour store (strictly filtering out
 * OTPs / 2FA / verification codes for privacy) and compiles concise spoken & written
 * Catch-Me-Up digests grouped by app and sender.
 */
object NotificationDigestEngine {

    const val WINDOW_24H_MS: Long = 24L * 60L * 60L * 1000L
    private const val MAX_RETAINED = 150

    private val lock = Any()
    private val entries = ArrayList<CapturedNotification>()
    private var skippedOtpCounter = 0

    private val OTP_KEYWORD_REGEX = Regex(
        """\b(otp|one[\s-]?time\s*(?:password|passcode|code)|verification\s*code|2fa|auth(?:entication)?\s*code|security\s*code|login\s*code|pin\s*code|passcode)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val NUMERIC_CODE_REGEX = Regex("""\b\d{4,8}\b""")

    fun isOtpOrSensitiveAlert(title: String, body: String, appLabel: String = ""): Boolean {
        val combined = "$appLabel $title $body"
        if (OTP_KEYWORD_REGEX.containsMatchIn(combined)) return true
        val lower = combined.lowercase(Locale.US)
        val hasCodeCue = lower.contains("verify") || lower.contains("confirm") ||
            lower.contains("do not share") || lower.contains("valid for") ||
            lower.contains("login") || lower.contains("sign in")
        return hasCodeCue && NUMERIC_CODE_REGEX.containsMatchIn(combined)
    }

    fun record(notification: CapturedNotification, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (isOtpOrSensitiveAlert(notification.title, notification.body, notification.appLabel)) {
            synchronized(lock) {
                skippedOtpCounter++
            }
            return false
        }
        synchronized(lock) {
            pruneOldLocked(nowMillis)
            entries.removeAll { it.key == notification.key }
            entries.add(0, notification)
            if (entries.size > MAX_RETAINED) {
                entries.subList(MAX_RETAINED, entries.size).clear()
            }
        }
        return true
    }

    fun removeByKey(key: String) {
        synchronized(lock) {
            entries.removeAll { it.key == key }
        }
    }

    fun snapshotUnread(
        appFilter: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<CapturedNotification> {
        synchronized(lock) {
            pruneOldLocked(nowMillis)
            val normFilter = appFilter?.trim()?.lowercase(Locale.US).orEmpty()
            return if (normFilter.isEmpty()) {
                entries.toList()
            } else {
                entries.filter {
                    it.appLabel.lowercase(Locale.US).contains(normFilter) ||
                        it.key.lowercase(Locale.US).contains(normFilter)
                }
            }
        }
    }

    fun buildGroupedSnapshot(
        appFilter: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<AppSenderDigestGroup> {
        val items = snapshotUnread(appFilter, nowMillis)
        return items
            .groupBy { "${it.appLabel}||${it.title}" }
            .values
            .map { bucket ->
                val newest = bucket.maxByOrNull { it.timestampMillis } ?: bucket.first()
                AppSenderDigestGroup(
                    appLabel = newest.appLabel,
                    senderLabel = newest.title.ifBlank { newest.appLabel },
                    count = bucket.size,
                    previews = bucket.mapNotNull { it.body.takeIf { b -> b.isNotBlank() } }.take(3),
                    latestTimestampMillis = newest.timestampMillis,
                )
            }
            .sortedByDescending { it.latestTimestampMillis }
    }

    suspend fun generateDigest(
        context: Context,
        appFilter: String? = null,
        onlineSummarizer: (suspend (String) -> String?)? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): NotificationDigestReport {
        val items = snapshotUnread(appFilter, nowMillis)
        val groups = buildGroupedSnapshot(appFilter, nowMillis)
        val skipped = synchronized(lock) { skippedOtpCounter }

        if (items.isEmpty()) {
            val emptyMsg = if (!appFilter.isNullOrBlank()) {
                "No unread $appFilter notifications in the past 24 hours."
            } else {
                "You are all caught up. No unread notifications buffered in the past 24 hours."
            }
            return NotificationDigestReport(
                totalUnread = 0,
                skippedOtpCount = skipped,
                appFilter = appFilter,
                groups = emptyList(),
                summaryText = emptyMsg,
                usedOnlineAi = false,
            )
        }

        val structuredFeed = groups.take(18).joinToString("\n") { g ->
            val previewText = if (g.previews.isEmpty()) "" else " — " + g.previews.joinToString(" | ")
            "- ${g.appLabel} (${g.senderLabel}, ${g.count}x)$previewText"
        }

        if (onlineSummarizer != null) {
            val prompt = buildString {
                append("Summarize these unread smartphone notifications cleanly in 3 to 5 crisp, respectful sentences ")
                append("grouped by app and sender so it sounds natural read aloud. Keep names and key action items accurate.\n")
                append(structuredFeed)
            }
            val aiText = try {
                onlineSummarizer(prompt)?.trim()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
            if (!aiText.isNullOrEmpty()) {
                return NotificationDigestReport(
                    totalUnread = items.size,
                    skippedOtpCount = skipped,
                    appFilter = appFilter,
                    groups = groups,
                    summaryText = aiText,
                    usedOnlineAi = true,
                )
            }
        }

        // Offline / Fallback grouped digest using OnDeviceAiProvider if long, else direct concise grouping
        val offlineSummary = if (groups.size <= 4) {
            val parts = groups.map { g ->
                val countWord = if (g.count == 1) "1 alert" else "${g.count} alerts"
                val snippet = g.previews.firstOrNull()?.take(90)?.let { ": $it" }.orEmpty()
                "${g.appLabel} from ${g.senderLabel} ($countWord$snippet)"
            }
            val prefix = if (!appFilter.isNullOrBlank()) "$appFilter digest: " else "Catch-up digest (${items.size} unread): "
            prefix + parts.joinToString("; ") + "."
        } else {
            val topApps = items.groupBy { it.appLabel }
                .entries
                .sortedByDescending { it.value.size }
                .take(4)
                .joinToString(", ") { "${it.key} (${it.value.size})" }
            val extractive = OnDeviceAiProvider.extractiveSummarize(structuredFeed, maxSentences = 3)
            "You have ${items.size} unread alerts across $topApps. $extractive"
        }

        return NotificationDigestReport(
            totalUnread = items.size,
            skippedOtpCount = skipped,
            appFilter = appFilter,
            groups = groups,
            summaryText = offlineSummary,
            usedOnlineAi = false,
        )
    }

    fun markDigested(appFilter: String? = null): Int {
        synchronized(lock) {
            if (appFilter.isNullOrBlank()) {
                val count = entries.size
                entries.clear()
                return count
            }
            val norm = appFilter.trim().lowercase(Locale.US)
            val before = entries.size
            entries.removeAll {
                it.appLabel.lowercase(Locale.US).contains(norm) ||
                    it.key.lowercase(Locale.US).contains(norm)
            }
            return before - entries.size
        }
    }

    fun skippedOtpCount(): Int = synchronized(lock) { skippedOtpCounter }

    fun clearForTest() {
        synchronized(lock) {
            entries.clear()
            skippedOtpCounter = 0
        }
    }

    private fun pruneOldLocked(nowMillis: Long) {
        val cutoff = nowMillis - WINDOW_24H_MS
        entries.removeAll { it.timestampMillis < cutoff }
    }
}
