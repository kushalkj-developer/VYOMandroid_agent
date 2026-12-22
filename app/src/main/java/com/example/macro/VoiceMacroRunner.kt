package com.example.macro

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.example.accessibility.AccessibilityActionOutcome
import com.example.accessibility.AccessibilityNodeMatcher
import com.example.accessibility.ScreenControlBus
import com.example.accessibility.ScrollDirection
import com.example.accessibility.ScrollDistance
import com.example.accessibility.UiNodeSnapshot
import com.example.accessibility.ZioAccessibilityService
import com.example.system.JarvisDeviceCapabilities
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

data class MacroPlan(
    val title: String,
    val prefixTag: String,
    val steps: List<MacroStep>,
    val completionSpoken: String,
    val showTapBadgesOnFailure: Boolean = false,
    val useStageBannerDirectly: Boolean = false,
)

data class MacroExecutionOutcome(
    val success: Boolean,
    val aborted: Boolean = false,
    val spokenMessage: String,
    val finalBanner: String,
)

/**
 * Abstraction over AccessibilityService & app launching so VoiceMacroRunner can run both on-device
 * and inside deterministic JVM/Robolectric state-machine tests.
 */
interface MacroAccessibilityDriver {
    fun isReady(): Boolean
    fun launchApp(target: String, fallbackPackages: List<String> = emptyList()): Result<String>
    fun currentPackageName(): String
    suspend fun awaitWindowChange(
        packageHints: List<String>,
        timeoutMs: Long,
        requireTransition: Boolean = false,
    ): Boolean
    suspend fun awaitContentChangeOrDelay(delayMs: Long)
    fun snapshotNodes(): List<UiNodeSnapshot>
    fun tapSnapshot(snapshot: UiNodeSnapshot, showHighlight: Boolean): AccessibilityActionOutcome
    fun tapNodeLabel(label: String, showHighlight: Boolean): AccessibilityActionOutcome
    fun typeText(text: String, preferSearchBox: Boolean, showHighlight: Boolean): AccessibilityActionOutcome
    fun scroll(direction: ScrollDirection, distance: ScrollDistance, showHighlight: Boolean): AccessibilityActionOutcome
    fun submitOrSend(showHighlight: Boolean): AccessibilityActionOutcome
    fun showNumberBadges(): AccessibilityActionOutcome =
        AccessibilityActionOutcome(false, "Tap badges unavailable.")
    fun readClipboardText(): String = ""
    fun writeClipboardText(label: String, text: String): Boolean = false
    suspend fun saveAiResponseToConsole(appName: String, prompt: String, response: String): Boolean = false
    fun bringZioToForeground() {}
    fun publishStepBanner(banner: String) {}
    fun clockMs(): Long = System.currentTimeMillis()
}

