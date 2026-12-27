package com.example.agent

/**
 * Structured action vocabulary produced by the Gemini planner inside the
 * Universal Vision Agent closed loop (Observe -> Plan -> Act -> Verify).
 */
enum class AgentActionType(val wireName: String, val badgeLabel: String) {
    TAP_NODE("tap_node", "TAP NODE"),
    TAP_XY("tap_xy", "TAP"),
    DOUBLE_TAP_XY("double_tap_xy", "DOUBLE TAP"),
    LONG_PRESS_XY("long_press_xy", "LONG PRESS"),
    TYPE_TEXT("type_text", "TYPE TEXT"),
    SCROLL("scroll", "SCROLL"),
    OPEN_APP("open_app", "OPEN APP"),
    GLOBAL_NAV("global_nav", "NAV"),
    WAIT("wait", "WAIT"),
    DELEGATE_PC("delegate_pc", "PC HANDOFF"),
    ASK_USER("ask_user", "ASK USER"),
    DONE("done", "DONE"),
    FAIL("fail", "FAILED"),
    ;

    companion object {
        fun fromWireName(raw: String): AgentActionType? {
            val norm = raw.trim().lowercase().replace('-', '_').replace(' ', '_')
            return entries.firstOrNull { it.wireName == norm } ?: when (norm) {
                "tap", "click", "click_node", "press" -> TAP_NODE
                "tap_coord", "tap_coords", "click_xy" -> TAP_XY
                "double_tap", "double_click" -> DOUBLE_TAP_XY
                "long_press", "hold" -> LONG_PRESS_XY
                "type", "input", "enter_text", "write" -> TYPE_TEXT
                "swipe", "scroll_screen" -> SCROLL
                "launch_app", "open", "launch" -> OPEN_APP
                "back", "home", "recents", "nav", "global" -> GLOBAL_NAV
                "sleep", "pause" -> WAIT
                "pc", "pc_action", "run_pc", "pc_command" -> DELEGATE_PC
                "ask", "clarify", "confirm" -> ASK_USER
                "finish", "complete", "completed", "success" -> DONE
                "error", "abort", "failed" -> FAIL
                else -> null
            }
        }
    }
}

enum class AgentRiskLevel {
    LOW,
    HIGH_RISK,
}

enum class AgentMissionStatus(val label: String) {
    IDLE("IDLE"),
    OBSERVING("OBSERVING"),
    PLANNING("PLANNING"),
    ACTING("ACTING"),
    VERIFYING("VERIFYING"),
    AWAITING_CONFIRMATION("CONFIRM?"),
    AWAITING_USER_INPUT("INPUT?"),
    WAITING_PC("PC HUB"),
    COMPLETED("COMPLETE"),
    FAILED("FAILED"),
    ABORTED("ABORTED"),
    ;

    val isActive: Boolean
        get() = this == OBSERVING ||
            this == PLANNING ||
            this == ACTING ||
            this == VERIFYING ||
            this == AWAITING_CONFIRMATION ||
            this == AWAITING_USER_INPUT ||
            this == WAITING_PC
}

data class AgentPlannedStep(
    val action: AgentActionType,
    val targetLabel: String = "",
    val nodeId: String = "",
    val normalizedX: Int? = null,
    val normalizedY: Int? = null,
    val text: String = "",
    val appendText: Boolean = false,
    val submit: Boolean = false,
    val direction: String = "DOWN",
    val navTarget: String = "BACK",
    val appName: String = "",
    val waitMs: Long = 500L,
    val pcAction: String = "",
    val pcParamsJson: String = "{}",
    val reasoning: String = "",
    val badge: String = "",
    val messageToUser: String = "",
    val declaredRisk: AgentRiskLevel = AgentRiskLevel.LOW,
    val expectedNodeHash: String = "",
)

data class AgentDraftSpec(
    val actionType: String = "",
    val appName: String = "",
    val expectedTarget: String = "",
    val draftText: String = "",
    val requirePermissionBeforeSubmit: Boolean = false,
) {
    val hasDraftProtocol: Boolean
        get() = expectedTarget.isNotBlank() || draftText.isNotBlank() || requirePermissionBeforeSubmit
}

data class AgentStepLogEntry(
    val stepNumber: Int,
    val actionLabel: String,
    val targetSummary: String,
    val outcome: String,
    val screenChanged: Boolean,
    val timestampMs: Long = System.currentTimeMillis(),
    val observeMs: Long = 0L,
    val planMs: Long = 0L,
    val actMs: Long = 0L,
    val settleMs: Long = 0L,
    val visionUsed: Boolean = false,
    val batchSize: Int = 1,
    val recipeHit: Boolean = false,
)

