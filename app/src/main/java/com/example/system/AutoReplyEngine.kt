package com.example.system

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

enum class AutoReplyMode(val label: String, val shortLabel: String) {
    OFF("Off", "Off"),
    SMART_TEMPLATE("Smart Template", "Template"),
    AI_RESPECTFUL("AI Respectful Reply", "AI Reply");

    companion object {
        fun fromName(raw: String?): AutoReplyMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OFF
    }
}

enum class AutoReplyApp(val label: String, val packages: Set<String>) {
    WHATSAPP(
        label = "WhatsApp",
        packages = setOf("com.whatsapp", "com.whatsapp.w4b"),
    ),
    SMS(
        label = "SMS / Messages",
        packages = setOf(
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.samsung.android.messaging",
            "com.android.messaging",
        ),
    ),
    TELEGRAM(
        label = "Telegram",
        packages = setOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thunderdog.challegram",
        ),
    ),
    INSTAGRAM(
        label = "Instagram",
        packages = setOf("com.instagram.android"),
    );

    companion object {
        fun fromPackage(pkg: String): AutoReplyApp? {
            val clean = pkg.trim().lowercase(Locale.US)
            return entries.firstOrNull { it.packages.contains(clean) }
        }
    }
}

enum class ReplySource(val label: String) {
    SILENT_AUTO_REPLY("Auto-Reply"),
    EARBUD_VOICE_REPLY("Earbud Voice");

    companion object {
        fun fromName(raw: String?): ReplySource =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SILENT_AUTO_REPLY
    }
}

enum class RelationshipTier(val label: String) {
    RESPECTFUL_CLOSE("Family / Elders"),
    PROFESSIONAL("Work / Mentor"),
    FRIENDLY_CONCISE("Friends / General"),
}

data class ReplyHistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val sender: String,
    val appLabel: String,
    val incomingPreview: String,
    val replyText: String,
    val source: ReplySource,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class IncomingReplyableMessage(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val sender: String,
    val text: String,
    val isGroupChat: Boolean,
    val timestampMillis: Long,
    val hasRemoteInput: Boolean,
)

data class AutoReplyConfig(
    val mode: AutoReplyMode = AutoReplyMode.OFF,
    val customTemplate: String = DEFAULT_TEMPLATE,
    val cooldownMinutes: Int = 15,
    val ignoreGroupChats: Boolean = true,
    val onlyWhenBusyMode: Boolean = true,
    val allowedApps: Set<AutoReplyApp> = AutoReplyApp.entries.toSet(),
    val excludedContacts: Set<String> = emptySet(),
) {
    companion object {
        const val DEFAULT_TEMPLATE = "Hello, {user} is currently busy and will get back to you shortly. — Z.I.O"
    }
}

sealed interface AutoReplyEligibility {
    data object Allowed : AutoReplyEligibility
    data class Skipped(val reason: String) : AutoReplyEligibility
}

/**
 * Smart Silent Auto-Reply eligibility, relationship-aware politeness, template formatting,
 * cooldown tracking, and persistence.
 */
object AutoReplyEngine {

    const val KEY_MODE = "auto_reply_mode"
    const val KEY_TEMPLATE = "auto_reply_template"
    const val KEY_COOLDOWN_MINUTES = "auto_reply_cooldown_minutes"
    const val KEY_IGNORE_GROUPS = "auto_reply_ignore_groups"
    const val KEY_ONLY_WHEN_BUSY = "auto_reply_only_when_busy"
    const val KEY_ALLOWED_APPS = "auto_reply_allowed_apps"
    const val KEY_EXCLUDED_CONTACTS = "auto_reply_excluded_contacts"
    const val KEY_HISTORY_JSON = "auto_reply_history_json"
    const val KEY_COOLDOWNS_JSON = "auto_reply_cooldowns_json"

    private const val MAX_HISTORY = 40