class ServiceMacroAccessibilityDriver(
    private val context: Context,
    private val capabilities: JarvisDeviceCapabilities,
    private val onSaveAiToConsole: (suspend (appName: String, prompt: String, response: String) -> Boolean)? = null,
    private val onBringZioForeground: (() -> Unit)? = null,
) : MacroAccessibilityDriver {

    private fun service(): ZioAccessibilityService? = ScreenControlBus.currentService()

    override fun isReady(): Boolean = service() != null

    override fun launchApp(target: String, fallbackPackages: List<String>): Result<String> {
        return if (fallbackPackages.isNotEmpty()) {
            capabilities.launchFirstAvailablePackage(fallbackPackages, fallbackAppQuery = target.ifBlank { null })
        } else {
            capabilities.findAndLaunchApp(target)
        }
    }

    override fun currentPackageName(): String {
        return service()?.currentActivePackage()?.ifBlank { ScreenControlBus.lastWindowPackage }
            ?: ScreenControlBus.lastWindowPackage
    }

    override suspend fun awaitWindowChange(
        packageHints: List<String>,
        timeoutMs: Long,
        requireTransition: Boolean,
    ): Boolean {
        val current = currentPackageName().lowercase(Locale.US)
        if (!requireTransition) {
            if (packageHints.isNotEmpty()) {
                if (packageHints.any { current.contains(it.lowercase(Locale.US)) }) {
                    return true
                }
            } else if (current.isNotEmpty() && !current.equals(context.packageName, ignoreCase = true)) {
                return true
            }
        }
        val hit = withTimeoutOrNull(timeoutMs) {
            ScreenControlBus.windowChanges.first { evt ->
                val pkg = evt.packageName.lowercase(Locale.US)
                if (packageHints.isNotEmpty()) {
                    packageHints.any { pkg.contains(it.lowercase(Locale.US)) }
                } else {
                    pkg.isNotEmpty() && !pkg.equals(context.packageName, ignoreCase = true)
                }
            }
        }
        return hit != null
    }

    override suspend fun awaitContentChangeOrDelay(delayMs: Long) {
        withTimeoutOrNull(delayMs) {
            ScreenControlBus.windowChanges.first { true }
        }
    }

    override fun snapshotNodes(): List<UiNodeSnapshot> = service()?.snapshotUiTree().orEmpty()

    override fun tapSnapshot(snapshot: UiNodeSnapshot, showHighlight: Boolean): AccessibilityActionOutcome {
        return service()?.tapSnapshotNode(snapshot, showHighlight)
            ?: AccessibilityActionOutcome(false, "Accessibility service unavailable.")
    }

    override fun tapNodeLabel(label: String, showHighlight: Boolean): AccessibilityActionOutcome {
        return service()?.tapNode(label, showHighlight = showHighlight)
            ?: AccessibilityActionOutcome(false, "Accessibility service unavailable.")
    }

    override fun typeText(text: String, preferSearchBox: Boolean, showHighlight: Boolean): AccessibilityActionOutcome {
        return service()?.typeText(text, append = false, preferSearchBox = preferSearchBox, showHighlight = showHighlight)
            ?: AccessibilityActionOutcome(false, "Accessibility service unavailable.")
    }

    override fun scroll(direction: ScrollDirection, distance: ScrollDistance, showHighlight: Boolean): AccessibilityActionOutcome {
        return service()?.scrollScreen(direction, distance, showHighlight)
            ?: AccessibilityActionOutcome(false, "Accessibility service unavailable.")
    }

    override fun submitOrSend(showHighlight: Boolean): AccessibilityActionOutcome {
        return service()?.submitOrSend(showHighlight)
            ?: AccessibilityActionOutcome(false, "Accessibility service unavailable.")
    }

    override fun showNumberBadges(): AccessibilityActionOutcome {
        return service()?.showNumberBadges()
            ?: AccessibilityActionOutcome(false, "Accessibility service unavailable.")
    }

    override fun readClipboardText(): String {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
            val item = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return ""
            item.coerceToText(context)?.toString().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    override fun writeClipboardText(label: String, text: String): Boolean {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun saveAiResponseToConsole(appName: String, prompt: String, response: String): Boolean {
        return onSaveAiToConsole?.invoke(appName, prompt, response) ?: false
    }

    override fun bringZioToForeground() {
        onBringZioForeground?.invoke()
    }

    override fun publishStepBanner(banner: String) {
        if (banner.isNotBlank()) {
            ScreenControlBus.publishStep(banner)
        }
    }
}

/**
 * Sequential state machine executing multi-step app voice macros with window-event waits,
 * per-step timeouts, up to 2 safe retries on missing UI nodes, confirmation gates, and instant abort.
 */
class VoiceMacroRunner(
    private val driver: MacroAccessibilityDriver,
    private val aiPollIntervalMs: Long = 700L,
    private val aiWaitTimeoutMs: Long = 45_000L,
    private val aiStabilityMs: Long = 2_500L,
    private val aiCopySettleMs: Long = 350L,
    private val aiWindowSettleTimeoutMs: Long = 4_000L,
) {
    @Volatile
    private var abortRequested = false

    @Volatile
    private var lastAiHarvestSummary: String? = null

    private var pendingConfirmDeferred: CompletableDeferred<Boolean>? = null

    fun abort() {
        abortRequested = true
        pendingConfirmDeferred?.complete(false)
        pendingConfirmDeferred = null
    }

    fun resolveConfirmation(approved: Boolean) {
        pendingConfirmDeferred?.complete(approved)
        pendingConfirmDeferred = null
    }

    suspend fun run(
        plan: MacroPlan,
        stepTimeoutMs: Long = MacroStepTimeoutPreset.NORMAL.timeoutMs,
        showHighlight: Boolean = true,
        scrollDistance: ScrollDistance = ScrollDistance.NORMAL,
        onProgressBanner: (String) -> Unit,
        onRequestConfirmation: (promptText: String) -> Unit,
    ): MacroExecutionOutcome {
        abortRequested = false
        lastAiHarvestSummary = null
        if (!driver.isReady()) {
            val banner = "${plan.prefixTag}: ACCESSIBILITY REQUIRED"
            onProgressBanner(banner)
            driver.publishStepBanner(banner)
            return MacroExecutionOutcome(
                success = false,
                spokenMessage = "Enable Z.I.O Screen Control in Android Accessibility Settings to run app macros.",
                finalBanner = banner,
            )
        }

        val completedStages = mutableListOf<String>()
        fun emitProgress(banner: String) {
            onProgressBanner(banner)
            driver.publishStepBanner(banner)
        }
        fun emitStage(stage: String): String {
            val banner = if (plan.useStageBannerDirectly) {
                stage.ifBlank { plan.prefixTag }
            } else {
                if (stage.isNotBlank() && completedStages.lastOrNull() != stage) {
                    completedStages.add(stage)
                }
                "${plan.prefixTag}: ${completedStages.joinToString(" -> ")}"
            }
            emitProgress(banner)
            return banner
        }

        try {
            for (step in plan.steps) {
                if (abortRequested) {
                    val banner = "${plan.prefixTag}: ABORTED"
                    emitProgress(banner)
                    return MacroExecutionOutcome(
                        success = false,
                        aborted = true,
                        spokenMessage = "${plan.title} cancelled.",
                        finalBanner = banner,
                    )
                }

                val currentStage = step.stageLabel.ifBlank { step.type.shortLabel }
                val activeBanner = emitStage(currentStage)

                val effectiveTimeout = when (step.type) {
                    MacroStepType.CONFIRM_VOICE -> maxOf(stepTimeoutMs, 20_000L)
                    MacroStepType.WAIT_FOR_AI_RESPONSE -> aiWaitTimeoutMs.coerceAtLeast(1_000L)
                    MacroStepType.WAIT_FOR_WINDOW -> {
                        if (plan.useStageBannerDirectly) aiWindowSettleTimeoutMs else stepTimeoutMs
                    }
                    MacroStepType.HARVEST_AND_SAVE_AI_RESPONSE -> maxOf(stepTimeoutMs, 6_000L)
                    else -> stepTimeoutMs
                }

                val stepOutcome = withTimeoutOrNull(effectiveTimeout) {
                    executeStepWithRetries(
                        step = step,
                        stepTimeoutMs = effectiveTimeout,
                        showHighlight = showHighlight,
                        scrollDistance = scrollDistance,
                        onRequestConfirmation = onRequestConfirmation,
                    )
                }

                if (abortRequested) {
                    val banner = "${plan.prefixTag}: ABORTED"
                    onProgressBanner(banner)
                    return MacroExecutionOutcome(
                        success = false,
                        aborted = true,
                        spokenMessage = "${plan.title} cancelled.",
                        finalBanner = banner,
                    )
                }

                if (stepOutcome == null) {
                    if (step.optional) continue
                    val shouldShowBadges = plan.showTapBadgesOnFailure &&
                        (currentStage.equals("PLAYING", ignoreCase = true) || step.type == MacroStepType.TAP_NODE)
                    if (shouldShowBadges) {
                        driver.showNumberBadges()
                        val banner = "${plan.prefixTag}: CHOOSE TAP #"
                        onProgressBanner(banner)
                        return MacroExecutionOutcome(
                            success = false,
                            spokenMessage = "I couldn't auto-play the first result. Say Tap 1 or Tap 2 to choose.",
                            finalBanner = banner,
                        )
                    }
                    val banner = "${plan.prefixTag}: TIMEOUT ($currentStage)"
                    onProgressBanner(banner)
                    return MacroExecutionOutcome(
                        success = false,
                        spokenMessage = step.abortOnMismatchMessage.ifBlank {
                            "${plan.title} timed out during ${currentStage.lowercase(Locale.US)}."
                        },
                        finalBanner = banner,
                    )
                }

                if (!stepOutcome.success) {
                    if (step.optional && stepOutcome.blockedReason != "aborted") continue
                    val shouldShowBadges = plan.showTapBadgesOnFailure &&
                        stepOutcome.blockedReason != "aborted" &&
                        (currentStage.equals("PLAYING", ignoreCase = true) ||
                            step.specialMatcher == MacroSpecialMatcher.YOUTUBE_FIRST_NON_AD ||
                            step.specialMatcher == MacroSpecialMatcher.UNIVERSAL_FIRST_PLAYABLE)
                    if (shouldShowBadges) {
                        driver.showNumberBadges()
                        val banner = "${plan.prefixTag}: CHOOSE TAP #"
                        onProgressBanner(banner)
                        return MacroExecutionOutcome(
                            success = false,
                            spokenMessage = "I couldn't auto-play the first result. Say Tap 1 or Tap 2 to choose.",
                            finalBanner = banner,
                        )
                    }
                    val banner = if (stepOutcome.blockedReason == "aborted") {
                        "${plan.prefixTag}: CANCELLED"
                    } else {
                        "${plan.prefixTag}: FAILED ($currentStage)"
                    }
                    onProgressBanner(banner)
                    return MacroExecutionOutcome(
                        success = false,
                        aborted = stepOutcome.blockedReason == "aborted",
                        spokenMessage = stepOutcome.message,
                        finalBanner = banner,
                    )
                }

                if (step.type == MacroStepType.CONFIRM_VOICE) {
                    // Stage already emitted; keep banner ready for final SENT step
                } else if (activeBanner.isBlank()) {
                    onProgressBanner(plan.prefixTag)
                }
            }

            val doneBanner = when {
                plan.useStageBannerDirectly && plan.steps.any { it.type == MacroStepType.HARVEST_AND_SAVE_AI_RESPONSE } ->
                    plan.steps.lastOrNull()?.stageLabel?.takeIf { it.isNotBlank() } ?: "Saved to Console"
                completedStages.isNotEmpty() -> "${plan.prefixTag}: ${completedStages.joinToString(" -> ")}"
                else -> "${plan.prefixTag}: DONE"
            }
            emitProgress(doneBanner)
            return MacroExecutionOutcome(
                success = true,
                spokenMessage = lastAiHarvestSummary ?: plan.completionSpoken,
                finalBanner = doneBanner,
            )
        } catch (e: CancellationException) {
            val banner = "${plan.prefixTag}: ABORTED"
            emitProgress(banner)
            throw e
        }
    }

    private suspend fun executeStepWithRetries(
        step: MacroStep,
        stepTimeoutMs: Long,
        showHighlight: Boolean,
        scrollDistance: ScrollDistance,
        onRequestConfirmation: (String) -> Unit,
    ): AccessibilityActionOutcome {
        return when (step.type) {
            MacroStepType.LAUNCH_APP -> {
                val pkgs = step.value.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val res = driver.launchApp(step.target, pkgs)
                if (res.isSuccess) {
                    AccessibilityActionOutcome(true, "Opened ${res.getOrDefault(step.target)}.")
                } else {
                    AccessibilityActionOutcome(false, res.exceptionOrNull()?.localizedMessage ?: "Unable to launch ${step.target}.")
                }
            }

            MacroStepType.WAIT_FOR_WINDOW -> {
                val hints = step.target.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val requireNew = step.value.equals("transition", ignoreCase = true)
                val ok = driver.awaitWindowChange(
                    packageHints = hints,
                    timeoutMs = (stepTimeoutMs - 150L).coerceAtLeast(400L),
                    requireTransition = requireNew,
                )
                if (ok) {
                    AccessibilityActionOutcome(true, "Window ready.")
                } else {
                    AccessibilityActionOutcome(false, "Timed out waiting for ${step.target.ifBlank { "app window" }}.")
                }
            }

            MacroStepType.DELAY -> {
                val ms = (step.value.toLongOrNull() ?: step.target.toLongOrNull() ?: 400L).coerceIn(50L, 5000L)
                delay(ms)
                AccessibilityActionOutcome(true, "Ready.")
            }

            MacroStepType.CONFIRM_VOICE -> {
                val deferred = CompletableDeferred<Boolean>()
                pendingConfirmDeferred = deferred
                onRequestConfirmation(step.target.ifBlank { "Proceed with this action?" })
                val approved = deferred.await()
                pendingConfirmDeferred = null
                if (approved && !abortRequested) {
                    AccessibilityActionOutcome(true, "Confirmed.")
                } else {
                    AccessibilityActionOutcome(false, "Send cancelled.", blockedReason = "aborted")
                }
            }

            MacroStepType.WAIT_FOR_AI_RESPONSE -> {
                waitForAiResponseCompletion(
                    appName = step.target.substringBefore('|').ifBlank { "AI app" },
                    packageHintsCsv = step.target.substringAfter('|', ""),
                    promptText = step.value,
                )
            }

            MacroStepType.HARVEST_AND_SAVE_AI_RESPONSE -> {
                harvestAndSaveAiResponse(
                    meta = step.target,
                    promptText = step.value,
                    showHighlight = showHighlight,
                )
            }

            // UI interaction steps retry up to 2 times (3 attempts total) when nodes are still loading
            MacroStepType.TAP_NODE,
            MacroStepType.TYPE_TEXT,
            MacroStepType.SCROLL,
            MacroStepType.SUBMIT_OR_SEND,
            -> {
                var lastOutcome = AccessibilityActionOutcome(false, "Step failed.")
                val maxAttempts = 3
                for (attempt in 1..maxAttempts) {
                    if (abortRequested) {
                        return AccessibilityActionOutcome(false, "Cancelled.", blockedReason = "aborted")
                    }
                    lastOutcome = executeSingleUiAttempt(step, showHighlight, scrollDistance)
                    if (lastOutcome.success || lastOutcome.blockedReason == "password") {
                        return lastOutcome
                    }
                    if (attempt < maxAttempts) {
                        driver.awaitContentChangeOrDelay(380L)
                    }
                }
                if (step.abortOnMismatchMessage.isNotBlank()) {
                    lastOutcome.copy(message = step.abortOnMismatchMessage)
                } else {
                    lastOutcome
                }
            }
        }
    }

    private suspend fun waitForAiResponseCompletion(
        appName: String,
        packageHintsCsv: String,
        promptText: String,
    ): AccessibilityActionOutcome {
        val packageHints = packageHintsCsv.split(',')
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
        val startMs = driver.clockMs()
        var lastLargestBlock = ""
        var stableSinceMs = -1L
        var offAppStrikes = 0

        while (true) {
            if (abortRequested) {
                return AccessibilityActionOutcome(false, "Cancelled.", blockedReason = "aborted")
            }
            val nowMs = driver.clockMs()
            if (nowMs - startMs >= aiWaitTimeoutMs) {
                return AccessibilityActionOutcome(
                    success = false,
                    message = "Timed out waiting for $appName to finish responding.",
                )
            }

            // Guard against user manually switching away mid-wait.
            if (packageHints.isNotEmpty()) {
                val activePkg = driver.currentPackageName().lowercase(Locale.US)
                val isExpected = activePkg.isEmpty() ||
                    packageHints.any { activePkg.contains(it) } ||
                    activePkg.contains("systemui") ||
                    activePkg.contains("inputmethod")
                if (!isExpected) {
                    offAppStrikes++
                    if (offAppStrikes >= 2) {
                        return AccessibilityActionOutcome(
                            success = false,
                            message = "Switched away from $appName. Macro stopped.",
                            blockedReason = "aborted",
                        )
                    }
                } else {
                    offAppStrikes = 0
                }
            }

            val nodes = driver.snapshotNodes()
            val stopBtn = AppMacroNodeMatcher.findStopGeneratingButton(nodes)
            val copyBtn = AppMacroNodeMatcher.findCopyResponseButton(nodes)
            val largestBlock = AppMacroNodeMatcher.largestAiResponseBlock(nodes, promptText)

            if (copyBtn != null && stopBtn == null) {
                return AccessibilityActionOutcome(true, "$appName finished responding.")
            }

            if (stopBtn == null && largestBlock.length >= 18) {
                if (largestBlock == lastLargestBlock) {
                    if (stableSinceMs < 0L) {
                        stableSinceMs = nowMs
                    } else if (nowMs - stableSinceMs >= aiStabilityMs) {
                        return AccessibilityActionOutcome(true, "$appName response stabilized.")
                    }
                } else {
                    lastLargestBlock = largestBlock
                    stableSinceMs = nowMs
                }
            } else {
                lastLargestBlock = largestBlock
                stableSinceMs = -1L
            }

            delay(aiPollIntervalMs.coerceAtLeast(10L))
        }
    }

    private suspend fun harvestAndSaveAiResponse(
        meta: String,
        promptText: String,
        showHighlight: Boolean,
    ): AccessibilityActionOutcome {
        // Format: "<displayName>|<saveToConsole>|<returnToZio>"
        val parts = meta.split('|')
        val appName = parts.getOrNull(0).orEmpty().ifBlank { "AI App" }
        val saveToConsole = parts.getOrNull(1)?.toBooleanStrictOrNull() ?: true
        val returnToZio = parts.getOrNull(2)?.toBooleanStrictOrNull() ?: true

        val nodes = driver.snapshotNodes()
        val copyBtn = AppMacroNodeMatcher.findCopyResponseButton(nodes)
        var harvestedText = ""

        if (copyBtn != null) {
            val previousClip = driver.readClipboardText()
            val clicked = driver.tapSnapshot(copyBtn, showHighlight)
            if (clicked.success) {
                delay(aiCopySettleMs.coerceAtLeast(10L))
                val newClip = driver.readClipboardText().trim()
                val isFresh = newClip.isNotEmpty() &&
                    newClip != previousClip.trim() &&
                    !newClip.equals(promptText.trim(), ignoreCase = true)
                if (isFresh) {
                    harvestedText = newClip
                    if (previousClip.isNotEmpty()) {
                        driver.writeClipboardText("Restored Clipboard", previousClip)
                    }
                }
            }
        }

        if (harvestedText.isBlank()) {
            harvestedText = AppMacroNodeMatcher.extractAiResponseText(nodes, promptText).trim()
        }
        if (harvestedText.isBlank()) {
            return AccessibilityActionOutcome(
                success = false,
                message = "I couldn't extract $appName's response from the screen.",
            )
        }

        val savedOk = if (saveToConsole) {
            driver.saveAiResponseToConsole(appName, promptText, harvestedText)
        } else {
            true
        }

        if (returnToZio) {
            driver.bringZioToForeground()
        }

        val preview = harvestedText
            .replace(Regex("""\s+"""), " ")
            .trim()
            .let { if (it.length > 160) it.take(157).trimEnd() + "..." else it }

        lastAiHarvestSummary = if (saveToConsole) {
            if (savedOk) {
                "Saved $appName's response to Console Archive. Summary: $preview"
            } else {
                "Captured $appName's response, though saving to Console failed. Preview: $preview"
            }
        } else {
            "$appName says: $preview"
        }

        return if (saveToConsole && !savedOk) {
            AccessibilityActionOutcome(false, "Failed to save $appName's response to Console Archive.")
        } else {
            AccessibilityActionOutcome(true, lastAiHarvestSummary.orEmpty())
        }
    }

    private fun executeSingleUiAttempt(
        step: MacroStep,
        showHighlight: Boolean,
        scrollDistance: ScrollDistance,
    ): AccessibilityActionOutcome {
        return when (step.type) {
            MacroStepType.TAP_NODE -> {
                val nodes = driver.snapshotNodes()
                when (step.specialMatcher) {
                    MacroSpecialMatcher.SEARCH_TRIGGER -> {
                        val match = AppMacroNodeMatcher.findSearchTrigger(nodes)
                            ?: return AccessibilityActionOutcome(false, "Could not find Search on screen.")
                        driver.tapSnapshot(match, showHighlight)
                    }

                    MacroSpecialMatcher.WHATSAPP_CONTACT_ROW -> {
                        val match = AppMacroNodeMatcher.findBestWhatsAppChatMatch(nodes, step.target)
                            ?: return AccessibilityActionOutcome(
                                success = false,
                                message = step.abortOnMismatchMessage.ifBlank {
                                    "I couldn't find ${step.target} on WhatsApp."
                                },
                            )
                        driver.tapSnapshot(match, showHighlight)
                    }

                    MacroSpecialMatcher.YOUTUBE_FIRST_NON_AD -> {
                        val allowShorts = step.value.equals("shorts", ignoreCase = true)
                        val match = AppMacroNodeMatcher.findFirstNonAdYouTubeResult(
                            nodes = nodes,
                            allowShorts = allowShorts,
                        ) ?: return AccessibilityActionOutcome(false, "Could not find a video result on YouTube.")
                        driver.tapSnapshot(match, showHighlight)
                    }

                    MacroSpecialMatcher.UNIVERSAL_FIRST_PLAYABLE -> {
                        val allowShorts = step.value.equals("shorts", ignoreCase = true)
                        val match = AppMacroNodeMatcher.findFirstPlayableAppResult(
                            nodes = nodes,
                            query = step.target,
                            allowShorts = allowShorts,
                        ) ?: return AccessibilityActionOutcome(false, "Could not find a playable result.")
                        driver.tapSnapshot(match, showHighlight)
                    }

                    MacroSpecialMatcher.AI_PROMPT_INPUT -> {
                        val match = AppMacroNodeMatcher.findAiPromptInput(nodes)
                            ?: return AccessibilityActionOutcome(false, "Could not find the prompt input box.")
                        driver.tapSnapshot(match, showHighlight)
                    }

                    MacroSpecialMatcher.AI_SEND_BUTTON -> {
                        val inputNode = AppMacroNodeMatcher.findAiPromptInput(nodes)
                        val sendBtn = AppMacroNodeMatcher.findAiSendButton(nodes, inputNode)
                        if (sendBtn != null) {
                            driver.tapSnapshot(sendBtn, showHighlight)
                        } else {
                            driver.submitOrSend(showHighlight)
                        }
                    }

                    MacroSpecialMatcher.AI_COPY_RESPONSE -> {
                        val copyBtn = AppMacroNodeMatcher.findCopyResponseButton(nodes)
                            ?: return AccessibilityActionOutcome(false, "Could not find a Copy response button.")
                        driver.tapSnapshot(copyBtn, showHighlight)
                    }

                    MacroSpecialMatcher.NONE -> {
                        driver.tapNodeLabel(step.target, showHighlight)
                    }
                }
            }

            MacroStepType.TYPE_TEXT -> {
                val preferSearch = step.target.equals("search", ignoreCase = true)
                driver.typeText(step.value, preferSearchBox = preferSearch, showHighlight = showHighlight)
            }

            MacroStepType.SCROLL -> {
                val dir = ScrollDirection.entries.firstOrNull { it.name.equals(step.target, ignoreCase = true) }
                    ?: ScrollDirection.DOWN
                val dist = ScrollDistance.entries.firstOrNull { it.name.equals(step.value, ignoreCase = true) }
                    ?: scrollDistance
                driver.scroll(dir, dist, showHighlight)
            }

            MacroStepType.SUBMIT_OR_SEND -> {
                driver.submitOrSend(showHighlight)
            }

            else -> AccessibilityActionOutcome(false, "Unsupported UI step.")
        }
    }

    companion object {
        fun buildPlan(
            request: AppMacroRequest,
            confirmBeforeSending: Boolean,
        ): MacroPlan {
            return when (request) {
                is AppMacroRequest.WhatsAppMessage -> {
                    val steps = buildList {
                        add(
                            MacroStep(
                                type = MacroStepType.LAUNCH_APP,
                                target = "WhatsApp",
                                value = "com.whatsapp,com.whatsapp.w4b",
                                stageLabel = "OPENING",
                            ),
                        )
                        add(
                            MacroStep(
                                type = MacroStepType.WAIT_FOR_WINDOW,
                                target = "com.whatsapp",
                                stageLabel = "OPENING",
                            ),
                        )
                        add(
                            MacroStep(
                                type = MacroStepType.TAP_NODE,
                                target = "search",
                                stageLabel = "SEARCHING",
                                specialMatcher = MacroSpecialMatcher.SEARCH_TRIGGER,
                            ),
                        )
                        add(
                            MacroStep(
                                type = MacroStepType.TYPE_TEXT,
                                target = "search",
                                value = request.contact,
                                stageLabel = "SEARCHING",
                            ),
                        )
                        add(MacroStep(type = MacroStepType.DELAY, value = "400", stageLabel = "SEARCHING"))
                        add(
                            MacroStep(
                                type = MacroStepType.TAP_NODE,
                                target = request.contact,
                                stageLabel = "OPENING CHAT",
                                specialMatcher = MacroSpecialMatcher.WHATSAPP_CONTACT_ROW,
                                abortOnMismatchMessage = "I couldn't find ${request.contact} on WhatsApp.",
                            ),
                        )
                        add(
                            MacroStep(
                                type = MacroStepType.WAIT_FOR_WINDOW,
                                target = "com.whatsapp",
                                value = "transition",
                                stageLabel = "TYPING",
                            ),
                        )
                        add(
                            MacroStep(
                                type = MacroStepType.TYPE_TEXT,
                                target = "message",
                                value = request.message,
                                stageLabel = "TYPING",
                            ),
                        )
                        if (confirmBeforeSending) {
                            add(
                                MacroStep(
                                    type = MacroStepType.CONFIRM_VOICE,
                                    target = "Send '${request.message}' to ${request.contact}?",
                                    stageLabel = "CONFIRM",
                                ),
                            )
                        }
                        add(
                            MacroStep(
                                type = MacroStepType.SUBMIT_OR_SEND,
                                stageLabel = "SENT",
                            ),
                        )
                    }
                    MacroPlan(
                        title = "WhatsApp Macro",
                        prefixTag = "WHATSAPP",
                        steps = steps,
                        completionSpoken = "Sent '${request.message}' to ${request.contact} on WhatsApp.",
                    )
                }

                is AppMacroRequest.YouTubePlay -> {
                    val steps = listOf(
                        MacroStep(
                            type = MacroStepType.LAUNCH_APP,
                            target = "YouTube",
                            value = MediaSearchPlayRouter.YOUTUBE_PACKAGE,
                            stageLabel = "OPENING",
                        ),
                        MacroStep(
                            type = MacroStepType.WAIT_FOR_WINDOW,
                            target = MediaSearchPlayRouter.YOUTUBE_PACKAGE,
                            stageLabel = "OPENING",
                        ),
                        MacroStep(
                            type = MacroStepType.TAP_NODE,
                            target = "search",
                            stageLabel = "SEARCHING",
                            specialMatcher = MacroSpecialMatcher.SEARCH_TRIGGER,
                        ),
                        MacroStep(
                            type = MacroStepType.TYPE_TEXT,
                            target = "search",
                            value = request.query,
                            stageLabel = "TYPING",
                        ),
                        MacroStep(
                            type = MacroStepType.SUBMIT_OR_SEND,
                            stageLabel = "SUBMITTING",
                        ),
                        MacroStep(
                            type = MacroStepType.DELAY,
                            value = "550",
                            stageLabel = "LOADING",
                        ),
                        MacroStep(
                            type = MacroStepType.TAP_NODE,
                            target = request.query,
                            value = if (request.allowShorts) "shorts" else "",
                            stageLabel = "PLAYING",
                            specialMatcher = MacroSpecialMatcher.YOUTUBE_FIRST_NON_AD,
                        ),
                    )
                    MacroPlan(
                        title = "YouTube Play Macro",
                        prefixTag = "YOUTUBE",
                        steps = steps,
                        completionSpoken = "Playing ${request.query} on YouTube.",
                        showTapBadgesOnFailure = true,
                    )
                }

                is AppMacroRequest.GenericAppSearch -> {
                    val prefix = request.appName.uppercase(Locale.US).take(16)
                    val resolvedPkg = MediaSearchPlayRouter.resolvePackage(request.appName).orEmpty()
                    val steps = buildList {
                        add(
                            MacroStep(
                                type = MacroStepType.LAUNCH_APP,
                                target = request.appName,
                                value = resolvedPkg,
                                stageLabel = "OPENING",
                            ),
                        )
                        add(
                            MacroStep(
                                type = MacroStepType.WAIT_FOR_WINDOW,
                                target = resolvedPkg,
                                stageLabel = "WAITING",
                            ),
                        )
                        add(
                            MacroStep(
                                type = MacroStepType.TAP_NODE,
                                target = "search",
                                stageLabel = "SEARCHING",
                                specialMatcher = MacroSpecialMatcher.SEARCH_TRIGGER,
                            ),
                        )
                        add(
                            MacroStep(
                                type = MacroStepType.TYPE_TEXT,
                                target = "search",
                                value = request.query,
                                stageLabel = "TYPING",
                            ),
                        )
                        add(
                            MacroStep(
                                type = MacroStepType.SUBMIT_OR_SEND,
                                stageLabel = "SEARCHED",
                            ),
                        )
                        if (request.autoPlay) {
                            add(
                                MacroStep(
                                    type = MacroStepType.DELAY,
                                    value = "550",
                                    stageLabel = "LOADING",
                                ),
                            )
                            add(
                                MacroStep(
                                    type = MacroStepType.TAP_NODE,
                                    target = request.query,
                                    value = if (request.allowShorts) "shorts" else "",
                                    stageLabel = "PLAYING",
                                    specialMatcher = MacroSpecialMatcher.UNIVERSAL_FIRST_PLAYABLE,
                                ),
                            )
                        }
                    }
                    MacroPlan(
                        title = if (request.autoPlay) {
                            "${request.appName} Play Macro"
                        } else {
                            "${request.appName} Search Macro"
                        },
                        prefixTag = prefix,
                        steps = steps,
                        completionSpoken = if (request.autoPlay) {
                            "Playing ${request.query} on ${request.appName}."
                        } else {
                            "Searched for ${request.query} on ${request.appName}."
                        },
                        showTapBadgesOnFailure = request.autoPlay,
                    )
                }

                is AppMacroRequest.CrossAppAiPrompt -> {
                    val appName = request.target.displayName
                    val pkgCsv = request.target.packages.joinToString(",")
                    val steps = listOf(
                        MacroStep(
                            type = MacroStepType.LAUNCH_APP,
                            target = appName,
                            value = pkgCsv,
                            stageLabel = "Opening $appName...",
                            abortOnMismatchMessage = "$appName isn't installed on this device.",
                        ),
                        MacroStep(
                            type = MacroStepType.WAIT_FOR_WINDOW,
                            target = pkgCsv,
                            stageLabel = "Opening $appName...",
                            abortOnMismatchMessage = "Timed out waiting for $appName to open.",
                        ),
                        MacroStep(
                            type = MacroStepType.DELAY,
                            value = "450",
                            stageLabel = "Opening $appName...",
                            optional = true,
                        ),
                        MacroStep(
                            type = MacroStepType.TAP_NODE,
                            target = "ai_prompt",
                            stageLabel = "Entering prompt...",
                            specialMatcher = MacroSpecialMatcher.AI_PROMPT_INPUT,
                            optional = true,
                        ),
                        MacroStep(
                            type = MacroStepType.TYPE_TEXT,
                            target = "ai_prompt",
                            value = request.prompt,
                            stageLabel = "Entering prompt...",
                            abortOnMismatchMessage = "Couldn't enter your prompt in $appName.",
                        ),
                        MacroStep(
                            type = MacroStepType.DELAY,
                            value = "200",
                            stageLabel = "Sending prompt...",
                            optional = true,
                        ),
                        MacroStep(
                            type = MacroStepType.TAP_NODE,
                            target = "send",
                            stageLabel = "Sending prompt...",
                            specialMatcher = MacroSpecialMatcher.AI_SEND_BUTTON,
                            abortOnMismatchMessage = "Couldn't find the Send button in $appName.",
                        ),
                        MacroStep(
                            type = MacroStepType.WAIT_FOR_AI_RESPONSE,
                            target = "$appName|$pkgCsv",
                            value = request.prompt,
                            stageLabel = "Waiting for response...",
                            abortOnMismatchMessage = "Timed out waiting for $appName to finish responding.",
                        ),
                        MacroStep(
                            type = MacroStepType.HARVEST_AND_SAVE_AI_RESPONSE,
                            target = "$appName|${request.saveToConsole}|${request.returnToZio}",
                            value = request.prompt,
                            stageLabel = if (request.saveToConsole) "Saved to Console" else "Response captured",
                            abortOnMismatchMessage = "Couldn't harvest $appName's response.",
                        ),
                    )
                    MacroPlan(
                        title = "$appName AI Bridge",
                        prefixTag = appName.uppercase(Locale.US),
                        steps = steps,
                        completionSpoken = if (request.saveToConsole) {
                            "Saved $appName's response to Console Archive."
                        } else {
                            "Captured $appName's response."
                        },
                        useStageBannerDirectly = true,
                    )
                }

                is AppMacroRequest.CustomMacro -> {
                    val prefix = request.macro.title.uppercase(Locale.US).take(14)
                    val resolvedSteps = request.macro.steps.map { step ->
                        val resolvedValue = if (request.queryArgument.isNotBlank()) {
                            step.value.replace("{query}", request.queryArgument)
                        } else {
                            step.value
                        }
                        val resolvedTarget = if (request.queryArgument.isNotBlank()) {
                            step.target.replace("{query}", request.queryArgument)
                        } else {
                            step.target
                        }
                        if (step.type == MacroStepType.TAP_NODE &&
                            resolvedTarget.equals("search", ignoreCase = true) &&
                            step.specialMatcher == MacroSpecialMatcher.NONE
                        ) {
                            step.copy(
                                target = resolvedTarget,
                                value = resolvedValue,
                                specialMatcher = MacroSpecialMatcher.SEARCH_TRIGGER,
                            )
                        } else {
                            step.copy(target = resolvedTarget, value = resolvedValue)
                        }
                    }.filter { !(it.type == MacroStepType.CONFIRM_VOICE && !confirmBeforeSending) }
                    MacroPlan(
                        title = request.macro.title,
                        prefixTag = prefix,
                        steps = resolvedSteps,
                        completionSpoken = "Completed ${request.macro.title}.",
                    )
                }
            }
        }

        /**
         * Post-deep-link handoff plan used after launching
         * `https://www.youtube.com/results?search_query=...` into YouTube.
         * Waits for results, strictly skips ads/sponsored/filter chips/shorts shelf,
         * and falls back to numbered tap badges on failure or timeout.
         */
        fun buildYouTubeAutoPlayAfterDeepLinkPlan(
            query: String,
            allowShorts: Boolean = false,
        ): MacroPlan {
            val steps = listOf(
                MacroStep(
                    type = MacroStepType.WAIT_FOR_WINDOW,
                    target = MediaSearchPlayRouter.YOUTUBE_PACKAGE,
                    stageLabel = "OPENING",
                ),
                MacroStep(
                    type = MacroStepType.DELAY,
                    value = "650",
                    stageLabel = "LOADING",
                ),
                MacroStep(
                    type = MacroStepType.TAP_NODE,
                    target = query,
                    value = if (allowShorts) "shorts" else "",
                    stageLabel = "PLAYING",
                    specialMatcher = MacroSpecialMatcher.YOUTUBE_FIRST_NON_AD,
                ),
            )
            return MacroPlan(
                title = "YouTube Auto-Play",
                prefixTag = "YOUTUBE",
                steps = steps,
                completionSpoken = "Playing $query on YouTube.",
                showTapBadgesOnFailure = true,
            )
        }
    }
}
