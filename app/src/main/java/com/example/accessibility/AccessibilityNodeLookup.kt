package com.example.accessibility

import java.util.Locale
import kotlin.math.abs

enum class ScrollDirection(val label: String) {
    UP("UP"),
    DOWN("DOWN"),
    LEFT("LEFT"),
    RIGHT("RIGHT"),
}

enum class ScrollDistance(val label: String, val sweepFraction: Float) {
    SHORT("Short", 0.28f),
    NORMAL("Normal", 0.55f),
    FULL("Full Page", 0.85f),
}

enum class ScreenPosition(val label: String) {
    CENTER("CENTER"),
    TOP("TOP"),
    BOTTOM("BOTTOM"),
    TOP_LEFT("TOP LEFT"),
    TOP_RIGHT("TOP RIGHT"),
    BOTTOM_LEFT("BOTTOM LEFT"),
    BOTTOM_RIGHT("BOTTOM RIGHT"),
    ;

    fun resolveCoordinates(screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        val w = screenWidth.coerceAtLeast(100)
        val h = screenHeight.coerceAtLeast(100)
        return when (this) {
            CENTER -> (w * 0.50f).toInt() to (h * 0.50f).toInt()
            TOP -> (w * 0.50f).toInt() to (h * 0.16f).toInt()
            BOTTOM -> (w * 0.50f).toInt() to (h * 0.84f).toInt()
            TOP_LEFT -> (w * 0.18f).toInt() to (h * 0.16f).toInt()
            TOP_RIGHT -> (w * 0.82f).toInt() to (h * 0.16f).toInt()
            BOTTOM_LEFT -> (w * 0.18f).toInt() to (h * 0.84f).toInt()
            BOTTOM_RIGHT -> (w * 0.82f).toInt() to (h * 0.84f).toInt()
        }
    }
}

data class UiNodeSnapshot(
    val id: String,
    val text: String = "",
    val contentDescription: String = "",
    val viewIdResourceName: String = "",
    val className: String = "",
    val hintText: String = "",
    val boundsLeft: Int = 0,
    val boundsTop: Int = 0,
    val boundsRight: Int = 0,
    val boundsBottom: Int = 0,
    val clickable: Boolean = false,
    val editable: Boolean = false,
    val scrollable: Boolean = false,
    val isPassword: Boolean = false,
    val focused: Boolean = false,
    val parentClickable: Boolean = false,
    val nearSearchIcon: Boolean = false,
    val nodeHash: String = "",
) {
    val centerX: Int get() = (boundsLeft + boundsRight) / 2
    val centerY: Int get() = (boundsTop + boundsBottom) / 2
    val width: Int get() = (boundsRight - boundsLeft).coerceAtLeast(0)
    val height: Int get() = (boundsBottom - boundsTop).coerceAtLeast(0)
    val isInteractive: Boolean get() = clickable || parentClickable || editable

    val primaryLabel: String
        get() = text.trim()
            .ifEmpty { contentDescription.trim() }
            .ifEmpty { hintText.trim() }

    val effectiveHash: String
        get() = if (nodeHash.isNotBlank()) nodeHash else computeHash(
            id = id,
            res = viewIdResourceName,
            bounds = "$boundsLeft,$boundsTop,$boundsRight,$boundsBottom",
            flags = "${clickable || parentClickable},$editable,$scrollable,$focused",
            label = primaryLabel,
        )

    companion object {
        fun computeHash(id: String, res: String, bounds: String, flags: String, label: String): String {
            val sig = "$id|$res|$bounds|$flags|$label"
            var h = 1125899906842597L
            for (ch in sig) {
                h = 31L * h + ch.code
            }
            return (h and 0xFFFFFFFFFFFFL).toString(16)
        }

        /**
         * Resolves [target] against a freshly collected tree snapshot.
         * Refuses to return a node whose ID was reused after a DOM shift or whose hash changed.
         */
        fun resolveVerifiedNodeForTap(
            target: UiNodeSnapshot,
            freshSnapshots: List<UiNodeSnapshot>,
        ): UiNodeSnapshot? {
            val byId = freshSnapshots.firstOrNull { it.id == target.id } ?: return null
            if (target.nodeHash.isNotBlank()) {
                return if (byId.effectiveHash == target.effectiveHash) byId else null
            }
            val expectedLabel = target.primaryLabel
            val actualLabel = byId.primaryLabel
            val labelMatches = expectedLabel.isEmpty() || actualLabel.equals(expectedLabel, ignoreCase = true)
            val resMatches = target.viewIdResourceName.isEmpty() ||
                byId.viewIdResourceName == target.viewIdResourceName
            return if (labelMatches && resMatches) byId else null
        }
    }
}