    private val FAMILY_ELDER_KEYWORDS = setOf(
        "mom", "mother", "mama", "mummy", "ammi", "maa", "dad", "father", "papa", "abba", "baba",
        "grandma", "grandpa", "grandmother", "grandfather", "nana", "nani", "dada", "dadi",
        "aunt", "uncle", "elder", "sister", "brother", "wife", "husband",
    )
    private val PROFESSIONAL_KEYWORDS = setOf(
        "boss", "manager", "director", "ceo", "lead", "hr", "client", "professor", "prof",
        "teacher", "sir", "madam", "ma'am", "doctor", "dr", "principal", "mentor",
    )
    private val AUTO_RESPONDER_HINTS = listOf(
        "auto-reply", "auto reply", "out of office", "— z.i.o", "- z.i.o", "do not reply",
    )

    fun senderCooldownKey(packageName: String, sender: String): String {
        val pkg = packageName.trim().lowercase(Locale.US)
        val cleanSender = sender.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")
        return "$pkg::$cleanSender"
    }

    fun classifyRelationship(
        sender: String,
        relationships: Map<String, String>,
    ): RelationshipTier {
        val senderLower = sender.trim().lowercase(Locale.US)
        // Check user-defined Relationship Aliases first (both key and target value).
        relationships.forEach { (relationKey, targetName) ->
            val relLower = relationKey.trim().lowercase(Locale.US)
            val targetLower = targetName.trim().lowercase(Locale.US)
            val matched = senderLower == relLower ||
                (targetLower.isNotEmpty() && (senderLower.contains(targetLower) || targetLower.contains(senderLower)))
            if (matched) {
                if (FAMILY_ELDER_KEYWORDS.any { relLower.contains(it) }) return RelationshipTier.RESPECTFUL_CLOSE
                if (PROFESSIONAL_KEYWORDS.any { relLower.contains(it) }) return RelationshipTier.PROFESSIONAL
                return RelationshipTier.FRIENDLY_CONCISE
            }
        }
        val tokens = senderLower.split(Regex("[^a-z']+")).filter { it.isNotBlank() }
        if (tokens.any { it in FAMILY_ELDER_KEYWORDS }) return RelationshipTier.RESPECTFUL_CLOSE
        if (tokens.any { it in PROFESSIONAL_KEYWORDS }) return RelationshipTier.PROFESSIONAL
        return RelationshipTier.FRIENDLY_CONCISE
    }

    fun checkEligibility(
        message: IncomingReplyableMessage,
        config: AutoReplyConfig,
        busyModeEnabled: Boolean,
        lastReplyTimestamps: Map<String, Long>,
        suppressedKeys: Set<String> = emptySet(),
        nowMillis: Long = System.currentTimeMillis(),
    ): AutoReplyEligibility {
        if (config.mode == AutoReplyMode.OFF) {
            return AutoReplyEligibility.Skipped("Auto-reply is turned off")
        }
        if (!message.hasRemoteInput) {
            return AutoReplyEligibility.Skipped("Notification has no RemoteInput reply action")
        }
        if (message.key in suppressedKeys) {
            return AutoReplyEligibility.Skipped("Already handled by Earbud Interactive mode")
        }
        if (config.onlyWhenBusyMode && !busyModeEnabled) {
            return AutoReplyEligibility.Skipped("Busy Mode is off")
        }
        val app = AutoReplyApp.fromPackage(message.packageName)
            ?: return AutoReplyEligibility.Skipped("Unsupported messaging app")
        if (app !in config.allowedApps) {
            return AutoReplyEligibility.Skipped("${app.label} is not enabled for auto-reply")
        }
        if (config.ignoreGroupChats && message.isGroupChat) {
            return AutoReplyEligibility.Skipped("Group chats are ignored")
        }
        val senderNorm = message.sender.trim().lowercase(Locale.US)
        if (senderNorm.isBlank()) {
            return AutoReplyEligibility.Skipped("Missing sender name")
        }
        if (config.excludedContacts.any { excluded ->
                val ex = excluded.trim().lowercase(Locale.US)
                ex.isNotEmpty() && (senderNorm == ex || senderNorm.contains(ex))
            }
        ) {
            return AutoReplyEligibility.Skipped("Sender is on excluded contacts list")
        }
        val bodyLower = message.text.lowercase(Locale.US)
        if (AUTO_RESPONDER_HINTS.any { bodyLower.contains(it) }) {
            return AutoReplyEligibility.Skipped("Detected automated message loop")
        }
        val cooldownMs = config.cooldownMinutes.coerceAtLeast(1) * 60_000L
        val lastAt = lastReplyTimestamps[senderCooldownKey(message.packageName, message.sender)]
        if (lastAt != null && (nowMillis - lastAt) in 0 until cooldownMs) {
            return AutoReplyEligibility.Skipped("Per-sender cooldown active")
        }
        return AutoReplyEligibility.Allowed
    }

