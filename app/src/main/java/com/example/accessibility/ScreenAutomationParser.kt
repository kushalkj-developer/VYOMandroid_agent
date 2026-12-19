package com.example.accessibility

import java.util.Locale

sealed interface ScreenAutomationCommand {
    data object ShowTapNumbers : ScreenAutomationCommand
    data object HideTapNumbers : ScreenAutomationCommand
    data class TapBadgeNumber(val number: Int, val longPress: Boolean = false) : ScreenAutomationCommand
    data class TapPosition(
        val position: ScreenPosition,
        val doubleTap: Boolean = false,
        val longPress: Boolean = false,
    ) : ScreenAutomationCommand
    data object DoubleTapCurrent : ScreenAutomationCommand
    data class TapTarget(
        val targetLabel: String,
        val longPress: Boolean = false,
        val doubleTap: Boolean = false,
    ) : ScreenAutomationCommand
    data class Scroll(
        val direction: ScrollDirection,
        val distanceOverride: ScrollDistance? = null,
    ) : ScreenAutomationCommand
    data class SearchAndSubmit(val query: String) : ScreenAutomationCommand
    data class TypeText(val text: String, val append: Boolean = false) : ScreenAutomationCommand
    data class TypeAndSend(val text: String, val append: Boolean = false) : ScreenAutomationCommand
    data object ClearText : ScreenAutomationCommand
    data object SubmitOrSend : ScreenAutomationCommand
    data class GlobalNav(val target: GlobalNavTarget) : ScreenAutomationCommand
}

enum class GlobalNavTarget(val label: String) {
    BACK("BACK"),
    HOME("HOME"),
    RECENTS("RECENTS"),
}

/**
 * Parses natural spoken & typed UI automation instructions into single or chained
 * accessibility actions (tapping, 4-way scrolling, number badges, voice typing, send, global nav).
 */
object ScreenAutomationParser {

