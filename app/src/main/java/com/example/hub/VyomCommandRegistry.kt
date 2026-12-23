package com.example.hub

import org.json.JSONObject
import java.util.Locale

enum class VyomCommandTarget {
    MOBILE,
    PC,
    BOTH,
}

data class PendingPcConfirmation(
    val action: String,
    val params: JSONObject,
    val title: String,
    val message: String,
    val confirmLabel: String = "Confirm",
    val isDestructive: Boolean = false,
)

/**
 * Shared command registry for Mobile VYOM <-> PC VYOM routing, supported actions,
 * and safety confirmation metadata.
 */
object VyomCommandRegistry {

    private val BOTH_TARGET_REGEX = Regex(
        "\\b(?:on\\s+both|both\\s+devices|both\\s+pc\\s+and\\s+(?:phone|mobile)|both\\s+(?:phone|mobile)\\s+and\\s+pc|" +
            "(?:phone|mobile)\\s+and\\s+(?:my\\s+|the\\s+)?(?:pc|p\\.c\\.|computer|laptop|desktop)|" +
            "(?:pc|p\\.c\\.|computer|laptop|desktop)\\s+and\\s+(?:my\\s+|the\\s+)?(?:phone|mobile)|everywhere)\\b",
        RegexOption.IGNORE_CASE,
    )

    private val PC_TARGET_REGEX = Regex(
        "\\b(pc|p\\.c\\.|computer|laptop|desktop|windows|trinetra|vyom\\s*hub)(?!\\w)",
        RegexOption.IGNORE_CASE,
    )

    private val MEMORY_OR_IMPORTANT_SYNC_REGEX = Regex(
        "\\b(?:" +
            "remember(?:ing)?|" +
            "y+a+d\\s*r(?:a|e)?kh(?:na|o)?|" +
            "(?:it'?s|this\\s+is|very|super|really|quite)\\s+important|" +
            "important\\s+(?:note|info|information|hai|baat|task|thing|reminder)|" +
            "mark\\s+(?:this\\s+|it\\s+)?(?:as\\s+)?important|" +
            "(?:don'?t|never)\\s+forget|" +
            "bh+o+lna\\s+mat|" +
            "keep\\s+(?:this\\s+|that\\s+|it\\s+)?in\\s+mind|" +
            "note\\s+(?:this|that|it|down|kar\\s*lo)|" +
            "(?:take|make)\\s+a\\s+note|" +
            "(?:save|store)\\s+(?:this|that|it)(?:\\s+(?:to|in)\\s+memory)?|" +
            "(?:save|store)\\s+(?:to|in)\\s+memory|" +
            "(?:save|delete|remove|forget)\\s+(?:that\\s+|this\\s+)?memor(?:y|ies)|" +
            "(?:save|likh|rakh)\\s+kar\\s*lo|" +
            "memorize\\s+(?:this|that|it)|" +
            "recall(?:\\s+(?:memory|memories|what))?" +
            ")(?!\\w)",
        RegexOption.IGNORE_CASE,
    )

    val PC_ACTIONS: List<String> = listOf(
        "open_app",
        "open_url",
        "close_app",
        "media_control",
        "system_status",
        "show_notification",
        "speak",
        "copy_clipboard",
        "type_text",
        "hotkey",
        "screenshot",
        "list_running_apps",
        "open_folder",
        "search_files",
        "search_web",
        "lock_pc",
        "sleep",
        "shutdown",
        "ask_vyom",
        "agent_task",
        "agent_status",
        "cancel_agent_task",
        "scroll_mouse",
        "click_mouse",
        "move_mouse",
        "press_hotkey",
    )

    val MOBILE_ACTIONS: List<String> = listOf(
        "open_url",
        "open_app",
        "media_control",
        "set_timer",
        "set_alarm",
        "toggle_flashlight",
        "ring_phone",
        "take_note",
        "notify",
        "speak",
        "vibrate",
        "copy_clipboard",
        "open_intent",
        "device_status",
        "ask_vyom",
        "run_agent_goal",
        "agent_mission_status",
        "cancel_agent_goal",
    )