    fun buildSmartTemplateReply(
        userName: String,
        busyContext: String,
        config: AutoReplyConfig,
        tier: RelationshipTier,
        etiquette: RespectEtiquetteConfig,
    ): String {
        val displayUser = userName.trim().ifEmpty { RespectEtiquetteEngine.effectiveHonorific(etiquette) }
        val custom = config.customTemplate.trim()
        val hasCustomOverride = custom.isNotEmpty() && custom != AutoReplyConfig.DEFAULT_TEMPLATE
        if (hasCustomOverride) {
            return custom
                .replace("{user}", displayUser, ignoreCase = true)
                .replace("[User]", displayUser, ignoreCase = true)
                .replace("{context}", busyContext.trim().ifEmpty { "busy" }, ignoreCase = true)
                .trim()
        }
        val reasonClause = if (busyContext.isNotBlank()) "currently ${busyContext.trim()}" else "currently busy"
        return when (tier) {
            RelationshipTier.RESPECTFUL_CLOSE ->
                "Warm regards — $displayUser is $reasonClause right now and will respond thoughtfully as soon as possible. — Z.I.O"
            RelationshipTier.PROFESSIONAL ->
                "Hello, thank you for reaching out. $displayUser is $reasonClause at the moment and will reply promptly once available. — Z.I.O"
            RelationshipTier.FRIENDLY_CONCISE ->
                "Hi! $displayUser is $reasonClause and will get back to you shortly. — Z.I.O"
        }
    }

    fun buildAiAutoReplyPrompt(
        message: IncomingReplyableMessage,
        userName: String,
        busyContext: String,
        tier: RelationshipTier,
        etiquette: RespectEtiquetteConfig,
    ): String {
        val displayUser = userName.trim().ifEmpty { "my user" }
        val toneGuide = when (tier) {
            RelationshipTier.RESPECTFUL_CLOSE ->
                "Use an extra warm, caring, and deeply respectful tone appropriate for family or elders."
            RelationshipTier.PROFESSIONAL ->
                "Use a polished, courteous, and professional tone appropriate for work, boss, or mentor."
            RelationshipTier.FRIENDLY_CONCISE ->
                "Use a concise, polite, and friendly tone appropriate for a peer or friend."
        }
        val ctxText = busyContext.trim().ifEmpty { "unavailable / focused" }
        return buildString {
            append("Draft a single short SMS/WhatsApp auto-reply (max 2 short sentences, plain text, no quotes, no markdown). ")
            append("You are Z.I.O replying politely on behalf of $displayUser who is currently: $ctxText. ")
            append("$toneGuide ")
            append("Sender name: ${message.sender}. Incoming message: \"${message.text.take(240)}\". ")
            if (etiquette.neverRudeOrSlang) {
                append("Avoid slang or rude phrasing. ")
            }
            append("End concisely with \"— Z.I.O\" so the sender knows it was sent automatically.")
        }
    }

    fun formatReplyHistorySpeech(
        entries: List<ReplyHistoryEntry>,
        etiquette: RespectEtiquetteConfig,
    ): String {
        val title = RespectEtiquetteEngine.effectiveHonorific(etiquette)
        if (entries.isEmpty()) {
            return "I have not sent any automatic or earbud replies yet, $title."
        }
        val top = entries.take(5).joinToString(" ") { entry ->
            "${entry.sender} on ${entry.appLabel} (${entry.source.label}): ${entry.replyText.take(90)}."
        }
        return "Certainly, $title. Here are your latest ${minOf(entries.size, 5)} sent replies. $top"
    }

