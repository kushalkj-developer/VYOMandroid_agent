package com.example.system

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CapturedNotification(
    val key: String,
    val appLabel: String,
    val title: String,
    val body: String,
    val timestampMillis: Long,
    val category: String = "",
    val isHighPriority: Boolean = false,
    val packageName: String = "",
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

    private val activeKeysByPackage = LinkedHashMap<String, String>()
    private val _packageCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val packageCounts: StateFlow<Map<String, Int>> = _packageCounts.asStateFlow()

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

    fun addOrUpdate(entry: CapturedNotification, packageName: String = "") {
        val current = _items.value.filterNot { it.key == entry.key }
        _items.value = (listOf(entry) + current).take(MAX_ITEMS)
        if (packageName.isNotBlank()) {
            synchronized(activeKeysByPackage) {
                activeKeysByPackage[entry.key] = packageName
                publishPackageCounts()
            }
        }
    }

    fun removeByKey(key: String) {
        _items.value = _items.value.filterNot { it.key == key }
        synchronized(activeKeysByPackage) {
            if (activeKeysByPackage.remove(key) != null) {
                publishPackageCounts()
            }
        }
    }

    fun clear() {
        _items.value = emptyList()
        synchronized(activeKeysByPackage) {
            activeKeysByPackage.clear()
            _packageCounts.value = emptyMap()
        }
    }

    private fun publishPackageCounts() {
        val counts = LinkedHashMap<String, Int>()
        activeKeysByPackage.values.forEach { pkg ->
            counts[pkg] = (counts[pkg] ?: 0) + 1
        }
        _packageCounts.value = counts
    }
}

/**
 * Captures incoming non-ongoing notifications (only when user manually grants Android Notification Access)
 * so J.A.R.V.I.S can read and summarize unread alerts hands-free.
 */
class JarvisNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO,
    )
    private val keyStore by lazy { com.example.voice.EncryptedApiKeyStore(this) }
    private val prefs by lazy {
        getSharedPreferences(com.example.voice.WakeWordContract.PREFS_NAME, MODE_PRIVATE)
    }
    private val assistantRepo by lazy {
        com.example.voice.JarvisAssistantRepository(
            projectSlotKeyProvider = { slot -> keyStore.loadSlotKey(slot.slotId) },
            projectSlotModelProvider = { slot ->
                val available = com.example.voice.GeminiModelSelector.deduplicateModels(
                    com.example.voice.GeminiModelSelector.decodeModelsJson(
                        prefs.getString("ai_available_gemini_models_json", null),
                    ),
                )
                val saved = prefs.getString("vyom_project_model_${slot.slotId}", "").orEmpty()
                com.example.voice.VyomProjectSlotModelResolver.resolveForSlot(
                    slot = slot,
                    savedSelection = saved,
                    availableModels = available,
                ).effectiveModelId
            },
            slotModelProvider = { slot -> prefs.getString(slot.storageKey, "").orEmpty() },
            availableModelsProvider = {
                com.example.voice.GeminiModelSelector.deduplicateModels(
                    com.example.voice.GeminiModelSelector.decodeModelsJson(
                        prefs.getString("ai_available_gemini_models_json", null),
                    ),
                )
            },
            onModelsFetched = { fetched ->
                val deduped = com.example.voice.GeminiModelSelector.deduplicateModels(fetched)
                prefs.edit()
                    .putString("ai_available_gemini_models_json", com.example.voice.GeminiModelSelector.encodeModelsJson(deduped))
                    .putLong("ai_models_last_refreshed", System.currentTimeMillis())
                    .apply()
            },
        )
    }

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

        val captured = CapturedNotification(
            key = item.key,
            appLabel = appLabel,
            title = title.ifEmpty { appLabel },
            body = text.take(160),
            timestampMillis = item.postTime,
            category = notif.category.orEmpty(),
            isHighPriority = isHigh,
            packageName = item.packageName.orEmpty(),
        )
        NotificationFeedStore.addOrUpdate(captured, packageName = item.packageName)
        NotificationDigestEngine.record(captured)

        val supportedApp = AutoReplyApp.fromPackage(item.packageName) ?: return
        val hasRemoteInput = RemoteInputDispatcher.extractAndStore(item.key, notif)
        if (!hasRemoteInput) return

        val isGroupChat = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false) ||
            !extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE).isNullOrBlank()
        val incoming = IncomingReplyableMessage(
            key = item.key,
            packageName = item.packageName,
            appLabel = supportedApp.label,
            sender = title.ifEmpty { appLabel },
            text = text.take(300),
            isGroupChat = isGroupChat,
            timestampMillis = item.postTime,
            hasRemoteInput = true,
        )

        val prefs = getSharedPreferences(com.example.voice.WakeWordContract.PREFS_NAME, Context.MODE_PRIVATE)
        ReplyHistoryStore.loadFromPrefs(prefs)
        val autoConfig = AutoReplyEngine.loadConfig(prefs)
        val earbudConfig = EarbudReadoutCoordinator.loadConfig(prefs)
        val etiquette = RespectEtiquetteEngine.loadConfig(prefs)
        val busyModeOn = prefs.getBoolean("notif_busy_mode_enabled", false)
        val busyContext = prefs.getString("notif_busy_context", "").orEmpty()
        val userName = prefs.getString("persona_user_name", "").orEmpty()
        val relationships = RelationshipCodec.decodeJson(prefs.getString("persona_relationships_json", null))
        val headset = AudioOutputDetector.queryConnectedHeadset(this)

        val audioMgr = getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
        val inCall = audioMgr != null && (
            audioMgr.mode == android.media.AudioManager.MODE_RINGTONE ||
                audioMgr.mode == android.media.AudioManager.MODE_IN_CALL ||
                audioMgr.mode == android.media.AudioManager.MODE_IN_COMMUNICATION
            )
        val micActive = com.example.voice.WakeWordBus.isActiveListeningInApp ||
            com.example.live.LiveSessionController.snapshot.value.isServiceRunning
        val isWhisper = com.example.live.LiveSessionController.snapshot.value.isWhisperMode ||
            prefs.getString("voice_active_preset_id", "").equals("whisper_mode", ignoreCase = true)

        val route = EarbudReadoutCoordinator.decideRoute(
            headsetConnected = headset.connected,
            earbudConfig = earbudConfig,
            autoReplyMode = autoConfig.mode,
            isInCall = inCall,
            isMicActive = micActive,
            isWhisperMode = isWhisper,
        )

        when (route) {
            IncomingRouteDecision.INTERACTIVE_EARBUD,
            IncomingRouteDecision.READ_ONLY_EARBUD,
            -> {
                // Suppress Silent Auto-Reply immediately so sender NEVER receives duplicate replies.
                ReplyHistoryStore.markSuppressed(item.key)
                IncomingMessageBus.publish(incoming)
            }
            IncomingRouteDecision.SILENT_AUTO_REPLY -> {
                val eligibility = AutoReplyEngine.checkEligibility(
                    message = incoming,
                    config = autoConfig,
                    busyModeEnabled = busyModeOn,
                    lastReplyTimestamps = ReplyHistoryStore.getCooldownSnapshot(),
                    suppressedKeys = ReplyHistoryStore.getSuppressedSnapshot(),
                )
                if (eligibility is AutoReplyEligibility.Allowed) {
                    val tier = AutoReplyEngine.classifyRelationship(incoming.sender, relationships)
                    serviceScope.launch {
                        val fallbackReply = AutoReplyEngine.buildSmartTemplateReply(
                            userName = userName,
                            busyContext = busyContext,
                            config = autoConfig,
                            tier = tier,
                            etiquette = etiquette,
                        )
                        val replyText = if (autoConfig.mode == AutoReplyMode.AI_RESPECTFUL) {
                            val prompt = AutoReplyEngine.buildAiAutoReplyPrompt(
                                message = incoming,
                                userName = userName,
                                busyContext = busyContext,
                                tier = tier,
                                etiquette = etiquette,
                            )
                            assistantRepo.draftAutoReply(prompt)?.takeIf { it.isNotBlank() } ?: fallbackReply
                        } else {
                            fallbackReply
                        }
                        if (!ReplyHistoryStore.isSuppressed(incoming.key)) {
                            val sent = RemoteInputDispatcher.sendReply(this@JarvisNotificationListenerService, incoming.key, replyText)
                            if (sent) {
                                ReplyHistoryStore.record(
                                    prefs = prefs,
                                    entry = ReplyHistoryEntry(
                                        sender = incoming.sender,
                                        appLabel = incoming.appLabel,
                                        incomingPreview = incoming.text.take(90),
                                        replyText = replyText,
                                        source = ReplySource.SILENT_AUTO_REPLY,
                                    ),
                                    cooldownKey = AutoReplyEngine.senderCooldownKey(incoming.packageName, incoming.sender),
                                )
                            }
                        }
                    }
                }
            }
            IncomingRouteDecision.IGNORE -> Unit
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        NotificationFeedStore.removeByKey(key)
        NotificationDigestEngine.removeByKey(key)
        RemoteInputDispatcher.remove(key)
    }

    override fun onDestroy() {
        serviceScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        super.onDestroy()
    }
}
