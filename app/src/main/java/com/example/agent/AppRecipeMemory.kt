package com.example.agent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * Single verified UI interaction step cached inside an [AppUiRecipe].
 */
data class AppRecipeStep(
    val action: AgentActionType,
    val expectedPackage: String = "",
    val resourceId: String = "",
    val targetLabel: String = "",
    val normalizedX: Int? = null,
    val normalizedY: Int? = null,
    val textTemplate: String = "",
    val appendText: Boolean = false,
    val submit: Boolean = false,
    val direction: String = "DOWN",
    val navTarget: String = "BACK",
    val appName: String = "",
)

/**
 * Verified per-package UI recipe for non-sensitive recurring flows (0-LLM fast path).
 */
data class AppUiRecipe(
    val id: String = UUID.randomUUID().toString(),
    val normalizedGoalPattern: String,
    val sampleGoal: String,
    val primaryPackage: String,
    val hasDynamicQuery: Boolean = false,
    val steps: List<AppRecipeStep>,
    val successCount: Int = 1,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastUsedAtMs: Long = System.currentTimeMillis(),
)

data class AppRecipeMatch(
    val recipe: AppUiRecipe,
    val dynamicQuery: String? = null,
)

interface AppRecipeStore {
    fun load(): List<AppUiRecipe>
    fun save(recipes: List<AppUiRecipe>)
    fun clear()
}

class InMemoryAppRecipeStore : AppRecipeStore {
    private var cache: List<AppUiRecipe> = emptyList()

    @Synchronized
    override fun load(): List<AppUiRecipe> = cache

    @Synchronized
    override fun save(recipes: List<AppUiRecipe>) {
        cache = recipes
    }

    @Synchronized
    override fun clear() {
        cache = emptyList()
    }
}

class FileAppRecipeStore(context: Context) : AppRecipeStore {
    private val file = File(context.applicationContext.filesDir, FILE_NAME)

    @Synchronized
    override fun load(): List<AppUiRecipe> {
        return try {
            if (!file.exists()) return emptyList()
            AppRecipeCodec.decode(file.readText())
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    override fun save(recipes: List<AppUiRecipe>) {
        try {
            val encoded = AppRecipeCodec.encode(recipes)
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(encoded)
            if (!tmp.renameTo(file)) {
                file.writeText(encoded)
                tmp.delete()
            }
        } catch (_: Exception) {
            // Best-effort atomic persistence.
        }
    }

    @Synchronized
    override fun clear() {
        try {
            if (file.exists()) file.delete()
        } catch (_: Exception) {
            // Already removed.
        }
    }

    companion object {
        private const val FILE_NAME = "vyom_app_recipes.json"
    }
}

internal object AppRecipeCodec {
    fun encode(recipes: List<AppUiRecipe>): String {
        val arr = JSONArray()
        recipes.forEach { r ->
            val stepsArr = JSONArray()
            r.steps.forEach { s ->
                stepsArr.put(
                    JSONObject().apply {
                        put("action", s.action.wireName)
                        put("expectedPackage", s.expectedPackage)
                        put("resourceId", s.resourceId)
                        put("targetLabel", s.targetLabel)
                        if (s.normalizedX != null) put("normalizedX", s.normalizedX)
                        if (s.normalizedY != null) put("normalizedY", s.normalizedY)
                        put("textTemplate", s.textTemplate)
                        put("appendText", s.appendText)
                        put("submit", s.submit)
                        put("direction", s.direction)
                        put("navTarget", s.navTarget)
                        put("appName", s.appName)
                    },
                )
            }
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("normalizedGoalPattern", r.normalizedGoalPattern)
                    put("sampleGoal", r.sampleGoal)
                    put("primaryPackage", r.primaryPackage)
                    put("hasDynamicQuery", r.hasDynamicQuery)
                    put("steps", stepsArr)
                    put("successCount", r.successCount)
                    put("createdAtMs", r.createdAtMs)
                    put("lastUsedAtMs", r.lastUsedAtMs)
                },
            )
        }
        return arr.toString()
    }

