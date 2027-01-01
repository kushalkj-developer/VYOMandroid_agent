package com.example.vyomcore

sealed interface VyomTurnOutcome {
    data class DirectDeviceOpen(
        val decision: RouteDecision,
        val appTarget: String,
        val reply: VyomReply,
    ) : VyomTurnOutcome

    data class AndroidActionRequired(
        val decision: RouteDecision,
        val rawUtterance: String,
        val rescuedFromNonDeviceRoute: Boolean = false,
    ) : VyomTurnOutcome

    data class ConfirmationRequired(
        val decision: RouteDecision,
        val reason: String,
        val reply: VyomReply,
    ) : VyomTurnOutcome

    data class Completed(
        val decision: RouteDecision,
        val reply: VyomReply,
        val usedSlot: VyomApiProjectSlot,
        val fromCache: Boolean,
        val usedFallbackKey: Boolean,
    ) : VyomTurnOutcome

    data class Failed(
        val decision: RouteDecision,
        val reason: String,
        val reply: VyomReply,
        val httpStatus: Int = 0,
        val isTimeoutOrNetwork: Boolean = false,
    ) : VyomTurnOutcome
}

/**
 * Pure-Kotlin rescue classifier that prevents app+task, Hinglish alarm, timer, and phone
 * control intents from falling into API-4 Chat (browser links or "I cannot do that" refusals).
 */
object VyomActionRescueClassifier {

    private val ALARM_OR_TIMER_REGEX = Regex(
        """(?i)\b(?:alarm|timer|wake\s+me\s+(?:up\s+)?at|utha\s+de(?:na)?)\b|\b\d+\s*(?:sec(?:ond)?s?|min(?:ute)?s?|hr?s?|hours?|ghante?)\s+(?:ka\s+)?timer\b""",
    )

    private val OPEN_APP_TASK_REGEX = Regex(
        """(?i)^(?:please\s+|hey\s+vyom[,:\s]+|vyom[,:\s]+)?(?:open|launch|start|go\s+to)\s+(?:https?://)?(?:www\.)?[a-z0-9 .+\-'"]{2,40}(?:\.com|\.in|\.org)?\s+(?:and|aur|phir|fir|then|to|,|;|\-)\s+.+$""" +
            """|^[a-z0-9 .+\-'"]{2,36}\s+(?:app\s+)?(?:khol\s+ke|khol\s+kar|kholo|khol|open\s+karke|open\s+karo|open\s+kar|chalu\s+karke|chalu\s+karo)\s*(?:aur|phir|fir|,|and)?\s+.+$""" +
            """|\b(?:open|launch|start)\s+(?:www\.)?youtube(?:\.com)?\s+(?:and|then|aur|to|,|;)\s+.+$""",
    )

    private val IN_APP_DIRECT_ACTION_REGEX = Regex(
        """(?i)^(?:please\s+)?(?:search(?:\s+for)?|find|look\s+up|play|watch|ask(?:\s+about)?)\s+.+\s+(?:on|in)\s+[a-z0-9 .+\-]{2,28}$""" +
            """|^(?:please\s+)?(?:send\s+(?:a\s+)?(?:whatsapp|sms|text|message)|whatsapp|message|msg|call|dial|navigate\s+to|directions\s+to)\s+.+$""",
    )

    private val HARDWARE_CONTROL_REGEX = Regex(
        """(?i)\b(?:flashlight|torch|volume\s+(?:up|down|mute|unmute|\d+)|turn\s+(?:on|off)\s+(?:wifi|wi-fi|bluetooth|flashlight|torch|hotspot)|lock\s+(?:my\s+)?(?:phone|device|screen)|take\s+(?:a\s+)?screenshot)\b""",
    )

    fun isAndroidAppOrDeviceAction(rawInput: String): Boolean {
        val clean = rawInput.trim()
        if (clean.isEmpty()) return false
        if (ALARM_OR_TIMER_REGEX.containsMatchIn(clean)) return true
        if (OPEN_APP_TASK_REGEX.containsMatchIn(clean)) return true
        if (IN_APP_DIRECT_ACTION_REGEX.containsMatchIn(clean)) return true
        if (HARDWARE_CONTROL_REGEX.containsMatchIn(clean)) return true
        return false
    }
}

/**
 * Full VYOM 5-project pipeline orchestrator:
 * 1. VyomSpeedGate (simple open-app & fast chat bypass API-1 completely)
 * 2. VyomRouter (API-1 JSON decision + cache + timeout)
 * 3. VyomSafetyGate (blocks delete/send/pay/setting change until confirmed)
 * 4. Action Handoff (routes DEVICE & rescued app+task/alarm intents to Android executor)
 * 5. VyomApiClient (API-2/3/4/5 dedicated key + 429 fallback + response cache)
 * 6. VyomResponseFormatter (2-3 line report + 1-line clean voice Hinglish + detail mode)
 */