data class AgentMissionState(
    val status: AgentMissionStatus = AgentMissionStatus.IDLE,
    val missionId: String = "",
    val goal: String = "",
    val currentStep: Int = 0,
    val maxSteps: Int = 8,
    val currentBadge: String = "",
    val lastThought: String = "",
    val activePackage: String = "",
    val stepLog: List<AgentStepLogEntry> = emptyList(),
    val pendingConfirmationPrompt: String? = null,
    val pendingPermissionApp: String = "",
    val pendingPermissionTarget: String = "",
    val pendingPermissionContent: String = "",
    val pendingUserQuestion: String? = null,
    val lastSummary: String = "",
    val lastError: String = "",
    val isPcInitiated: Boolean = false,
    val verifiedSuccess: Boolean = true,
    val verificationNote: String = "",
    val startedAtMs: Long = 0L,
    val finishedAtMs: Long = 0L,
    val recipeUsed: Boolean = false,
) {
    val isRunning: Boolean get() = status.isActive

    val totalDurationMs: Long
        get() = if (startedAtMs > 0L && finishedAtMs >= startedAtMs) finishedAtMs - startedAtMs else 0L

    val totalVisionSteps: Int
        get() = stepLog.count { it.visionUsed }

    val zeroLlmSteps: Int
        get() = stepLog.count { it.recipeHit }

    val averagePlanMs: Long
        get() {
            val planned = stepLog.filter { it.planMs > 0L }
            return if (planned.isEmpty()) 0L else planned.sumOf { it.planMs } / planned.size
        }

    fun toStatusSummary(): String {
        return when (status) {
            AgentMissionStatus.IDLE -> "No active agent mission."
            AgentMissionStatus.COMPLETED -> lastSummary.ifBlank { "Mission completed in $currentStep step(s)." }
            AgentMissionStatus.FAILED -> lastError.ifBlank { lastSummary.ifBlank { "Mission failed." } }
            AgentMissionStatus.ABORTED -> lastSummary.ifBlank { "Mission aborted." }
            AgentMissionStatus.AWAITING_CONFIRMATION -> pendingConfirmationPrompt ?: "Waiting for high-risk confirmation."
            AgentMissionStatus.AWAITING_USER_INPUT -> pendingUserQuestion ?: "Waiting for your reply."
            AgentMissionStatus.WAITING_PC -> "Waiting for PC VYOM at step $currentStep/$maxSteps."
            else -> "${status.label} · Step $currentStep/$maxSteps · ${currentBadge.ifBlank { goal.take(36) }}"
        }
    }
}

enum class AgentScreenKind {
    APP,
    PERMISSION_DIALOG,
    POPUP_OVERLAY,
    LOGIN_WALL,
    EMPTY_SPLASH,
}

data class AgentObservationNode(
    val id: String,
    val label: String,
    val resourceId: String = "",
    val className: String = "",
    val centerX: Int = 0,
    val centerY: Int = 0,
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val isPassword: Boolean = false,
    val focused: Boolean = false,
    val inViewport: Boolean = true,
    val nearSearchIcon: Boolean = false,
    val nodeHash: String = "",
)

data class AgentObservationSnapshot(
    val packageName: String,
    val screenWidth: Int,
    val screenHeight: Int,
    val nodes: List<AgentObservationNode>,
    val hasScreenshot: Boolean = false,
    val keyboardVisible: Boolean = false,
    val screenKind: AgentScreenKind = AgentScreenKind.APP,
    val popupDismissLabel: String = "",
    val screenshotThrottled: Boolean = false,
    val snapshotHash: String = "",
) {
    val uiSignature: String
        get() = AgentSafetyGuard.buildUiSignature(packageName, nodes)

    val effectiveSnapshotHash: String
        get() = if (snapshotHash.isNotBlank()) snapshotHash else {
            val key = "$packageName:${screenWidth}x$screenHeight:${nodes.joinToString(";") { it.nodeHash }}"
            var h = 1125899906842597L
            for (ch in key) {
                h = 31L * h + ch.code
            }
            (h and 0xFFFFFFFFFFFFL).toString(16)
        }
}

data class AgentActionExecResult(
    val success: Boolean,
    val outcomeSummary: String,
    val usedFallback: Boolean = false,
)

data class AgentPcDelegateResult(
    val ok: Boolean,
    val summary: String,
)