    val SENSITIVE_PC_ACTIONS: Set<String> = setOf(
        "lock_pc",
        "sleep",
        "shutdown",
        "restart",
        "close_app",
    )

    private val PC_SUFFIX_REGEX = Regex(
        "\\s+(?:on|in|to|for)\\s+(?:the\\s+|my\\s+)?(?:pc|p\\.c\\.|computer|laptop|desktop|windows)\\s*$",
        RegexOption.IGNORE_CASE,
    )

    private val PC_PREFIX_REGEX = Regex(
        "^(?:on|in)\\s+(?:the\\s+|my\\s+)?(?:pc|p\\.c\\.|computer|laptop|desktop|windows)[:\\s]+",
        RegexOption.IGNORE_CASE,
    )

    fun stripPcTargetAffixes(query: String): String {
        var clean = query.trim()
        clean = PC_SUFFIX_REGEX.replace(clean, "").trim()
        clean = PC_PREFIX_REGEX.replace(clean, "").trim()
        return clean
    }

    data class DirectPcAction(
        val action: String,
        val params: JSONObject,
        val summary: String,
        val badge: String,
    )

    /**
     * Parses direct, low-latency PC commands like:
     * - "scroll up on pc", "scroll down in pc", "scroll 5 down on pc"
     * - "click on pc", "left click on pc", "right click on pc", "double click on pc"
     * - "move mouse up on pc", "move cursor down on pc"
     * - "press enter on pc", "press alt tab on pc"
     */
    fun parseDirectPcAction(rawQuery: String): DirectPcAction? {
        val trimmed = rawQuery.trim()
        val target = parseCommandTarget(trimmed)
        if (target != VyomCommandTarget.PC && target != VyomCommandTarget.BOTH) {
            return null
        }
        val command = stripPcTargetAffixes(trimmed).lowercase(Locale.US)
        if (command.isEmpty()) return null

        // 1. Scroll commands
        val scrollMatch = Regex("""^(?:mouse\s+)?scroll(?:\s+page)?\s+(up|down|left|right)(?:\s+(\d+))?""").find(command)
            ?: Regex("""^scroll(?:\s+the\s+screen)?\s+(up|down|left|right)(?:\s+(\d+))?""").find(command)
        if (scrollMatch != null) {
            val dir = scrollMatch.groupValues[1]
            val count = scrollMatch.groupValues.getOrNull(2)?.toIntOrNull()?.coerceIn(1, 20) ?: 5
            val params = JSONObject().apply {
                put("direction", dir)
                put("amount", count)
            }
            return DirectPcAction(
                action = "scroll_mouse",
                params = params,
                summary = "Scrolled PC $dir.",
                badge = "PC · SCROLL ${dir.uppercase(Locale.US)}",
            )
        }

        // 2. Mouse Click commands
        if (command in setOf("click", "left click", "tap", "click mouse", "mouse click", "tap mouse")) {
            return DirectPcAction(
                action = "click_mouse",
                params = JSONObject().put("button", "left"),
                summary = "Clicked on PC.",
                badge = "PC · CLICK",
            )
        }
        if (command in setOf("right click", "right click mouse", "mouse right click")) {
            return DirectPcAction(
                action = "click_mouse",
                params = JSONObject().put("button", "right"),
                summary = "Right clicked on PC.",
                badge = "PC · RIGHT CLICK",
            )
        }
        if (command in setOf("double click", "double click mouse", "double tap")) {
            return DirectPcAction(
                action = "click_mouse",
                params = JSONObject().put("button", "double"),
                summary = "Double clicked on PC.",
                badge = "PC · DOUBLE CLICK",
            )
        }

        // 3. Mouse Movement commands
        val moveMatch = Regex("""^(?:move\s+(?:the\s+)?(?:mouse|cursor)\s+)(up|down|left|right)(?:\s+(\d+))?""").find(command)
        if (moveMatch != null) {
            val dir = moveMatch.groupValues[1]
            val distance = moveMatch.groupValues.getOrNull(2)?.toIntOrNull()?.coerceIn(10, 1000) ?: 100
            val (dx, dy) = when (dir) {
                "up" -> 0 to -distance
                "down" -> 0 to distance
                "left" -> -distance to 0
                "right" -> distance to 0
                else -> 0 to 0
            }
            val params = JSONObject().apply {
                put("dx", dx)
                put("dy", dy)
            }
            return DirectPcAction(
                action = "move_mouse",
                params = params,
                summary = "Moved mouse $dir on PC.",
                badge = "PC · MOVE ${dir.uppercase(Locale.US)}",
            )
        }

        // 4. Hotkeys
        val hotkeyMatch = Regex("""^(?:press|hit|type\s+hotkey)\s+(.+)""").find(command)
        if (hotkeyMatch != null) {
            val combo = hotkeyMatch.groupValues[1].trim().replace(" ", "+")
            return DirectPcAction(
                action = "hotkey",
                params = JSONObject().put("keys", combo),
                summary = "Pressed $combo on PC.",
                badge = "PC · $combo",
            )
        }

        return null
    }