    fun decode(raw: String?): List<AppUiRecipe> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val pattern = obj.optString("normalizedGoalPattern").trim()
                    val stepsArr = obj.optJSONArray("steps") ?: continue
                    val steps = buildList {
                        for (j in 0 until stepsArr.length()) {
                            val st = stepsArr.optJSONObject(j) ?: continue
                            val action = AgentActionType.fromWireName(st.optString("action")) ?: continue
                            add(
                                AppRecipeStep(
                                    action = action,
                                    expectedPackage = st.optString("expectedPackage").trim(),
                                    resourceId = st.optString("resourceId").trim(),
                                    targetLabel = st.optString("targetLabel").trim(),
                                    normalizedX = if (st.has("normalizedX") && !st.isNull("normalizedX")) st.optInt("normalizedX") else null,
                                    normalizedY = if (st.has("normalizedY") && !st.isNull("normalizedY")) st.optInt("normalizedY") else null,
                                    textTemplate = st.optString("textTemplate"),
                                    appendText = st.optBoolean("appendText", false),
                                    submit = st.optBoolean("submit", false),
                                    direction = st.optString("direction", "DOWN").ifBlank { "DOWN" },
                                    navTarget = st.optString("navTarget", "BACK").ifBlank { "BACK" },
                                    appName = st.optString("appName").trim(),
                                ),
                            )
                        }
                    }
                    if (pattern.isEmpty() || steps.isEmpty()) continue
                    add(
                        AppUiRecipe(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            normalizedGoalPattern = pattern,
                            sampleGoal = obj.optString("sampleGoal").ifBlank { pattern },
                            primaryPackage = obj.optString("primaryPackage").trim(),
                            hasDynamicQuery = obj.optBoolean("hasDynamicQuery", false),
                            steps = steps,
                            successCount = obj.optInt("successCount", 1).coerceAtLeast(1),
                            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                            lastUsedAtMs = obj.optLong("lastUsedAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/**
 * Recorded verified UI execution pair used to distill reusable recipes after Goal Verification passes.
 */
data class RecordedMissionStep(
    val plannedStep: AgentPlannedStep,
    val beforeObs: AgentObservationSnapshot,
    val riskLevel: AgentRiskLevel,
)

/**
 * Caches verified, non-sensitive per-package UI recipes for 0-LLM native replay, and
 * automatically invalidates any recipe on first UI/package/safety mismatch.
 */
class AppRecipeMemory(
    private var store: AppRecipeStore = InMemoryAppRecipeStore(),
) {
    @Volatile
    private var recipes: List<AppUiRecipe> = store.load()

    @Synchronized
    fun attachStore(newStore: AppRecipeStore) {
        store = newStore
        recipes = newStore.load()
    }

    @Synchronized
    fun listRecipes(): List<AppUiRecipe> = recipes

    @Synchronized
    fun clearAll() {
        recipes = emptyList()
        store.clear()
    }

    @Synchronized
    fun findMatch(
        goal: String,
        blockedPackages: Set<String> = emptySet(),
    ): AppRecipeMatch? {
        if (!isGoalSafeToCache(goal)) return null
        val (pattern, runtimeQuery) = normalizeGoalToTemplate(goal)
        if (pattern.isEmpty()) return null
        val now = System.currentTimeMillis()
        val match = recipes
            .asSequence()
            .filter { (now - it.lastUsedAtMs) <= RECIPE_TTL_MS }
            .filter { it.normalizedGoalPattern == pattern }
            .filter { it.steps.isNotEmpty() }
            .filter { it.primaryPackage.isBlank() || !isPackageSensitiveOrBlocked(it.primaryPackage, blockedPackages) }
            .maxWithOrNull(compareBy<AppUiRecipe> { it.successCount }.thenBy { it.lastUsedAtMs })
            ?: return null
        return AppRecipeMatch(recipe = match, dynamicQuery = runtimeQuery)
    }

    @Synchronized
    fun invalidateRecipe(recipeId: String): Boolean {
        val before = recipes.size
        val updated = recipes.filterNot { it.id == recipeId }
        if (updated.size == before) return false
        recipes = updated
        store.save(updated)
        return true
    }

    @Synchronized
    fun markRecipeReused(recipeId: String) {
        val now = System.currentTimeMillis()
        var changed = false
        val updated = recipes.map { r ->
            if (r.id == recipeId) {
                changed = true
                r.copy(successCount = r.successCount + 1, lastUsedAtMs = now)
            } else {
                r
            }
        }
        if (changed) {
            recipes = updated.sortedByDescending { it.lastUsedAtMs }
            store.save(recipes)
        }
    }

    @Synchronized
    fun recordVerifiedMission(
        goal: String,
        recordedSteps: List<RecordedMissionStep>,
        blockedPackages: Set<String> = emptySet(),
    ): AppUiRecipe? {
        if (!isGoalSafeToCache(goal)) return null
        if (recordedSteps.isEmpty()) return null
        if (recordedSteps.any { it.riskLevel == AgentRiskLevel.HIGH_RISK }) return null
        if (recordedSteps.any {
                it.plannedStep.action == AgentActionType.ASK_USER ||
                    it.plannedStep.action == AgentActionType.DELEGATE_PC
            }
        ) {
            return null
        }

        val (pattern, rawQuery) = normalizeGoalToTemplate(goal)
        if (pattern.isEmpty()) return null

        val converted = mutableListOf<AppRecipeStep>()
        var primaryPkg = ""
        for (item in recordedSteps) {
            val step = item.plannedStep
            val obs = item.beforeObs
            if (obs.screenKind == AgentScreenKind.PERMISSION_DIALOG ||
                obs.screenKind == AgentScreenKind.LOGIN_WALL
            ) {
                return null
            }
            if (obs.packageName.isNotBlank() && isPackageSensitiveOrBlocked(obs.packageName, blockedPackages)) {
                return null
            }
            if (step.action != AgentActionType.OPEN_APP && obs.packageName.isNotBlank()) {
                primaryPkg = obs.packageName
            }
            if (step.action !in CACHEABLE_ACTIONS) continue

            val matchedNode = resolveNodeFromObs(step, obs)
            if (matchedNode?.isPassword == true || !isNodeSafeToCache(matchedNode)) {
                return null
            }
            if (step.action == AgentActionType.TYPE_TEXT) {
                if (!isTextSafeToCache(step.text, matchedNode, obs.packageName)) return null
            }

            val textTemplate = when {
                step.action != AgentActionType.TYPE_TEXT -> ""
                !rawQuery.isNullOrBlank() && step.text.trim().equals(rawQuery.trim(), ignoreCase = true) -> QUERY_PLACEHOLDER
                else -> step.text
            }

            converted += AppRecipeStep(
                action = step.action,
                expectedPackage = obs.packageName,
                resourceId = matchedNode?.resourceId.orEmpty(),
                targetLabel = matchedNode?.label?.ifBlank { step.targetLabel } ?: step.targetLabel,
                normalizedX = if (step.action == AgentActionType.TAP_XY) step.normalizedX else null,
                normalizedY = if (step.action == AgentActionType.TAP_XY) step.normalizedY else null,
                textTemplate = textTemplate,
                appendText = step.appendText,
                submit = step.submit,
                direction = step.direction,
                navTarget = step.navTarget,
                appName = step.appName,
            )
        }

        // Require at least one in-app step beyond just OPEN_APP, and keep bounded length.
        val hasInAppAction = converted.any { it.action != AgentActionType.OPEN_APP }
        if (!hasInAppAction || converted.size > MAX_RECIPE_STEPS) return null

        val now = System.currentTimeMillis()
        val existingIdx = recipes.indexOfFirst {
            it.normalizedGoalPattern == pattern && it.primaryPackage.equals(primaryPkg, ignoreCase = true)
        }
        val stored = if (existingIdx >= 0) {
            val prev = recipes[existingIdx]
            prev.copy(
                sampleGoal = goal.trim(),
                hasDynamicQuery = !rawQuery.isNullOrBlank(),
                steps = converted,
                successCount = prev.successCount + 1,
                lastUsedAtMs = now,
            )
        } else {
            AppUiRecipe(
                normalizedGoalPattern = pattern,
                sampleGoal = goal.trim(),
                primaryPackage = primaryPkg,
                hasDynamicQuery = !rawQuery.isNullOrBlank(),
                steps = converted,
                successCount = 1,
                createdAtMs = now,
                lastUsedAtMs = now,
            )
        }

        val updated = buildList {
            add(stored)
            recipes.forEachIndexed { idx, r ->
                if (idx != existingIdx) add(r)
            }
        }.sortedByDescending { it.lastUsedAtMs }.take(MAX_RECIPES)

        recipes = updated
        store.save(updated)
        return stored
    }

    /**
     * Resolves a single cached [AppRecipeStep] against live [obs]. Returns null on any package,
     * screen-kind, safety, or node mismatch so the caller can invalidate the recipe and hand off
     * seamlessly to the live LLM planner.
     */
    fun resolveStepForReplay(
        recipeStep: AppRecipeStep,
        obs: AgentObservationSnapshot,
        dynamicQuery: String?,
        blockedPackages: Set<String> = emptySet(),
    ): AgentPlannedStep? {
        if (obs.packageName.isNotBlank() && isPackageSensitiveOrBlocked(obs.packageName, blockedPackages)) {
            return null
        }
        if (obs.screenKind == AgentScreenKind.PERMISSION_DIALOG ||
            obs.screenKind == AgentScreenKind.LOGIN_WALL ||
            obs.screenKind == AgentScreenKind.POPUP_OVERLAY ||
            obs.screenKind == AgentScreenKind.EMPTY_SPLASH
        ) {
            return null
        }

        if (recipeStep.action != AgentActionType.OPEN_APP &&
            recipeStep.expectedPackage.isNotBlank() &&
            !obs.packageName.equals(recipeStep.expectedPackage, ignoreCase = true)
        ) {
            return null
        }

        val candidate = when (recipeStep.action) {
            AgentActionType.OPEN_APP -> {
                if (recipeStep.appName.isBlank()) return null
                AgentPlannedStep(
                    action = AgentActionType.OPEN_APP,
                    appName = recipeStep.appName,
                    targetLabel = recipeStep.appName,
                    badge = "RECIPE OPEN",
                    reasoning = "Zero-LLM recipe: opening ${recipeStep.appName}.",
                )
            }

            AgentActionType.TAP_NODE -> {
                val liveNode = matchLiveNode(recipeStep, obs) ?: return null
                AgentPlannedStep(
                    action = AgentActionType.TAP_NODE,
                    nodeId = liveNode.id,
                    targetLabel = liveNode.label.ifBlank { recipeStep.targetLabel },
                    badge = "RECIPE TAP",
                    reasoning = "Zero-LLM recipe: tapping verified node.",
                )
            }

            AgentActionType.TYPE_TEXT -> {
                val liveNode = if (recipeStep.resourceId.isNotBlank() || recipeStep.targetLabel.isNotBlank()) {
                    matchLiveNode(recipeStep, obs) ?: return null
                } else {
                    obs.nodes.firstOrNull { !it.isPassword && (it.editable || it.focused) } ?: return null
                }
                if (liveNode.isPassword) return null
                val resolvedText = if (recipeStep.textTemplate == QUERY_PLACEHOLDER) {
                    dynamicQuery?.trim()?.takeIf { it.isNotEmpty() } ?: return null
                } else {
                    recipeStep.textTemplate
                }
                if (resolvedText.isBlank()) return null
                AgentPlannedStep(
                    action = AgentActionType.TYPE_TEXT,
                    nodeId = liveNode.id,
                    targetLabel = liveNode.label.ifBlank { recipeStep.targetLabel },
                    text = resolvedText,
                    appendText = recipeStep.appendText,
                    submit = recipeStep.submit,
                    badge = "RECIPE TYPE",
                    reasoning = "Zero-LLM recipe: typing verified payload.",
                )
            }

            AgentActionType.TAP_XY -> {
                val nx = recipeStep.normalizedX ?: return null
                val ny = recipeStep.normalizedY ?: return null
                if (recipeStep.expectedPackage.isBlank()) return null
                AgentPlannedStep(
                    action = AgentActionType.TAP_XY,
                    targetLabel = recipeStep.targetLabel,
                    normalizedX = nx,
                    normalizedY = ny,
                    badge = "RECIPE XY",
                    reasoning = "Zero-LLM recipe: tapping verified coordinates.",
                )
            }

            AgentActionType.SCROLL -> AgentPlannedStep(
                action = AgentActionType.SCROLL,
                direction = recipeStep.direction,
                badge = "RECIPE SCROLL",
                reasoning = "Zero-LLM recipe: scrolling ${recipeStep.direction}.",
            )

            AgentActionType.GLOBAL_NAV -> AgentPlannedStep(
                action = AgentActionType.GLOBAL_NAV,
                navTarget = recipeStep.navTarget,
                badge = "RECIPE NAV",
                reasoning = "Zero-LLM recipe: global ${recipeStep.navTarget}.",
            )

            else -> return null
        }

        // Strict safety guard: never execute a HIGH_RISK step from cached recipe replay.
        val risk = AgentSafetyGuard.classifyRisk(candidate, activePackage = obs.packageName, obs = obs)
        if (risk == AgentRiskLevel.HIGH_RISK) {
            return null
        }
        return candidate
    }

    private fun resolveNodeFromObs(step: AgentPlannedStep, obs: AgentObservationSnapshot): AgentObservationNode? {
        if (step.nodeId.isNotBlank()) {
            obs.nodes.firstOrNull { it.id == step.nodeId }?.let { return it }
        }
        if (step.targetLabel.isNotBlank()) {
            val needle = step.targetLabel.trim()
            obs.nodes.firstOrNull { it.label.equals(needle, ignoreCase = true) }?.let { return it }
            obs.nodes.firstOrNull { it.label.contains(needle, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    private fun matchLiveNode(step: AppRecipeStep, obs: AgentObservationSnapshot): AgentObservationNode? {
        val candidates = obs.nodes.filter { !it.isPassword }
        if (step.resourceId.isNotBlank()) {
            val byId = candidates.filter { it.resourceId.equals(step.resourceId, ignoreCase = true) }
            if (byId.size == 1) return byId.first()
            if (byId.size > 1 && step.targetLabel.isNotBlank()) {
                byId.firstOrNull { it.label.equals(step.targetLabel, ignoreCase = true) }?.let { return it }
                byId.firstOrNull { it.label.contains(step.targetLabel, ignoreCase = true) }?.let { return it }
            }
            if (byId.isNotEmpty() && step.targetLabel.isBlank()) return byId.first()
        }
        if (step.targetLabel.isNotBlank()) {
            candidates.firstOrNull { it.label.equals(step.targetLabel, ignoreCase = true) }?.let { return it }
            candidates.firstOrNull { it.label.contains(step.targetLabel, ignoreCase = true) }?.let { return it }
        }
        return null
    }

    companion object {
        const val QUERY_PLACEHOLDER = "{{QUERY}}"
        private const val MAX_RECIPES = 60
        private const val MAX_RECIPE_STEPS = 8
        private const val RECIPE_TTL_MS = 30L * 24L * 60L * 60L * 1000L

        private val CACHEABLE_ACTIONS = setOf(
            AgentActionType.OPEN_APP,
            AgentActionType.TAP_NODE,
            AgentActionType.TAP_XY,
            AgentActionType.TYPE_TEXT,
            AgentActionType.SCROLL,
            AgentActionType.GLOBAL_NAV,
        )

        private val SENSITIVE_GOAL_REGEX = Regex(
            """(?i)\b(?:password|passcode|otp|cvv|pin|upi|pay|payment|checkout|place\s+order|confirm\s+order|buy\s+now|purchase|transfer|send\s+money|recharge|send\s+(?:an?\s+)?(?:email|mail|message|msg|sms|text|whatsapp|dm)|whatsapp\s+(?:message\s+)?to|delete|uninstall|factory\s+reset|wipe|format|bhej|bhejo|bhej\s+do|pay\s*karo|order\s*karo|delete\s*karo|bank|banking)\b""",
        )

        private val SENSITIVE_PACKAGE_TOKENS = listOf(
            "bank", "upi", "wallet", "paytm", "phonepe", "tez", "paisa",
            "authenticator", "1password", "bitwarden", "lastpass", "keepass",
        )

        private val SENSITIVE_TEXT_REGEX = Regex("""\b\d{4,8}\b""")

        val shared: AppRecipeMemory by lazy { AppRecipeMemory(InMemoryAppRecipeStore()) }

        @Volatile
        private var diskInitialized = false

        fun init(context: Context) {
            if (diskInitialized) return
            synchronized(this) {
                if (diskInitialized) return
                shared.attachStore(FileAppRecipeStore(context.applicationContext))
                diskInitialized = true
            }
        }

        fun isGoalSafeToCache(goal: String): Boolean {
            val clean = goal.trim()
            if (clean.length < 6) return false
            if (SENSITIVE_GOAL_REGEX.containsMatchIn(clean)) return false
            if (AgentSafetyGuard.isOutboundMessageOrEmailCommand(clean)) return false
            return true
        }

        fun isPackageSensitiveOrBlocked(packageName: String, blockedPackages: Set<String>): Boolean {
            if (AgentSafetyGuard.isPackageBlocked(packageName, blockedPackages)) return true
            val lower = packageName.trim().lowercase(Locale.US)
            return SENSITIVE_PACKAGE_TOKENS.any { lower.contains(it) }
        }

        internal fun isTextSafeToCache(
            text: String,
            targetNode: AgentObservationNode?,
            packageName: String,
        ): Boolean {
            if (targetNode?.isPassword == true) return false
            if (SENSITIVE_GOAL_REGEX.containsMatchIn(text)) return false
            val lbl = targetNode?.label.orEmpty().lowercase(Locale.US)
            val res = targetNode?.resourceId.orEmpty().lowercase(Locale.US)
            if (lbl.contains("otp") || lbl.contains("pin") || lbl.contains("password") ||
                res.contains("otp") || res.contains("pin") || res.contains("password")
            ) {
                return false
            }
            if (SENSITIVE_TEXT_REGEX.containsMatchIn(text.trim()) &&
                (lbl.contains("code") || lbl.contains("verify") || packageName.contains("auth"))
            ) {
                return false
            }
            return true
        }

        private fun isNodeSafeToCache(node: AgentObservationNode?): Boolean {
            if (node == null) return true
            if (node.isPassword) return false
            val lbl = node.label.lowercase(Locale.US)
            val res = node.resourceId.lowercase(Locale.US)
            val combined = "$lbl $res"
            return !SENSITIVE_GOAL_REGEX.containsMatchIn(combined)
        }

        internal fun normalizeGoalToTemplate(goal: String): Pair<String, String?> {
            val clean = goal.trim().replace(Regex("""\s+"""), " ")
            if (clean.isEmpty()) return "" to null
            val payload = AgentGoalVerifier.extractExpectedQueryPayload(clean)
            val patternBase = if (!payload.isNullOrBlank()) {
                val idx = clean.lastIndexOf(payload, ignoreCase = true)
                if (idx >= 0) clean.replaceRange(idx, idx + payload.length, QUERY_PLACEHOLDER) else clean
            } else {
                clean
            }
            val normalized = patternBase
                .lowercase(Locale.US)
                .replace("'", "")
                .replace("\"", "")
                .replace(Regex("""[.!?]+$"""), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
            return normalized to payload?.trim()
        }
    }
}