/**
 * Thrown or reported when a target node's cryptographic hash changed between observation and execution.
 */
class StaleNodeAccessException(
    val nodeId: String,
    val expectedHash: String,
    val actualHash: String?,
    message: String = "Stale node access on '$nodeId': expected hash '$expectedHash' but found '$actualHash'",
) : IllegalStateException(message)

data class NumberedOverlayBadge(
    val number: Int,
    val label: String,
    val centerX: Int,
    val centerY: Int,
    val width: Int,
    val height: Int,
)

data class TapHighlightPulse(
    val x: Int,
    val y: Int,
    val endX: Int? = null,
    val endY: Int? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
)

data class PendingSendConfirmation(
    val messagePreview: String? = null,
    val onConfirm: () -> Unit,
)

/**
 * Pure JVM node-matching & numbered-overlay computation engine over UiNodeSnapshots.
 * Shared by ZioAccessibilityService and Robolectric unit tests.
 */
object AccessibilityNodeMatcher {

    private val SEARCH_HINTS = listOf("search", "find", "query", "lookup", "filter")
    private val SUBMIT_LABELS = listOf("send", "search", "submit", "post", "go", "done", "reply")
    private val SENSITIVE_HINTS = listOf("password", "passcode", "pin code", "cvv", "security code", "secret")