    fun loadConfig(prefs: SharedPreferences): AutoReplyConfig {
        val allowedNames = prefs.getStringSet(KEY_ALLOWED_APPS, null)
        val allowed = if (allowedNames == null) {
            AutoReplyApp.entries.toSet()
        } else {
            allowedNames.mapNotNull { name -> AutoReplyApp.entries.firstOrNull { it.name == name } }.toSet()
        }
        val excluded = prefs.getStringSet(KEY_EXCLUDED_CONTACTS, emptySet())?.toSet() ?: emptySet()
        return AutoReplyConfig(
            mode = AutoReplyMode.fromName(prefs.getString(KEY_MODE, AutoReplyMode.OFF.name)),
            customTemplate = prefs.getString(KEY_TEMPLATE, AutoReplyConfig.DEFAULT_TEMPLATE)
                ?.ifBlank { AutoReplyConfig.DEFAULT_TEMPLATE } ?: AutoReplyConfig.DEFAULT_TEMPLATE,
            cooldownMinutes = prefs.getInt(KEY_COOLDOWN_MINUTES, 15).coerceIn(1, 240),
            ignoreGroupChats = prefs.getBoolean(KEY_IGNORE_GROUPS, true),
            onlyWhenBusyMode = prefs.getBoolean(KEY_ONLY_WHEN_BUSY, true),
            allowedApps = allowed,
            excludedContacts = excluded,
        )
    }

    fun saveConfig(prefs: SharedPreferences, config: AutoReplyConfig) {
        prefs.edit()
            .putString(KEY_MODE, config.mode.name)
            .putString(KEY_TEMPLATE, config.customTemplate.trim().ifBlank { AutoReplyConfig.DEFAULT_TEMPLATE })
            .putInt(KEY_COOLDOWN_MINUTES, config.cooldownMinutes.coerceIn(1, 240))
            .putBoolean(KEY_IGNORE_GROUPS, config.ignoreGroupChats)
            .putBoolean(KEY_ONLY_WHEN_BUSY, config.onlyWhenBusyMode)
            .putStringSet(KEY_ALLOWED_APPS, config.allowedApps.map { it.name }.toSet())
            .putStringSet(KEY_EXCLUDED_CONTACTS, config.excludedContacts.map { it.trim() }.filter { it.isNotEmpty() }.toSet())
            .apply()
    }

    fun encodeHistory(entries: List<ReplyHistoryEntry>): String {
        val arr = JSONArray()
        entries.take(MAX_HISTORY).forEach { e ->
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("sender", e.sender)
                    put("appLabel", e.appLabel)
                    put("incomingPreview", e.incomingPreview)
                    put("replyText", e.replyText)
                    put("source", e.source.name)
                    put("timestampMillis", e.timestampMillis)
                },
            )
        }
        return arr.toString()
    }

    fun decodeHistory(raw: String?): List<ReplyHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        ReplyHistoryEntry(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            sender = obj.optString("sender"),
                            appLabel = obj.optString("appLabel"),
                            incomingPreview = obj.optString("incomingPreview"),
                            replyText = obj.optString("replyText"),
                            source = ReplySource.fromName(obj.optString("source")),
                            timestampMillis = obj.optLong("timestampMillis", 0L),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeCooldowns(map: Map<String, Long>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    fun decodeCooldowns(raw: String?): MutableMap<String, Long> {
        val result = mutableMapOf<String, Long>()
        if (raw.isNullOrBlank()) return result
        try {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                result[k] = obj.optLong(k, 0L)
            }
        } catch (_: Exception) {
            // Ignore malformed JSON.
        }
        return result
    }
}

/**
 * In-memory reactive store backed by SharedPreferences for Reply History and anti-double-reply
 * notification suppression across NotificationListenerService and VoiceEngineViewModel.
 */
object ReplyHistoryStore {
    private val _entries = MutableStateFlow<List<ReplyHistoryEntry>>(emptyList())
    val entries: StateFlow<List<ReplyHistoryEntry>> = _entries.asStateFlow()

    private val suppressedNotificationKeys = LinkedHashSet<String>()
    private val cooldownMap = mutableMapOf<String, Long>()

    @Synchronized
    fun loadFromPrefs(prefs: SharedPreferences) {
        _entries.value = AutoReplyEngine.decodeHistory(prefs.getString(AutoReplyEngine.KEY_HISTORY_JSON, null))
        cooldownMap.clear()
        cooldownMap.putAll(AutoReplyEngine.decodeCooldowns(prefs.getString(AutoReplyEngine.KEY_COOLDOWNS_JSON, null)))
    }