class VyomCoreOrchestrator(
    private val router: VyomRouter,
    private val apiClient: VyomApiClient,
    private val enableAndroidActionHandoff: Boolean = false,
    private val behaviorPromptProvider: () -> String = { "" },
    private val onWorkflowStage: (badge: String, isAlert: Boolean) -> Unit = { _, _ -> },
) {
    suspend fun handleTurn(
        userMessage: String,
        confirmed: Boolean = false,
    ): VyomTurnOutcome {
        val clean = userMessage.trim()
        val decision = router.route(clean)

        if (decision.bypassReason == RouterBypassReason.BUILTIN_SIMPLE_OPEN_APP) {
            val target = decision.task.removePrefix("open ").trim()
            val reply = VyomResponseFormatter.format(
                rawAnswer = "$target khol raha hoon.",
                userMessage = clean,
            )
            return VyomTurnOutcome.DirectDeviceOpen(
                decision = decision,
                appTarget = target,
                reply = reply,
            )
        }

        val safety = VyomSafetyGate.evaluate(clean, decision.needsConfirmation)
        if (safety.requiresConfirmation && !confirmed) {
            onWorkflowStage("CONFIRM REQUIRED", true)
            val reply = VyomResponseFormatter.format(
                rawAnswer = "Pehle confirm kar: ${decision.task}\nAllow kare toh aage badhu?",
                userMessage = clean,
            )
            return VyomTurnOutcome.ConfirmationRequired(
                decision = decision.copy(needsConfirmation = true),
                reason = safety.reason,
                reply = reply,
            )
        }

        if (enableAndroidActionHandoff) {
            val isRescuableAction = VyomActionRescueClassifier.isAndroidAppOrDeviceAction(clean)
            val isDirectDevice = decision.route == VyomRoute.DEVICE
            val isAgentAndroidTask = decision.route == VyomRoute.AGENT && isRescuableAction
            val rescuedFromNonDevice =
                (decision.route == VyomRoute.CHAT || decision.route == VyomRoute.RESEARCH) &&
                    isRescuableAction
            if (isDirectDevice || isAgentAndroidTask || rescuedFromNonDevice) {
                val effectiveDecision = if (rescuedFromNonDevice) {
                    decision.copy(route = VyomRoute.DEVICE)
                } else {
                    decision
                }
                onWorkflowStage(
                    if (rescuedFromNonDevice) "RESCUE → ANDROID" else "EXEC → ANDROID",
                    false,
                )
                return VyomTurnOutcome.AndroidActionRequired(
                    decision = effectiveDecision,
                    rawUtterance = clean,
                    rescuedFromNonDeviceRoute = rescuedFromNonDevice,
                )
            }
        }

        val targetSlot = decision.route.projectSlot
        val wantsDetail = VyomResponseFormatter.wantsFullDetail(clean)
        val prompt = VyomRouteHandlers.systemPromptFor(
            route = decision.route,
            wantsDetail = wantsDetail,
            behaviorDirective = behaviorPromptProvider(),
        )
        val response = apiClient.generate(
            slot = targetSlot,
            systemPrompt = prompt,
            userPrompt = clean,
        )

        if (!response.ok) {
            val msg = response.errorMessage.ifBlank { "${targetSlot.badge} response nahi mila." }
            val humanSpoken = VyomErrorHumanizer.toSpokenMessage(
                httpStatus = response.httpStatus,
                rawError = msg,
                isTimeoutOrNetwork = response.isTimeoutOrNetwork,
            )
            return VyomTurnOutcome.Failed(
                decision = decision,
                reason = msg,
                reply = VyomReply(
                    shortText = msg,
                    voiceLine = humanSpoken,
                    fullDetail = msg,
                ),
                httpStatus = response.httpStatus,
                isTimeoutOrNetwork = response.isTimeoutOrNetwork,
            )
        }

        onWorkflowStage(
            if (response.fromCache) "DONE · CACHE" else "DONE · ${targetSlot.badge}",
            false,
        )
        return VyomTurnOutcome.Completed(
            decision = decision,
            reply = VyomResponseFormatter.format(
                rawAnswer = response.text,
                userMessage = clean,
            ),
            usedSlot = targetSlot,
            fromCache = response.fromCache,
            usedFallbackKey = response.usedFallbackKey,
        )
    }

    companion object {
        /**
         * Creates a production orchestrator wired to live encrypted per-slot keys and
         * the real on-screen [VyomCursorWorkflowReporter].
         */
        fun createLive(
            slotKeyProvider: (VyomApiProjectSlot) -> String?,
            fallbackKeyProvider: (VyomApiProjectSlot) -> String? = { null },
            modelForSlot: (VyomApiProjectSlot) -> String = { VyomApiClient.DEFAULT_FREE_MODEL },
            enableAndroidActionHandoff: Boolean = false,
            behaviorPromptProvider: () -> String = { "" },
        ): VyomCoreOrchestrator {
            val client = VyomApiClient(
                slotKeyProvider = slotKeyProvider,
                fallbackKeyProvider = fallbackKeyProvider,
                modelForSlot = modelForSlot,
                onWorkflowStage = VyomCursorWorkflowReporter::report,
            )
            val router = VyomRouter(
                timeoutMs = VyomRouter.DEFAULT_TIMEOUT_MS,
                onWorkflowStage = VyomCursorWorkflowReporter::report,
            ) { systemPrompt, userMessage ->
                val res = client.generate(
                    slot = VyomApiProjectSlot.ROUTER,
                    systemPrompt = systemPrompt,
                    userPrompt = userMessage,
                    useCache = false,
                    maxOutputTokens = 160,
                    disableThinking = true,
                    jsonOnly = true,
                    connectTimeoutMs = 2_500,
                    readTimeoutMs = 3_500,
                )
                if (res.ok) res.text else ""
            }
            return VyomCoreOrchestrator(
                router = router,
                apiClient = client,
                onWorkflowStage = VyomCursorWorkflowReporter::report,
                enableAndroidActionHandoff = enableAndroidActionHandoff,
                behaviorPromptProvider = behaviorPromptProvider,
            )
        }
    }
}