    fun parseCommandTarget(query: String): VyomCommandTarget {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return VyomCommandTarget.MOBILE
        if (BOTH_TARGET_REGEX.containsMatchIn(trimmed)) return VyomCommandTarget.BOTH
        if (PC_TARGET_REGEX.containsMatchIn(trimmed)) return VyomCommandTarget.PC
        return VyomCommandTarget.MOBILE
    }

    fun isMemoryOrImportantTrigger(query: String): Boolean {
        val normalized = query.trim().replace('\u2019', '\'')
        if (normalized.isEmpty()) return false
        return MEMORY_OR_IMPORTANT_SYNC_REGEX.containsMatchIn(normalized)
    }

    /**
     * Selective backend sync policy:
     * Save/sync to Cloudflare vyom-hub ONLY for PC/both-device commands or
     * inputs carrying explicit memory/importance cues ("remember", "yaad rakhna",
     * "its important", "don't forget", "keep in mind", "note this", "save this", etc.).
     */
    fun shouldSyncToBackend(query: String): Boolean {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return false
        val target = parseCommandTarget(trimmed)
        if (target == VyomCommandTarget.PC || target == VyomCommandTarget.BOTH) return true
        return isMemoryOrImportantTrigger(trimmed)
    }

    fun isSensitiveAction(action: String): Boolean =
        action.trim().lowercase(Locale.US) in SENSITIVE_PC_ACTIONS

    fun buildConfirmation(action: String, params: JSONObject = JSONObject()): PendingPcConfirmation? {
        return when (action.trim().lowercase(Locale.US)) {
            "lock_pc" -> PendingPcConfirmation(
                action = "lock_pc",
                params = params,
                title = "Lock your PC?",
                message = "This will immediately lock your Windows desktop session.",
                confirmLabel = "Lock PC",
                isDestructive = false,
            )
            "sleep" -> PendingPcConfirmation(
                action = "sleep",
                params = params,
                title = "Put PC to sleep?",
                message = "This will suspend your PC and disconnect PC VYOM until it wakes up.",
                confirmLabel = "Sleep PC",
                isDestructive = true,
            )
            "shutdown" -> PendingPcConfirmation(
                action = "shutdown",
                params = params,
                title = "Shut down your PC?",
                message = "This will power off your PC. Any unsaved work on desktop apps may be lost.",
                confirmLabel = "Shut Down",
                isDestructive = true,
            )
            "restart" -> PendingPcConfirmation(
                action = "restart",
                params = params,
                title = "Restart your PC?",
                message = "This will reboot your PC. Any unsaved work on desktop apps may be lost.",
                confirmLabel = "Restart",
                isDestructive = true,
            )
            "close_app" -> {
                val appName = params.optString("name").trim().ifBlank { "this app" }
                PendingPcConfirmation(
                    action = "close_app",
                    params = params,
                    title = "Close $appName on PC?",
                    message = "This will close $appName on your PC. Unsaved changes inside it could be lost.",
                    confirmLabel = "Close App",
                    isDestructive = true,
                )
            }
            else -> null
        }
    }
}
