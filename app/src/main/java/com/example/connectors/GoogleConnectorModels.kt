package com.example.connectors

import android.content.Context
import android.content.SharedPreferences
import java.util.Locale

enum class GoogleConnectorId(
    val wireKey: String,
    val badgeCode: String,
) {
    GMAIL("GMAIL", "GMAIL"),
    CALENDAR("CALENDAR", "CAL"),
    DRIVE("DRIVE", "DRIVE"),
    DOCS("DOCS", "DOCS"),
    SHEETS("SHEETS", "SHEETS"),
    SLIDES("SLIDES", "SLIDES"),
    FORMS("FORMS", "FORMS"),
    CHAT("CHAT", "CHAT"),
    CONTACTS("CONTACTS", "PEOPLE");

    companion object {
        fun fromWireKey(raw: String?): GoogleConnectorId? {
            val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
            return entries.firstOrNull {
                it.wireKey == clean || it.name == clean || it.badgeCode == clean
            }
        }
    }
}

enum class ConnectorCategory(val label: String) {
    ALL("All"),
    MAIL_AND_CHAT("Mail & Chat"),
    CALENDAR_AND_PEOPLE("Calendar & Contacts"),
    DRIVE_AND_DOCS("Drive & Docs"),
}

enum class ConnectorOperation(val wireKey: String) {
    READ("READ"),
    SEARCH("SEARCH"),
    WRITE("WRITE"),
    SEND("SEND");

    companion object {
        fun fromWireKey(raw: String?): ConnectorOperation {
            val clean = raw?.trim()?.uppercase(Locale.US).orEmpty()
            return entries.firstOrNull { it.wireKey == clean } ?: SEARCH
        }
    }
}

data class GoogleConnectorDefinition(
    val id: GoogleConnectorId,
    val name: String,
    val category: ConnectorCategory,
    val shortDescription: String,
    val scopes: List<String>,
    val capabilities: List<String>,
    val samplePrompts: List<String>,
    val supportsWriteAction: Boolean,
)

data class GoogleConnectorUiItem(
    val definition: GoogleConnectorDefinition,
    val enabled: Boolean,
    val oauthAuthorized: Boolean,
    val lastUsedMillis: Long = 0L,
    val lastResultSummary: String = "",
) {
    val isActiveForAi: Boolean
        get() = enabled && oauthAuthorized
}

data class ConnectorsHubSnapshot(
    val googleAccountEmail: String = "",
    val googleAccountSignedIn: Boolean = false,
    val connectors: List<GoogleConnectorUiItem> = GoogleConnectorRegistry.defaultUiItems(),
    val appConnectors: List<AppConnectorUiItem> = AppConnectorRegistry.defaultUiItems(),
    val mcpServers: List<McpServerConfig> = emptyList(),
    val isAuthorizing: Boolean = false,
    val pendingConsentConnectorIds: List<GoogleConnectorId> = emptyList(),
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val lastWorkflowTrace: String = "",
) {
    val enabledCount: Int
        get() = connectors.count { it.enabled } +
            appConnectors.count { it.enabled } +
            mcpServers.count { it.enabled }

    val activeCount: Int
        get() = connectors.count { it.isActiveForAi } +
            appConnectors.count { it.isActiveForAi } +
            mcpServers.count { it.isActiveForAi }

    val totalCount: Int
        get() = connectors.size + appConnectors.size + mcpServers.size

    fun itemFor(id: GoogleConnectorId): GoogleConnectorUiItem? =
        connectors.firstOrNull { it.definition.id == id }

    fun appItemFor(id: AppConnectorId): AppConnectorUiItem? =
        appConnectors.firstOrNull { it.definition.id == id }

    fun mcpServerFor(idOrName: String): McpServerConfig? =
        mcpServers.firstOrNull {
            it.id == idOrName || it.name.equals(idOrName, ignoreCase = true)
        }
}

/**
 * Planned connector invocation resolved either by the Thinking Brain JSON or deterministic fallback.
 */
data class ConnectorPlanRequest(
    val connectorId: GoogleConnectorId,
    val operation: ConnectorOperation,
    val query: String,
    val recipient: String = "",
    val subject: String = "",
    val body: String = "",
)

/**
 * Result of executing a Google Workspace connector tool call before Gemini synthesizes the reply.
 */
data class ConnectorExecutionOutcome(
    val connectorId: GoogleConnectorId,
    val operation: ConnectorOperation,
    val ok: Boolean,
    val needsConsent: Boolean = false,
    val isDisabled: Boolean = false,
    val groundedContext: String = "",
    val userMessage: String = "",
    val summary: String = "",
)

object GoogleConnectorRegistry {