    private val TAP_NUMBER_REGEX = Regex(
        """^(?:please\s+)?(?:tap|click|press|select|open|hit)(?:\s+on)?(?:\s+number|\s+#)?\s+(\d{1,2})[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val LONG_PRESS_NUMBER_REGEX = Regex(
        """^(?:please\s+)?(?:long\s+press|hold|press\s+and\s+hold)(?:\s+on)?(?:\s+number|\s+#)?\s+(\d{1,2})[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val DOUBLE_TAP_TARGET_REGEX = Regex(
        """^(?:please\s+)?double\s+(?:tap|click)(?:\s+on)?(?:\s+(.+?))?[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val LONG_PRESS_TARGET_REGEX = Regex(
        """^(?:please\s+)?(?:long\s+press|press\s+and\s+hold|hold)(?:\s+on)?\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val TAP_TARGET_REGEX = Regex(
        """^(?:please\s+)?(?:tap|click|press|hit|select)(?:\s+on)?\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SCROLL_TO_EDGE_REGEX = Regex(
        """^(?:please\s+)?(?:scroll|go|jump)\s+(?:all\s+the\s+way\s+)?to\s+(?:the\s+)?(top|bottom)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SCROLL_DIRECTION_REGEX = Regex(
        """^(?:please\s+)?(?:scroll|swipe|flick|page)\s+(up|down|left|right)(?:\s+(a\s+little|a\s+bit|slightly|short|full|all\s+the\s+way|more))?[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val SEARCH_FOR_REGEX = Regex(
        """^(?:please\s+)?search(?:\s+(?:for|about))?\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val TYPE_AND_SEND_REGEX = Regex(
        """^(?:please\s+)?(?:type|write|enter|input|dictate)\s+(.+?)\s+and\s+(?:send|submit|press\s+send)(?:\s+it)?[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val TYPE_REGEX = Regex(
        """^(?:please\s+)?(?:type|write|enter|input|dictate)\s+(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )
    private val ADD_TEXT_REGEX = Regex(
        """^(?:please\s+)?add\s+(?:more\s+text\s+)?(.+?)[.!?]*$""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(rawInput: String): ScreenAutomationCommand? {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return null
        val norm = trimmed.lowercase(Locale.US)
            .replace(Regex("""[^\w\s#]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        // 1. Global system actions
        when (norm) {
            "go back", "navigate back", "press back", "back button" ->
                return ScreenAutomationCommand.GlobalNav(GlobalNavTarget.BACK)
            "go home", "home screen", "go to home screen", "press home" ->
                return ScreenAutomationCommand.GlobalNav(GlobalNavTarget.HOME)
            "open recents", "show recents", "recent apps", "open recent apps", "app switcher" ->
                return ScreenAutomationCommand.GlobalNav(GlobalNavTarget.RECENTS)
        }

        // 2. Numbered HUD Overlay show/hide
        if (norm in setOf("show numbers", "show number badges", "show tap grid", "show grid", "show tap numbers", "tap numbers")) {
            return ScreenAutomationCommand.ShowTapNumbers
        }
        if (norm in setOf("hide numbers", "hide number badges", "hide tap grid", "hide grid", "close numbers", "dismiss numbers")) {
            return ScreenAutomationCommand.HideTapNumbers
        }

        // 3. Numbered badge selection: "Long press 3", "Tap 5"
        LONG_PRESS_NUMBER_REGEX.find(trimmed)?.let { m ->
            val n = m.groupValues[1].toIntOrNull()
            if (n != null && n in 1..99) {
                return ScreenAutomationCommand.TapBadgeNumber(n, longPress = true)
            }
        }
        TAP_NUMBER_REGEX.find(trimmed)?.let { m ->
            val n = m.groupValues[1].toIntOrNull()
            if (n != null && n in 1..99) {
                return ScreenAutomationCommand.TapBadgeNumber(n, longPress = false)
            }
        }

        // 4. Send / Submit shortcuts
        if (norm in setOf("send", "press send", "hit send", "tap send", "click send", "submit", "press submit", "hit submit")) {
            return ScreenAutomationCommand.SubmitOrSend
        }

        // 5. Clear text
        if (norm in setOf("clear text", "clear field", "clear input", "erase text", "delete text")) {
            return ScreenAutomationCommand.ClearText
        }

        // 6. Scrolling ("Scroll down a little", "Scroll to top", "Swipe left")
        SCROLL_TO_EDGE_REGEX.find(trimmed)?.let { m ->
            val edge = m.groupValues[1].lowercase(Locale.US)
            val dir = if (edge == "top") ScrollDirection.UP else ScrollDirection.DOWN
            return ScreenAutomationCommand.Scroll(dir, ScrollDistance.FULL)
        }
        SCROLL_DIRECTION_REGEX.find(trimmed)?.let { m ->
            val dirStr = m.groupValues[1].uppercase(Locale.US)
            val dir = ScrollDirection.entries.firstOrNull { it.name == dirStr } ?: return@let
            val mod = m.groupValues[2].trim().lowercase(Locale.US)
            val dist = when {
                mod.contains("little") || mod.contains("bit") || mod.contains("slight") || mod == "short" ->
                    ScrollDistance.SHORT
                mod.contains("full") || mod.contains("all the way") ->
                    ScrollDistance.FULL
                else -> null
            }
            return ScreenAutomationCommand.Scroll(dir, dist)
        }

        // 7. Chained Search / Type & Send / Voice Typing
        // Note: "Search my emails" / "Search Drive" / "Search flights" are handled earlier by VoiceDeviceCommandHandler.
        SEARCH_FOR_REGEX.find(trimmed)?.let { m ->
            val query = m.groupValues[1].trim().trimEnd('.', '!', '?')
            if (query.isNotEmpty() && !norm.startsWith("search my ") && !norm.startsWith("search drive")) {
                return ScreenAutomationCommand.SearchAndSubmit(query)
            }
        }
        TYPE_AND_SEND_REGEX.find(trimmed)?.let { m ->
            val body = m.groupValues[1].trim()
            if (body.isNotEmpty()) {
                return ScreenAutomationCommand.TypeAndSend(body, append = false)
            }
        }
        TYPE_REGEX.find(trimmed)?.let { m ->
            val body = m.groupValues[1].trim()
            if (body.isNotEmpty()) {
                return ScreenAutomationCommand.TypeText(body, append = false)
            }
        }
        ADD_TEXT_REGEX.find(trimmed)?.let { m ->
            val body = m.groupValues[1].trim()
            val lower = body.lowercase(Locale.US)
            if (body.isNotEmpty() &&
                !lower.contains("to my shopping") &&
                !lower.contains("to shopping") &&
                !lower.contains("task") &&
                !lower.contains("calendar") &&
                !lower.contains("reminder") &&
                !lower.contains("note")
            ) {
                return ScreenAutomationCommand.TypeText(body, append = true)
            }
        }

        // 8. Double tap / Long press / Tap positions or labels
        DOUBLE_TAP_TARGET_REGEX.find(trimmed)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isEmpty()) return ScreenAutomationCommand.DoubleTapCurrent
            parseScreenPosition(target)?.let { pos ->
                return ScreenAutomationCommand.TapPosition(pos, doubleTap = true, longPress = false)
            }
            return ScreenAutomationCommand.TapTarget(target, doubleTap = true)
        }
        LONG_PRESS_TARGET_REGEX.find(trimmed)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) {
                parseScreenPosition(target)?.let { pos ->
                    return ScreenAutomationCommand.TapPosition(pos, longPress = true)
                }
                return ScreenAutomationCommand.TapTarget(target, longPress = true)
            }
        }
        TAP_TARGET_REGEX.find(trimmed)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotEmpty()) {
                parseScreenPosition(target)?.let { pos ->
                    return ScreenAutomationCommand.TapPosition(pos)
                }
                return ScreenAutomationCommand.TapTarget(target)
            }
        }

        return null
    }

    fun parseScreenPosition(raw: String): ScreenPosition? {
        return when (AccessibilityNodeMatcher.normalize(raw)) {
            "center", "middle", "screen center", "the center" -> ScreenPosition.CENTER
            "top", "top center", "the top" -> ScreenPosition.TOP
            "bottom", "bottom center", "the bottom" -> ScreenPosition.BOTTOM
            "top left", "upper left" -> ScreenPosition.TOP_LEFT
            "top right", "upper right" -> ScreenPosition.TOP_RIGHT
            "bottom left", "lower left" -> ScreenPosition.BOTTOM_LEFT
            "bottom right", "lower right" -> ScreenPosition.BOTTOM_RIGHT
            else -> null
        }
    }
}