    @Synchronized
    fun record(
        prefs: SharedPreferences?,
        entry: ReplyHistoryEntry,
        cooldownKey: String? = null,
    ) {
        val updated = (listOf(entry) + _entries.value).take(40)
        _entries.value = updated
        if (cooldownKey != null) {
            cooldownMap[cooldownKey] = entry.timestampMillis
        }
        prefs?.edit()
            ?.putString(AutoReplyEngine.KEY_HISTORY_JSON, AutoReplyEngine.encodeHistory(updated))
            ?.putString(AutoReplyEngine.KEY_COOLDOWNS_JSON, AutoReplyEngine.encodeCooldowns(cooldownMap))
            ?.apply()
    }

    @Synchronized
    fun clear(prefs: SharedPreferences?) {
        _entries.value = emptyList()
        prefs?.edit()?.remove(AutoReplyEngine.KEY_HISTORY_JSON)?.apply()
    }

    @Synchronized
    fun getCooldownSnapshot(): Map<String, Long> = cooldownMap.toMap()

    @Synchronized
    fun markSuppressed(notificationKey: String) {
        suppressedNotificationKeys.add(notificationKey)
        if (suppressedNotificationKeys.size > 120) {
            val it = suppressedNotificationKeys.iterator()
            if (it.hasNext()) {
                it.next()
                it.remove()
            }
        }
    }

    @Synchronized
    fun isSuppressed(notificationKey: String): Boolean = notificationKey in suppressedNotificationKeys

    @Synchronized
    fun getSuppressedSnapshot(): Set<String> = suppressedNotificationKeys.toSet()

    @Synchronized
    fun resetForTest() {
        _entries.value = emptyList()
        suppressedNotificationKeys.clear()
        cooldownMap.clear()
    }
}

/**
 * Emits newly captured replyable messaging notifications from [JarvisNotificationListenerService].
 */
object IncomingMessageBus {
    private val _events = MutableSharedFlow<IncomingReplyableMessage>(extraBufferCapacity = 16)
    val events: SharedFlow<IncomingReplyableMessage> = _events.asSharedFlow()

    fun publish(message: IncomingReplyableMessage) {
        _events.tryEmit(message)
    }
}

/**
 * Keeps active replyable [Notification.Action] + [RemoteInput] references strictly in memory
 * so replies can be dispatched directly without opening the messaging app.
 */
object RemoteInputDispatcher {
    data class ReplyActionRef(
        val action: Notification.Action,
        val remoteInput: RemoteInput,
        val storedAtMillis: Long = System.currentTimeMillis(),
    )

    private const val MAX_ACTIONS = 40
    private val actions = LinkedHashMap<String, ReplyActionRef>()

    @Synchronized
    fun extractAndStore(notificationKey: String, notification: Notification): Boolean {
        val candidates = notification.actions ?: return false
        for (act in candidates) {
            val remote = act.remoteInputs?.firstOrNull { it.allowFreeFormInput } ?: continue
            if (act.actionIntent == null) continue
            actions[notificationKey] = ReplyActionRef(act, remote)
            if (actions.size > MAX_ACTIONS) {
                val eldest = actions.entries.firstOrNull()?.key
                if (eldest != null) actions.remove(eldest)
            }
            return true
        }
        return false
    }

    @Synchronized
    fun hasAction(notificationKey: String): Boolean = actions.containsKey(notificationKey)

    @Synchronized
    fun remove(notificationKey: String) {
        actions.remove(notificationKey)
    }

    fun sendReply(context: Context, notificationKey: String, replyText: String): Boolean {
        val ref = synchronized(this) { actions[notificationKey] } ?: return false
        val clean = replyText.trim()
        if (clean.isEmpty()) return false
        return try {
            val intent = Intent()
            val bundle = Bundle().apply {
                putCharSequence(ref.remoteInput.resultKey, clean)
            }
            RemoteInput.addResultsToIntent(arrayOf(ref.remoteInput), intent, bundle)
            ref.action.actionIntent.send(context, 0, intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