    val definitions: List<GoogleConnectorDefinition> = listOf(
        GoogleConnectorDefinition(
            id = GoogleConnectorId.GMAIL,
            name = "Gmail",
            category = ConnectorCategory.MAIL_AND_CHAT,
            shortDescription = "Search inbox, read threads, summarize urgent emails, and send verified emails.",
            scopes = listOf(
                "https://www.googleapis.com/auth/gmail.readonly",
                "https://www.googleapis.com/auth/gmail.send",
            ),
            capabilities = listOf("Search inbox", "Read threads", "Send (verified)"),
            samplePrompts = listOf(
                "Check my unread emails in Gmail",
                "Summarize emails from today",
            ),
            supportsWriteAction = true,
        ),
        GoogleConnectorDefinition(
            id = GoogleConnectorId.CALENDAR,
            name = "Google Calendar",
            category = ConnectorCategory.CALENDAR_AND_PEOPLE,
            shortDescription = "Read today's meetings, upcoming schedule, and create new calendar events.",
            scopes = listOf(
                "https://www.googleapis.com/auth/calendar",
            ),
            capabilities = listOf("Upcoming events", "Schedule summary", "Create event"),
            samplePrompts = listOf(
                "What meetings are on my Google Calendar today?",
                "Schedule a study session tomorrow at 5 PM",
            ),
            supportsWriteAction = true,
        ),
        GoogleConnectorDefinition(
            id = GoogleConnectorId.DRIVE,
            name = "Google Drive",
            category = ConnectorCategory.DRIVE_AND_DOCS,
            shortDescription = "Search recent files, folders, PDFs, Docs, Sheets, and Decks across Drive.",
            scopes = listOf(
                "https://www.googleapis.com/auth/drive.readonly",
                "https://www.googleapis.com/auth/drive.file",
            ),
            capabilities = listOf("Find files", "Recent docs", "Workspace lookup"),
            samplePrompts = listOf(
                "Find my recent project files in Google Drive",
                "Show PDFs modified this week on Drive",
            ),
            supportsWriteAction = true,
        ),
        GoogleConnectorDefinition(
            id = GoogleConnectorId.DOCS,
            name = "Google Docs",
            category = ConnectorCategory.DRIVE_AND_DOCS,
            shortDescription = "Read document text by title, summarize notes, and append sections.",
            scopes = listOf(
                "https://www.googleapis.com/auth/documents",
                "https://www.googleapis.com/auth/drive.readonly",
            ),
            capabilities = listOf("Read doc content", "Summarize notes", "Append text"),
            samplePrompts = listOf(
                "Summarize my meeting notes Google Doc",
                "Find my latest Google Docs",
            ),
            supportsWriteAction = true,
        ),
        GoogleConnectorDefinition(
            id = GoogleConnectorId.SHEETS,
            name = "Google Sheets",
            category = ConnectorCategory.DRIVE_AND_DOCS,
            shortDescription = "Inspect spreadsheet tabs, read rows, analyze tables, and append entries.",
            scopes = listOf(
                "https://www.googleapis.com/auth/spreadsheets",
                "https://www.googleapis.com/auth/drive.readonly",
            ),
            capabilities = listOf("Read rows", "Analyze tables", "Append row"),
            samplePrompts = listOf(
                "Check my expense tracker Google Sheet",
                "List spreadsheets in my Google Drive",
            ),
            supportsWriteAction = true,
        ),
        GoogleConnectorDefinition(
            id = GoogleConnectorId.SLIDES,
            name = "Google Slides",
            category = ConnectorCategory.DRIVE_AND_DOCS,
            shortDescription = "Read slide outlines, speaker talking points, and presentation decks.",
            scopes = listOf(
                "https://www.googleapis.com/auth/presentations",
                "https://www.googleapis.com/auth/drive.readonly",
            ),
            capabilities = listOf("Read slide deck", "Extract key points"),
            samplePrompts = listOf(
                "Summarize my pitch deck in Google Slides",
            ),
            supportsWriteAction = false,
        ),
        GoogleConnectorDefinition(
            id = GoogleConnectorId.FORMS,
            name = "Google Forms",
            category = ConnectorCategory.DRIVE_AND_DOCS,
            shortDescription = "Inspect form questions and summarize submitted form responses.",
            scopes = listOf(
                "https://www.googleapis.com/auth/forms.body.readonly",
                "https://www.googleapis.com/auth/forms.responses.readonly",
                "https://www.googleapis.com/auth/drive.readonly",
            ),
            capabilities = listOf("Read questions", "Response count"),
            samplePrompts = listOf(
                "Check responses on my feedback Google Form",
            ),
            supportsWriteAction = false,
        ),
        GoogleConnectorDefinition(
            id = GoogleConnectorId.CHAT,
            name = "Google Chat",
            category = ConnectorCategory.MAIL_AND_CHAT,
            shortDescription = "List Google Chat spaces, read recent messages, and send verified posts.",
            scopes = listOf(
                "https://www.googleapis.com/auth/chat.spaces.readonly",
                "https://www.googleapis.com/auth/chat.messages",
            ),
            capabilities = listOf("List spaces", "Read messages", "Post (verified)"),
            samplePrompts = listOf(
                "Check my Google Chat spaces",
            ),
            supportsWriteAction = true,
        ),
        GoogleConnectorDefinition(
            id = GoogleConnectorId.CONTACTS,
            name = "Google Contacts",
            category = ConnectorCategory.CALENDAR_AND_PEOPLE,
            shortDescription = "Look up people, emails, and phone numbers saved in Google Contacts.",
            scopes = listOf(
                "https://www.googleapis.com/auth/contacts.readonly",
            ),
            capabilities = listOf("Search contacts", "Resolve email/phone"),
            samplePrompts = listOf(
                "Find Rahul's email in Google Contacts",
            ),
            supportsWriteAction = false,
        ),
    )

