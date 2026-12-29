package com.example.vyomcore

sealed interface VyomTurnOutcome {
    data class DirectDeviceOpen(
        val decision: RouteDecision,
        val appTarget: String,
        val reply: VyomReply,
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
 * Full VYOM 5-project pipeline orchestrator:
 * 1. VyomSpeedGate (simple open-app & fast chat bypass API-1 completely)
 * 2. VyomRouter (API-1 JSON decision + cache + timeout)
 * 3. VyomSafetyGate (blocks delete/send/pay/setting change until confirmed)
 * 4. VyomApiClient (API-2/3/4/5 dedicated key + 429 fallback + response cache)
 * 5. VyomResponseFormatter (2-3 line report + 1-line clean voice Hinglish + detail mode)
 */
class VyomCoreOrchestrator(
    private val router: VyomRouter,
    private val apiClient: VyomApiClient,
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

        val targetSlot = decision.route.projectSlot
        val wantsDetail = VyomResponseFormatter.wantsFullDetail(clean)
        val prompt = VyomRouteHandlers.systemPromptFor(decision.route, wantsDetail)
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
                    connectTimeoutMs = 1_500,
                    readTimeoutMs = 1_800,
                )
                if (res.ok) res.text else ""
            }
            return VyomCoreOrchestrator(
                router = router,
                apiClient = client,
                onWorkflowStage = VyomCursorWorkflowReporter::report,
            )
        }
    }
}
