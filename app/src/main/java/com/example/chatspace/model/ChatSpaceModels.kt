package com.example.chatspace.model

import java.util.UUID

enum class ProviderApiType(
    val displayName: String,
    val baseUrlHint: String,
    val isOpenAiCompatible: Boolean = false,
) {
    OPENROUTER(
        displayName = "OpenRouter API",
        baseUrlHint = "https://openrouter.ai/api/v1",
        isOpenAiCompatible = true,
    ),
    NVIDIA(
        displayName = "NVIDIA API",
        baseUrlHint = "https://integrate.api.nvidia.com/v1",
        isOpenAiCompatible = true,
    ),
    GROQ(
        displayName = "Groq API",
        baseUrlHint = "https://api.groq.com/openai/v1",
        isOpenAiCompatible = true,
    ),
    GEMINI(
        displayName = "Gemini API",
        baseUrlHint = "https://generativelanguage.googleapis.com/v1beta",
    ),
    OPENAI_COMPAT(
        displayName = "OpenAI-compatible",
        baseUrlHint = "https://api.example.com/v1",
        isOpenAiCompatible = true,
    ),
    ANTHROPIC(
        displayName = "Anthropic API",
        baseUrlHint = "https://api.anthropic.com/v1",
    ),
    VYOM_GEMINI_REUSE(
        displayName = "Existing VYOM Gemini",
        baseUrlHint = "Uses configured VYOM key & model",
    ),
    ;

    companion object {
        val byoSelectableTypes: List<ProviderApiType> = listOf(
            OPENROUTER,
            NVIDIA,
            GROQ,
            GEMINI,
            OPENAI_COMPAT,
            ANTHROPIC,
        )
    }
}

data class ModelCapabilities(
    val tools: Boolean = false,
    val vision: Boolean = false,
    val imageGen: Boolean = false,
    val videoGen: Boolean = false,
    val thinking: Boolean = false,
)

/**
 * User-configured model provider metadata. All editable text fields default to empty strings
 * so no hardcoded model names, endpoints, or API keys are shipped in code.
 */
data class ModelProviderConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val apiType: ProviderApiType = ProviderApiType.OPENROUTER,
    val baseUrl: String = "",
    val modelId: String = "",
    val capabilities: ModelCapabilities = ModelCapabilities(),
    val enabled: Boolean = true,
    val isDefault: Boolean = false,
    val inputCostPer1kUsd: Double = 0.0,
    val outputCostPer1kUsd: Double = 0.0,
    val keyPreview: String = "",
    val updatedAtMillis: Long = System.currentTimeMillis(),
) {
    val displayLabel: String
        get() = name.ifBlank { modelId.ifBlank { apiType.displayName } }

    val hasKeyConfigured: Boolean
        get() = apiType == ProviderApiType.VYOM_GEMINI_REUSE || keyPreview.isNotBlank()
}

enum class ChatRole {
    USER,
    ASSISTANT,
    SYSTEM,
}

enum class AttachmentKind {
    FILE,
    IMAGE,
    CAMERA,
    VIDEO,
}

data class ChatAttachment(
    val id: String = UUID.randomUUID().toString(),
    val kind: AttachmentKind,
    val displayName: String,
    val mimeType: String,
    val uriString: String,
    val byteSize: Long = 0L,
    val localPath: String? = null,
)

// --- Phase 2: Agent timeline, plans, diffs, approvals, and action logs ---

enum class AgentStepKind(val label: String) {
    THINKING("Thinking"),
    PLAN("Plan"),
    SEARCHING("Searching"),
    READING_FILE("Reading file"),
    FETCHING_URL("Fetching URL"),
    EDITING("Editing"),
    DELETING("Deleting"),
    APPROVAL("Awaiting approval"),
    DONE("Done"),
}

enum class AgentStepStatus {
    RUNNING,
    WAITING,
    SUCCEEDED,
    DENIED,
    FAILED,
}

data class AgentTimelineStep(
    val id: String = UUID.randomUUID().toString(),
    val kind: AgentStepKind,
    val title: String,
    val detail: String = "",
    val status: AgentStepStatus = AgentStepStatus.RUNNING,
    val durationMs: Long = 0L,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class AgentChecklistItem(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val completed: Boolean = false,
)

enum class DiffResolution {
    PENDING,
    ACCEPTED,
    REJECTED,
    UNDONE,
}

data class PendingFileDiff(
    val id: String = UUID.randomUUID().toString(),
    val relativePath: String,
    val oldContent: String,
    val newContent: String,
    val unifiedDiff: String,
    val resolution: DiffResolution = DiffResolution.PENDING,
)

data class PendingToolApproval(
    val id: String = UUID.randomUUID().toString(),
    val toolName: String,
    val summary: String,
    val targetPathOrUrl: String,
    val isRisky: Boolean,
    val riskReason: String = "",
    val rawArgsJson: String = "{}",
)

data class AgentPlanProposal(
    val id: String = UUID.randomUUID().toString(),
    val summary: String,
    val steps: List<String>,
    val approved: Boolean = false,
    val rejected: Boolean = false,
)

data class AgentActionLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val toolName: String,
    val target: String,
    val outcome: String,
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: ChatRole,
    val text: String,
    val attachments: List<ChatAttachment> = emptyList(),
    val reasoningSummary: String? = null,
    val isStreaming: Boolean = false,
    val errorMessage: String? = null,
    val providerLabel: String? = null,
    val modelId: String? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val costEstimateUsd: Double = 0.0,
    val timelineSteps: List<AgentTimelineStep> = emptyList(),
    val checklist: List<AgentChecklistItem> = emptyList(),
    val fileDiffs: List<PendingFileDiff> = emptyList(),
    val planProposal: AgentPlanProposal? = null,
    val searchSources: List<com.example.chatspace.search.SearchSource> = emptyList(),
)

data class ChatWorkspace(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val rootPath: String,
    val isSystemMigrated: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class ChatThread(
    val id: String = UUID.randomUUID().toString(),
    val workspaceId: String,
    val title: String,
    val pinned: Boolean = false,
    val migratedFromConsole: Boolean = false,
    val sourceConsoleBranchId: String? = null,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val messages: List<ChatMessage> = emptyList(),
)

enum class ChatMode(val label: String, val description: String) {
    CHAT("Chat", "Conversation only — no file or system changes"),
    PLAN("Plan", "Shows a step-by-step plan and waits for your approval"),
    AGENT("Agent", "Runs workspace tools step-by-step, asking before risky actions"),
}

enum class ThinkingLevelOption(val label: String) {
    EASY("Easy"),
    MEDIUM("Medium"),
    HARD("Hard"),
}

data class ChatGenerationRequest(
    val messages: List<ChatMessage>,
    val systemPrompt: String? = null,
    val thinkingLevel: ThinkingLevelOption = ThinkingLevelOption.MEDIUM,
    val temperature: Double? = null,
    val maxOutputTokens: Int = 4096,
)

enum class ChatSpaceSection(val label: String) {
    CHATS("Chats"),
    PROJECTS("Projects"),
    CODE("Code"),
    IMAGE_STUDIO("Image Studio"),
    VIDEO_STUDIO("Video Studio"),
}