    fun definitionFor(id: GoogleConnectorId): GoogleConnectorDefinition =
        definitions.first { it.id == id }

    fun allUniqueScopes(ids: Collection<GoogleConnectorId> = GoogleConnectorId.entries): List<String> =
        ids.flatMap { definitionFor(it).scopes }.distinct()

    fun defaultUiItems(): List<GoogleConnectorUiItem> = definitions.map { def ->
        GoogleConnectorUiItem(
            definition = def,
            enabled = true,
            oauthAuthorized = false,
        )
    }

    /**
     * Deterministic fallback classifier used when Gemini is offline or uninitialized.
     * Detects clear references to Gmail, Calendar, Drive, Docs, Sheets, Slides, Forms, Chat, or Contacts.
     */
    fun inferPlanFromQuery(query: String): ConnectorPlanRequest? {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase(Locale.US)

        // Avoid hijacking simple app-launch requests like "open gmail" unless asking for data/actions inside it
        val isBareOpen = Regex("""^(?:please\s+)?(?:open|launch|start)\s+(?:google\s+)?(?:gmail|calendar|drive|docs|sheets|slides|forms|chat|contacts)\s*$""")
            .matches(lower)
        if (isBareOpen) return null

        return when {
            Regex("""(?:@gmail\b|\b(?:gmail|emails?|e-mails?|inbox|unread\s+mail|mail\s+from|mails\s+from)\b)""").containsMatchIn(lower) -> {
                val isSend = Regex("""\b(?:send\s+(?:an?\s+)?(?:gmail|email|e-mail|mail)|email\s+to\s+|mail\s+to\s+|reply\s+to\s+email)\b""").containsMatchIn(lower)
                val isDraft = Regex("""\b(?:draft|compose\s+draft|save\s+draft)\b""").containsMatchIn(lower)
                ConnectorPlanRequest(
                    connectorId = GoogleConnectorId.GMAIL,
                    operation = when {
                        isSend -> ConnectorOperation.SEND
                        isDraft -> ConnectorOperation.WRITE
                        else -> ConnectorOperation.SEARCH
                    },
                    query = trimmed,
                )
            }
            Regex("""(?:@calendar\b|\b(?:google\s+calendar|my\s+calendar|my\s+schedule|my\s+meetings?|upcoming\s+events?|what'?s\s+on\s+my\s+agenda|schedule\s+(?:a|an)\s+(?:meeting|event|call)|create\s+(?:a\s+)?calendar\s+event|book\s+(?:a\s+)?meeting|cancel\s+(?:my\s+)?(?:meeting|event)|reschedule\s+(?:my\s+)?(?:meeting|event))\b)""").containsMatchIn(lower) -> {
                val isWrite = Regex("""\b(?:schedule|create|add|book|cancel|delete|remove|reschedule|rename)\s+(?:a|an|my)?\s*(?:meeting|event|call|session|reminder)\b""").containsMatchIn(lower)
                ConnectorPlanRequest(
                    connectorId = GoogleConnectorId.CALENDAR,
                    operation = if (isWrite) ConnectorOperation.WRITE else ConnectorOperation.READ,
                    query = trimmed,
                )
            }
            Regex("""(?:@contacts\b|\b(?:google\s+contacts?|my\s+contacts?|saved\s+contacts?|email\s+(?:address\s+)?(?:of|for)|phone\s+number\s+(?:of|for)\s+[a-z]+)\b)""").containsMatchIn(lower) -> {
                ConnectorPlanRequest(
                    connectorId = GoogleConnectorId.CONTACTS,
                    operation = ConnectorOperation.SEARCH,
                    query = trimmed,
                )
            }
            Regex("""(?:@docs\b|\b(?:google\s+docs?|my\s+doc(?:ument)?s?)\b)""").containsMatchIn(lower) -> {
                val isWrite = Regex("""\b(?:create|new|append|add|write|insert)\b""").containsMatchIn(lower)
                ConnectorPlanRequest(
                    connectorId = GoogleConnectorId.DOCS,
                    operation = if (isWrite) ConnectorOperation.WRITE else ConnectorOperation.SEARCH,
                    query = trimmed,
                )
            }
            Regex("""(?:@sheets\b|\b(?:google\s+sheets?|spreadsheet|spreadsheets)\b)""").containsMatchIn(lower) -> {
                val isWrite = Regex("""\b(?:append|add|log|insert|record)\b""").containsMatchIn(lower)
                ConnectorPlanRequest(
                    connectorId = GoogleConnectorId.SHEETS,
                    operation = if (isWrite) ConnectorOperation.WRITE else ConnectorOperation.SEARCH,
                    query = trimmed,
                )
            }
            Regex("""(?:@slides\b|\b(?:google\s+slides?|slide\s+deck|presentations?)\b)""").containsMatchIn(lower) -> {
                ConnectorPlanRequest(
                    connectorId = GoogleConnectorId.SLIDES,
                    operation = ConnectorOperation.SEARCH,
                    query = trimmed,
                )
            }
            Regex("""(?:@forms\b|\b(?:google\s+forms?|form\s+responses?|survey\s+responses?)\b)""").containsMatchIn(lower) -> {
                ConnectorPlanRequest(
                    connectorId = GoogleConnectorId.FORMS,
                    operation = ConnectorOperation.SEARCH,
                    query = trimmed,
                )
            }
            Regex("""(?:@chat\b|\b(?:google\s+chat|chat\s+spaces?)\b)""").containsMatchIn(lower) -> {
                val isSend = Regex("""\b(?:send|post|reply)\b""").containsMatchIn(lower)
                ConnectorPlanRequest(
                    connectorId = GoogleConnectorId.CHAT,
                    operation = if (isSend) ConnectorOperation.SEND else ConnectorOperation.READ,
                    query = trimmed,
                )
            }
            Regex("""(?:@drive\b|\b(?:google\s+drive|my\s+drive|drive\s+files?)\b)""").containsMatchIn(lower) -> {
                ConnectorPlanRequest(
                    connectorId = GoogleConnectorId.DRIVE,
                    operation = ConnectorOperation.SEARCH,
                    query = trimmed,
                )
            }
            else -> null
        }
    }
}

class ConnectorsPreferenceStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadItems(): List<GoogleConnectorUiItem> =
        GoogleConnectorRegistry.definitions.map { def ->
            val key = def.id.wireKey
            GoogleConnectorUiItem(
                definition = def,
                enabled = prefs.getBoolean("enabled_$key", true),
                oauthAuthorized = prefs.getBoolean("auth_$key", false),
                lastUsedMillis = prefs.getLong("last_used_$key", 0L),
                lastResultSummary = prefs.getString("last_summary_$key", "").orEmpty(),
            )
        }

    fun setEnabled(id: GoogleConnectorId, enabled: Boolean) {
        prefs.edit().putBoolean("enabled_${id.wireKey}", enabled).apply()
    }

    fun setAuthorized(id: GoogleConnectorId, authorized: Boolean) {
        prefs.edit().putBoolean("auth_${id.wireKey}", authorized).apply()
    }

    fun markAuthorizedAll(ids: Collection<GoogleConnectorId>, authorized: Boolean) {
        val editor = prefs.edit()
        ids.forEach { id ->
            editor.putBoolean("auth_${id.wireKey}", authorized)
        }
        editor.apply()
    }

    fun recordUsage(id: GoogleConnectorId, summary: String, timestampMillis: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong("last_used_${id.wireKey}", timestampMillis)
            .putString("last_summary_${id.wireKey}", summary.take(160))
            .apply()
    }

    fun clearAllAuthorizations() {
        val editor = prefs.edit()
        GoogleConnectorId.entries.forEach { id ->
            editor.putBoolean("auth_${id.wireKey}", false)
            editor.remove("last_summary_${id.wireKey}")
        }
        editor.apply()
    }

    private companion object {
        const val PREFS_NAME = "vyom_connectors_prefs"
    }
}
