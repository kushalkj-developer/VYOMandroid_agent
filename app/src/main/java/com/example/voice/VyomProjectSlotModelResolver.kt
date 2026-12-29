package com.example.voice

import com.example.vyomcore.VyomApiProjectSlot

data class ProjectSlotModelResolution(
    val effectiveModelId: String,
    val selectedByUser: Boolean,
    val isDefaultResolved: Boolean,
    val notice: String? = null,
)

data class ProjectSlotValidationResult(
    val validatedSelections: Map<VyomApiProjectSlot, String>,
    val notices: Map<VyomApiProjectSlot, String>,
)

/**
 * Resolves and validates per-slot models for the 5 project APIs (API-1..API-5).
 *
 * Defaults when nothing is selected:
 * - API-1 Router, API-2 Device, API-4 Chat -> `gemini-3.5-flash-lite`
 * - API-3 Research, API-5 Agent -> a Flash model from the fetched list
 *
 * Never silently invents a replacement model if the expected default is absent from
 * [availableModels]; instead returns an empty [ProjectSlotModelResolution.effectiveModelId]
 * and an explicit notice explaining what is missing.
 */
object VyomProjectSlotModelResolver {

    const val DEFAULT_FLASH_LITE_MODEL_ID = "gemini-3.5-flash-lite"

    fun requiresExactFlashLiteDefault(slot: VyomApiProjectSlot): Boolean = when (slot) {
        VyomApiProjectSlot.ROUTER,
        VyomApiProjectSlot.DEVICE,
        VyomApiProjectSlot.CHAT,
        -> true
        VyomApiProjectSlot.RESEARCH,
        VyomApiProjectSlot.AGENT,
        -> false
    }

    fun availableTextModels(availableModels: List<GeminiAvailableModel>): List<GeminiAvailableModel> =
        GeminiModelSelector.textCapableModels(availableModels)

    fun resolveForSlot(
        slot: VyomApiProjectSlot,
        savedSelection: String,
        availableModels: List<GeminiAvailableModel>,
    ): ProjectSlotModelResolution {
        val textModels = availableTextModels(availableModels)
        val cleanSaved = GeminiModelSelector.normalizeModelId(savedSelection)

        if (cleanSaved.isNotEmpty()) {
            if (availableModels.isEmpty()) {
                return ProjectSlotModelResolution(
                    effectiveModelId = cleanSaved,
                    selectedByUser = true,
                    isDefaultResolved = false,
                    notice = null,
                )
            }
            val matched = textModels.firstOrNull { it.id.equals(cleanSaved, ignoreCase = true) }
            if (matched != null) {
                return ProjectSlotModelResolution(
                    effectiveModelId = matched.id,
                    selectedByUser = true,
                    isDefaultResolved = false,
                    notice = null,
                )
            }
            val defaultResolution = resolveDefaultFromFetched(slot, textModels, hasFetchedModels = true)
            val notice = buildString {
                append("Saved ${slot.badge} model '$cleanSaved' is not in the fetched model list.")
                if (!defaultResolution.notice.isNullOrBlank()) {
                    append(' ')
                    append(defaultResolution.notice)
                }
            }
            return defaultResolution.copy(notice = notice)
        }

        return resolveDefaultFromFetched(
            slot = slot,
            textModels = textModels,
            hasFetchedModels = availableModels.isNotEmpty(),
        )
    }

    fun validateSelections(
        selections: Map<VyomApiProjectSlot, String>,
        apiModels: List<GeminiAvailableModel>,
    ): ProjectSlotValidationResult {
        val textModels = availableTextModels(apiModels)
        val validated = LinkedHashMap<VyomApiProjectSlot, String>()
        val notices = LinkedHashMap<VyomApiProjectSlot, String>()

        VyomApiProjectSlot.entries.forEach { slot ->
            val savedRaw = GeminiModelSelector.normalizeModelId(selections[slot].orEmpty())
            if (savedRaw.isNotEmpty()) {
                if (apiModels.isEmpty()) {
                    validated[slot] = savedRaw
                } else {
                    val matched = textModels.firstOrNull { it.id.equals(savedRaw, ignoreCase = true) }
                    if (matched != null) {
                        validated[slot] = matched.id
                    } else {
                        validated[slot] = ""
                        val defaultRes = resolveDefaultFromFetched(slot, textModels, hasFetchedModels = true)
                        notices[slot] = buildString {
                            append("Saved ${slot.badge} model '$savedRaw' is no longer returned by the API.")
                            if (!defaultRes.notice.isNullOrBlank()) {
                                append(' ')
                                append(defaultRes.notice)
                            } else {
                                append(" Using default '${defaultRes.effectiveModelId}'.")
                            }
                        }
                    }
                }
            } else {
                validated[slot] = ""
                if (apiModels.isNotEmpty()) {
                    val defaultRes = resolveDefaultFromFetched(slot, textModels, hasFetchedModels = true)
                    defaultRes.notice?.let { notices[slot] = it }
                }
            }
        }

        return ProjectSlotValidationResult(
            validatedSelections = validated,
            notices = notices,
        )
    }

    private fun resolveDefaultFromFetched(
        slot: VyomApiProjectSlot,
        textModels: List<GeminiAvailableModel>,
        hasFetchedModels: Boolean,
    ): ProjectSlotModelResolution {
        if (!hasFetchedModels) {
            val missingMsg = if (requiresExactFlashLiteDefault(slot)) {
                "Model list not fetched yet — default '$DEFAULT_FLASH_LITE_MODEL_ID' cannot be verified."
            } else {
                "Model list not fetched yet — no Flash model can be resolved from fetched list."
            }
            return ProjectSlotModelResolution(
                effectiveModelId = "",
                selectedByUser = false,
                isDefaultResolved = false,
                notice = missingMsg,
            )
        }

        return if (requiresExactFlashLiteDefault(slot)) {
            val matched = textModels.firstOrNull {
                it.id.equals(DEFAULT_FLASH_LITE_MODEL_ID, ignoreCase = true)
            }
            if (matched != null) {
                ProjectSlotModelResolution(
                    effectiveModelId = matched.id,
                    selectedByUser = false,
                    isDefaultResolved = true,
                    notice = null,
                )
            } else {
                ProjectSlotModelResolution(
                    effectiveModelId = "",
                    selectedByUser = false,
                    isDefaultResolved = false,
                    notice = "Default model '$DEFAULT_FLASH_LITE_MODEL_ID' does not exist in the fetched model list for ${slot.badge}. Choose a model from the list.",
                )
            }
        } else {
            val standardFlash = textModels.firstOrNull {
                it.id.contains("flash", ignoreCase = true) &&
                    !it.id.contains("flash-lite", ignoreCase = true)
            } ?: textModels.firstOrNull {
                it.id.contains("flash", ignoreCase = true)
            }
            if (standardFlash != null) {
                ProjectSlotModelResolution(
                    effectiveModelId = standardFlash.id,
                    selectedByUser = false,
                    isDefaultResolved = true,
                    notice = null,
                )
            } else {
                ProjectSlotModelResolution(
                    effectiveModelId = "",
                    selectedByUser = false,
                    isDefaultResolved = false,
                    notice = "No Flash model exists in the fetched model list for ${slot.badge}. Choose a model from the list.",
                )
            }
        }
    }
}