    fun normalize(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("""[^\w\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun isSensitivePasswordField(node: UiNodeSnapshot): Boolean {
        if (node.isPassword) return true
        val combined = "${node.hintText} ${node.contentDescription} ${node.viewIdResourceName}".lowercase(Locale.US)
        return SENSITIVE_HINTS.any { combined.contains(it) }
    }

    fun findSearchInput(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        val visible = nodes.filter { it.width > 0 && it.height > 0 }
        var bestNode: UiNodeSnapshot? = null
        var bestScore = Int.MIN_VALUE

        for (node in visible) {
            val idLower = node.viewIdResourceName.lowercase(Locale.US)
            val labelLower = "${node.hintText} ${node.contentDescription} ${node.text}".lowercase(Locale.US)
            val isEditClass = node.className.contains("EditText", ignoreCase = true) ||
                node.className.contains("AutoComplete", ignoreCase = true)
            val isEditable = node.editable || isEditClass

            var score = 0
            if (isEditable) score += 60
            if (node.clickable || node.parentClickable) score += 20
            if (SEARCH_HINTS.any { idLower.contains(it) }) score += 85
            if (SEARCH_HINTS.any { labelLower.contains(it) }) score += 80
            if (node.nearSearchIcon && isEditable) score += 70
            if (node.focused && isEditable) score += 15

            val looksLikeSearchWidget = isEditable ||
                SEARCH_HINTS.any { idLower.contains(it) || labelLower.contains(it) }
            if (looksLikeSearchWidget && score > bestScore && score >= 80) {
                bestScore = score
                bestNode = node
            }
        }
        return bestNode
    }

    fun findEditableInput(nodes: List<UiNodeSnapshot>, preferFocused: Boolean = true): UiNodeSnapshot? {
        val editables = nodes.filter {
            (it.editable || it.className.contains("EditText", ignoreCase = true)) &&
                it.width > 0 && it.height > 0
        }
        if (editables.isEmpty()) return null
        if (preferFocused) {
            editables.firstOrNull { it.focused }?.let { return it }
        }
        // Prefer lower-half / non-search composer fields when multiple inputs exist
        return editables.maxByOrNull { node ->
            val bottomBias = node.centerY / 100
            val nonSearchBoost = if (node.viewIdResourceName.contains("message", ignoreCase = true) ||
                node.viewIdResourceName.contains("input", ignoreCase = true) ||
                node.viewIdResourceName.contains("chat", ignoreCase = true) ||
                node.hintText.contains("message", ignoreCase = true)
            ) 40 else 0
            bottomBias + nonSearchBoost
        }
    }

    fun findEditableNearPoint(
        nodes: List<UiNodeSnapshot>,
        x: Int,
        y: Int,
    ): UiNodeSnapshot? {
        val editables = nodes.filter {
            (it.editable || it.className.contains("EditText", ignoreCase = true)) &&
                it.width > 0 && it.height > 0
        }
        if (editables.isEmpty()) return null
        val containing = editables.firstOrNull { node ->
            x in node.boundsLeft..node.boundsRight && y in node.boundsTop..node.boundsBottom
        }
        if (containing != null) return containing

        val focused = editables.firstOrNull { it.focused }
        val closest = editables.minByOrNull { node ->
            val dx = abs(node.centerX - x)
            val dy = abs(node.centerY - y)
            dx + dy
        }
        return if (closest != null) {
            val dist = abs(closest.centerX - x) + abs(closest.centerY - y)
            if (dist <= 260 || focused == null) closest else focused
        } else {
            focused
        }
    }

    fun findClickableMatch(nodes: List<UiNodeSnapshot>, rawQuery: String): UiNodeSnapshot? {
        val cleanQuery = normalize(rawQuery)
        if (cleanQuery.isEmpty()) return null
        val queryTokens = cleanQuery.split(' ').filter { it.length >= 2 }.toSet()

        var best: UiNodeSnapshot? = null
        var bestScore = 0

        for (node in nodes) {
            if (node.width <= 0 || node.height <= 0) continue
            val candidates = listOf(
                normalize(node.text),
                normalize(node.contentDescription),
                normalize(node.hintText),
                normalize(node.viewIdResourceName.substringAfterLast('/')),
            ).filter { it.isNotEmpty() }
            if (candidates.isEmpty()) continue

            var fieldScore = 0
            for (cand in candidates) {
                val s = when {
                    cand == cleanQuery -> 120
                    cand.startsWith(cleanQuery) -> 95
                    cand.contains(cleanQuery) -> 80
                    cleanQuery.contains(cand) && cand.length >= 3 -> 65
                    queryTokens.isNotEmpty() -> {
                        val candTokens = cand.split(' ').toSet()
                        val overlap = queryTokens.count { qt -> candTokens.any { it.contains(qt) || qt.contains(it) } }
                        if (overlap > 0) overlap * 32 else 0
                    }
                    else -> 0
                }
                if (s > fieldScore) fieldScore = s
            }
            if (fieldScore == 0) continue

            val interactiveBoost = when {
                node.clickable -> 35
                node.parentClickable -> 28
                node.editable -> 20
                else -> 0
            }
            val total = fieldScore + interactiveBoost
            if (total > bestScore) {
                bestScore = total
                best = node
            }
        }
        return if (bestScore >= 55) best else null
    }

    fun findSubmitButton(nodes: List<UiNodeSnapshot>): UiNodeSnapshot? {
        var best: UiNodeSnapshot? = null
        var bestScore = 0
        for (node in nodes) {
            if (node.width <= 0 || node.height <= 0) continue
            if (!node.isInteractive && !node.className.contains("Button", ignoreCase = true)) continue
            val textNorm = normalize(node.text)
            val descNorm = normalize(node.contentDescription)
            val idNorm = normalize(node.viewIdResourceName.substringAfterLast('/'))

            var score = 0
            for (lbl in SUBMIT_LABELS) {
                if (textNorm == lbl || descNorm == lbl) score = maxOf(score, 120)
                else if (descNorm.contains(lbl) || idNorm.contains(lbl)) score = maxOf(score, 90)
                else if (textNorm.contains(lbl)) score = maxOf(score, 80)
            }
            if (score > 0 && (node.clickable || node.parentClickable)) score += 25
            if (score > bestScore) {
                bestScore = score
                best = node
            }
        }
        return best
    }

    fun collectNumberedBadges(
        nodes: List<UiNodeSnapshot>,
        screenWidth: Int,
        screenHeight: Int,
        maxBadges: Int = 32,
    ): List<NumberedOverlayBadge> {
        val interactive = nodes.filter { node ->
            node.isInteractive &&
                node.width >= 18 &&
                node.height >= 18 &&
                node.centerX in 4 until (screenWidth - 4).coerceAtLeast(10) &&
                node.centerY in 4 until (screenHeight - 4).coerceAtLeast(10)
        }.sortedWith(compareBy<UiNodeSnapshot> { it.centerY / 48 }.thenBy { it.centerX })

        val kept = mutableListOf<UiNodeSnapshot>()
        for (candidate in interactive) {
            val overlapsExisting = kept.any { prev ->
                abs(prev.centerX - candidate.centerX) < 36 && abs(prev.centerY - candidate.centerY) < 36
            }
            if (!overlapsExisting) {
                kept.add(candidate)
                if (kept.size >= maxBadges) break
            }
        }
        return kept.mapIndexed { idx, node ->
            NumberedOverlayBadge(
                number = idx + 1,
                label = node.primaryLabel.take(36),
                centerX = node.centerX,
                centerY = node.centerY,
                width = node.width,
                height = node.height,
            )
        }
    }
}
