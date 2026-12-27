package com.example.accessibility

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.example.system.EverydayDeviceActions
import com.example.voice.AssistantRuntimeContext
import com.example.voice.JarvisAssistantRepository
import com.example.voice.JarvisSettings
import com.example.voice.SmartPromptRouter
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Locale

data class AutomationExecutionResult(
    val spokenMessage: String,
    val stepBanner: String = "",
    val requiresSendConfirmation: Boolean = false,
    val pendingConfirmAction: (() -> Unit)? = null,
    val pendingConfirmMessage: String? = null,
)

/**
 * Executes single and chained UI automation instructions via ZioAccessibilityService,
 * enforcing safety guardrails and optional Gemini Vision coordinate fallback.
 */
class ScreenAutomationExecutor(
    private val context: Context,
    private val assistantRepo: JarvisAssistantRepository,
) {

    fun openAccessibilitySettingsIntent(): Intent {
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun execute(
        command: ScreenAutomationCommand,
        settings: JarvisSettings,
        isEffectivelyOffline: Boolean,
        runtimeContext: AssistantRuntimeContext,
        onConfirmedSendFinished: (AutomationExecutionResult) -> Unit = {},
    ): AutomationExecutionResult {
        if (!settings.screenControlEnabled) {
            if (command is ScreenAutomationCommand.SearchAndSubmit) {
                val ok = EverydayDeviceActions.openWebSearch(context, command.query)
                return AutomationExecutionResult(
                    spokenMessage = if (ok) "Searching the web for ${command.query}." else "Unable to open web search.",
                    stepBanner = if (ok) "WEB SEARCH" else "SEARCH FAILED",
                )
            }
            return AutomationExecutionResult(
                spokenMessage = "Screen control, gestures, and voice typing are disabled in Voice Skills and Controls.",
                stepBanner = "SCREEN CONTROL OFF",
            )
        }

        val service = ScreenControlBus.currentService()
        if (service == null) {
            if (command is ScreenAutomationCommand.SearchAndSubmit) {
                val ok = EverydayDeviceActions.openWebSearch(context, command.query)
                return AutomationExecutionResult(
                    spokenMessage = if (ok) "Searching the web for ${command.query}." else "Unable to open web search.",
                    stepBanner = if (ok) "WEB SEARCH" else "SEARCH FAILED",
                )
            }
            return AutomationExecutionResult(
                spokenMessage = "Enable VYOM Screen Control in Android Accessibility Settings to use hands-free taps, scrolling, and voice typing.",
                stepBanner = "ACCESSIBILITY REQUIRED",
            )
        }

        val showHighlight = settings.showTapHighlight
        val autoHide = settings.autoHideNumberBadges

        return when (command) {
            ScreenAutomationCommand.ShowTapNumbers -> {
                ScreenControlBus.publishStep("SCANNING TARGETS")
                val out = service.showNumberBadges()
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            ScreenAutomationCommand.HideTapNumbers -> {
                val out = service.hideNumberBadges()
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            is ScreenAutomationCommand.TapBadgeNumber -> {
                val step = if (command.longPress) "LONG PRESSING #${command.number}" else "TAPPING #${command.number}"
                ScreenControlBus.publishStep(step)
                val out = service.tapNumberBadge(
                    number = command.number,
                    longPress = command.longPress,
                    autoHide = autoHide,
                    showHighlight = showHighlight,
                )
                ScreenControlBus.publishStep(out.stepTag.ifEmpty { step })
                AutomationExecutionResult(out.message, out.stepTag)
            }

            is ScreenAutomationCommand.TapPosition -> {
                val out = service.tapPosition(
                    pos = command.position,
                    doubleTap = command.doubleTap,
                    longPress = command.longPress,
                    showHighlight = showHighlight,
                )
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            ScreenAutomationCommand.DoubleTapCurrent -> {
                val out = service.tapPosition(ScreenPosition.CENTER, doubleTap = true, showHighlight = showHighlight)
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            is ScreenAutomationCommand.TapTarget -> {
                val verb = when {
                    command.doubleTap -> "DOUBLE TAPPING"
                    command.longPress -> "LONG PRESS"
                    else -> "TAPPING"
                }
                ScreenControlBus.publishStep("$verb ${command.targetLabel.uppercase(Locale.US)}")
                val out = service.tapNode(
                    targetLabel = command.targetLabel,
                    longPress = command.longPress,
                    doubleTap = command.doubleTap,
                    showHighlight = showHighlight,
                )
                if (out.success) {
                    ScreenControlBus.publishStep(out.stepTag)
                    return AutomationExecutionResult(out.message, out.stepTag)
                }
                if (out.needsVisionFallback && settings.visionEnabled && !isEffectivelyOffline) {
                    ScreenControlBus.publishStep("VISION LOCATING ${command.targetLabel.uppercase(Locale.US)}")
                    val visionTap = tryVisionFallbackTap(
                        service = service,
                        targetLabel = command.targetLabel,
                        longPress = command.longPress,
                        doubleTap = command.doubleTap,
                        showHighlight = showHighlight,
                        runtimeContext = runtimeContext,
                    )
                    if (visionTap != null) {
                        ScreenControlBus.publishStep(visionTap.stepBanner)
                        return visionTap
                    }
                }
                ScreenControlBus.publishStep("TARGET NOT FOUND")
                AutomationExecutionResult(out.message, "TARGET NOT FOUND")
            }

            is ScreenAutomationCommand.Scroll -> {
                val dist = command.distanceOverride ?: settings.scrollSpeedDistance
                val step = "SCROLLING ${command.direction.label}"
                ScreenControlBus.publishStep(step)
                val out = service.scrollScreen(command.direction, dist, showHighlight = showHighlight)
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            ScreenAutomationCommand.ClearText -> {
                ScreenControlBus.publishStep("CLEARING TEXT")
                val out = service.typeText("", append = false, clearOnly = true, showHighlight = showHighlight)
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            ScreenAutomationCommand.SelectAll -> {
                ScreenControlBus.publishStep("SELECTING ALL")
                val out = service.selectAllInFocusedField(showHighlight = showHighlight)
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            ScreenAutomationCommand.CopyText -> {
                ScreenControlBus.publishStep("COPYING TEXT")
                val out = service.copyFocusedText(showHighlight = showHighlight)
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            ScreenAutomationCommand.PasteText -> {
                ScreenControlBus.publishStep("PASTING TEXT")
                val out = service.pasteIntoFocusedField(showHighlight = showHighlight)
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            ScreenAutomationCommand.DeleteLastSentence -> {
                ScreenControlBus.publishStep("DELETING SENTENCE")
                val out = service.deleteLastSentenceInFocusedField(showHighlight = showHighlight)
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            is ScreenAutomationCommand.CleanDictate -> {
                ScreenControlBus.publishStep("CLEANING DICTATION")
                val cleaned = com.example.voice.RambleDictationEngine.cleanLocally(
                    rawRamble = command.text,
                    style = com.example.voice.DictationStyle.CLEAN_CASUAL,
                )
                if (cleaned.isBlank()) {
                    ScreenControlBus.publishStep("EMPTY DICTATION")
                    return AutomationExecutionResult("Nothing to dictate after cleanup.", "EMPTY DICTATION")
                }
                val out = service.typeText(cleaned, append = command.append, showHighlight = showHighlight)
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(
                    spokenMessage = if (out.success) "Dictated: $cleaned" else out.message,
                    stepBanner = out.stepTag,
                )
            }

            is ScreenAutomationCommand.TypeText -> {
                ScreenControlBus.publishStep(if (command.append) "APPENDING TEXT" else "TYPING TEXT")
                val out = service.typeText(command.text, append = command.append, showHighlight = showHighlight)
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            is ScreenAutomationCommand.SearchAndSubmit -> {
                ScreenControlBus.publishStep("TAPPING SEARCH")
                val seqBeforeSearch = ScreenControlBus.currentEventSeq()
                val focused = service.typeText(
                    text = command.query,
                    append = false,
                    preferSearchBox = true,
                    showHighlight = showHighlight,
                )
                if (!focused.success) {
                    val webOk = EverydayDeviceActions.openWebSearch(context, command.query)
                    if (webOk) {
                        ScreenControlBus.publishStep("WEB SEARCH")
                        return AutomationExecutionResult(
                            spokenMessage = "Searching the web for ${command.query}.",
                            stepBanner = "WEB SEARCH",
                        )
                    }
                    ScreenControlBus.publishStep(focused.stepTag)
                    return AutomationExecutionResult(focused.message, focused.stepTag)
                }
                ScreenControlBus.publishStep("TAPPING SEARCH → TYPING")
                ScreenControlBus.awaitNextWindowEvent(sinceSeq = seqBeforeSearch, timeoutMs = 200L)
                val submitted = service.submitOrSend(showHighlight = showHighlight)
                val finalBanner = if (submitted.success) {
                    "TAPPING SEARCH → TYPING → SENT"
                } else {
                    "TAPPING SEARCH → TYPED"
                }
                ScreenControlBus.publishStep(finalBanner)
                val msg = if (submitted.success) {
                    "Searched for ${command.query}."
                } else {
                    "Typed ${command.query} into the search box."
                }
                AutomationExecutionResult(msg, finalBanner)
            }

            is ScreenAutomationCommand.TypeAndSend -> {
                ScreenControlBus.publishStep("TYPING")
                val seqBeforeType = ScreenControlBus.currentEventSeq()
                val typed = service.typeText(command.text, append = command.append, showHighlight = showHighlight)
                if (!typed.success) {
                    ScreenControlBus.publishStep(typed.stepTag)
                    return AutomationExecutionResult(typed.message, typed.stepTag)
                }
                if (settings.confirmBeforeSending) {
                    ScreenControlBus.publishStep("TYPING → CONFIRM SEND?")
                    return AutomationExecutionResult(
                        spokenMessage = "Send this message?",
                        stepBanner = "TYPING → CONFIRM SEND?",
                        requiresSendConfirmation = true,
                        pendingConfirmMessage = "Send this message: \"${command.text}\"?",
                        pendingConfirmAction = {
                            val sent = service.submitOrSend(showHighlight = showHighlight)
                            val banner = if (sent.success) "TYPING → SENT" else sent.stepTag
                            ScreenControlBus.publishStep(banner)
                            onConfirmedSendFinished(
                                AutomationExecutionResult(sent.message, banner),
                            )
                        },
                    )
                }
                ScreenControlBus.publishStep("TYPING → SENDING")
                ScreenControlBus.awaitNextWindowEvent(sinceSeq = seqBeforeType, timeoutMs = 200L)
                val sent = service.submitOrSend(showHighlight = showHighlight)
                val banner = if (sent.success) "TYPING → SENT" else sent.stepTag
                ScreenControlBus.publishStep(banner)
                AutomationExecutionResult(
                    spokenMessage = if (sent.success) "Typed and sent: ${command.text}" else sent.message,
                    stepBanner = banner,
                )
            }

            ScreenAutomationCommand.SubmitOrSend -> {
                if (settings.confirmBeforeSending) {
                    ScreenControlBus.publishStep("CONFIRM SEND?")
                    return AutomationExecutionResult(
                        spokenMessage = "Send this message?",
                        stepBanner = "CONFIRM SEND?",
                        requiresSendConfirmation = true,
                        pendingConfirmMessage = "Send this message?",
                        pendingConfirmAction = {
                            val sent = service.submitOrSend(showHighlight = showHighlight)
                            ScreenControlBus.publishStep(sent.stepTag)
                            onConfirmedSendFinished(
                                AutomationExecutionResult(sent.message, sent.stepTag),
                            )
                        },
                    )
                }
                val sent = service.submitOrSend(showHighlight = showHighlight)
                ScreenControlBus.publishStep(sent.stepTag)
                AutomationExecutionResult(sent.message, sent.stepTag)
            }

            is ScreenAutomationCommand.GlobalNav -> {
                val out = service.runGlobalShortcut(command.target)
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }

            ScreenAutomationCommand.ShowAgentCursor -> {
                val (w, h) = service.getScreenSize()
                AgentCursorController.updateScreenBounds(w, h)
                AgentCursorController.setManualCursorEnabled(context, true)
                ScreenControlBus.publishStep("CURSOR READY")
                AutomationExecutionResult(
                    spokenMessage = "Virtual cursor and quick type trackpad are now on screen.",
                    stepBanner = "CURSOR READY",
                )
            }

            ScreenAutomationCommand.HideAgentCursor -> {
                AgentCursorController.setManualCursorEnabled(context, false)
                AgentCursorController.hideReticleOnly()
                ScreenControlBus.publishStep("CURSOR HIDDEN")
                AutomationExecutionResult(
                    spokenMessage = "Cursor hidden.",
                    stepBanner = "CURSOR HIDDEN",
                )
            }

            ScreenAutomationCommand.CenterCursor -> {
                val (w, h) = service.getScreenSize()
                AgentCursorController.updateScreenBounds(w, h)
                AgentCursorController.centerCursor()
                ScreenControlBus.publishStep("CURSOR CENTERED")
                AutomationExecutionResult(
                    spokenMessage = "Cursor centered.",
                    stepBanner = "CURSOR CENTERED",
                )
            }

            is ScreenAutomationCommand.NudgeCursor -> {
                val (w, h) = service.getScreenSize()
                AgentCursorController.updateScreenBounds(w, h)
                AgentCursorController.nudge(command.direction, command.distance)
                val step = "CURSOR ${command.direction.label}"
                ScreenControlBus.publishStep(step)
                AutomationExecutionResult(
                    spokenMessage = "Moved cursor ${command.direction.label.lowercase(Locale.US)}.",
                    stepBanner = step,
                )
            }

            is ScreenAutomationCommand.TapAtCursor -> {
                val (w, h) = service.getScreenSize()
                AgentCursorController.updateScreenBounds(w, h)
                val cur = AgentCursorController.state.value
                val ok = service.tapAt(
                    x = cur.x.toInt(),
                    y = cur.y.toInt(),
                    doubleTap = command.doubleTap,
                    longPress = command.longPress,
                    showHighlight = showHighlight,
                )
                val step = when {
                    command.doubleTap -> "DOUBLE TAP"
                    command.longPress -> "LONG PRESS"
                    else -> "TAP CURSOR"
                }
                ScreenControlBus.publishStep(step)
                AutomationExecutionResult(
                    spokenMessage = if (ok) {
                        when {
                            command.doubleTap -> "Double tapped at cursor."
                            command.longPress -> "Long pressed at cursor."
                            else -> "Tapped at cursor."
                        }
                    } else {
                        "Unable to tap at cursor."
                    },
                    stepBanner = step,
                )
            }

            is ScreenAutomationCommand.TypeAtCursor -> {
                val (w, h) = service.getScreenSize()
                AgentCursorController.updateScreenBounds(w, h)
                val cur = AgentCursorController.state.value
                ScreenControlBus.publishStep("TYPING AT CURSOR")
                val out = service.typeTextAtCursor(
                    text = command.text,
                    cursorX = cur.x.toInt(),
                    cursorY = cur.y.toInt(),
                    append = command.append,
                    showHighlight = showHighlight,
                )
                ScreenControlBus.publishStep(out.stepTag)
                AutomationExecutionResult(out.message, out.stepTag)
            }
        }
    }

    private suspend fun tryVisionFallbackTap(
        service: ZioAccessibilityService,
        targetLabel: String,
        longPress: Boolean,
        doubleTap: Boolean,
        showHighlight: Boolean,
        runtimeContext: AssistantRuntimeContext,
    ): AutomationExecutionResult? {
        val bitmap = service.takeScreenshotBitmapCompat() ?: return null
        val (w, h) = service.getScreenSize()
        return try {
            val prompt = "Locate the UI element \"$targetLabel\" in this Android screenshot. " +
                "Respond ONLY with JSON using normalized 0..1000 coordinates, e.g. " +
                "{\"found\":true,\"x\":510,\"y\":320} or {\"found\":false}."
            val res = assistantRepo.streamVisionReply(
                bitmap = bitmap,
                prompt = prompt,
                context = runtimeContext,
                onAttemptReset = {},
                onChunk = { _, _ -> },
            )
            val parsed = parseNormalizedCoordinates(res.text) ?: return null
            val px = ((parsed.first / 1000f) * w).toInt().coerceIn(1, w - 1)
            val py = ((parsed.second / 1000f) * h).toInt().coerceIn(1, h - 1)
            val tapped = service.tapAt(px, py, doubleTap = doubleTap, longPress = longPress, showHighlight = showHighlight)
            if (tapped) {
                AutomationExecutionResult(
                    spokenMessage = "Located $targetLabel visually and tapped it.",
                    stepBanner = "VISION TAP ${targetLabel.uppercase(Locale.US)}",
                )
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private val JSON_BLOCK_REGEX = Regex("""\{[^}]*\}""")

        fun parseNormalizedCoordinates(rawResponse: String): Pair<Int, Int>? {
            val block = JSON_BLOCK_REGEX.find(rawResponse)?.value ?: return null
            return try {
                val obj = JSONObject(block)
                if (!obj.optBoolean("found", true)) return null
                val x = obj.optInt("x", -1)
                val y = obj.optInt("y", -1)
                if (x in 0..1000 && y in 0..1000) x to y else null
            } catch (_: Exception) {
                null
            }
        }
    }
}
