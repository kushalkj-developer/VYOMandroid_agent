package com.example.chatspace.data

import com.example.chatspace.model.AgentChecklistItem
import com.example.chatspace.model.AgentPlanProposal
import com.example.chatspace.model.AgentStepKind
import com.example.chatspace.model.AgentStepStatus
import com.example.chatspace.model.AgentTimelineStep
import com.example.chatspace.model.AttachmentKind
import com.example.chatspace.model.ChatAttachment
import com.example.chatspace.model.ChatMessage
import com.example.chatspace.model.ChatRole
import com.example.chatspace.model.ChatThread
import com.example.chatspace.model.ChatWorkspace
import com.example.chatspace.model.DiffResolution
import com.example.chatspace.model.ModelCapabilities
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.PendingFileDiff
import com.example.chatspace.model.ProviderApiType
import com.example.chatspace.search.SearchSource
import com.example.system.ConsoleBranch
import com.example.system.ConsoleEntryKind
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure JSON encoding/decoding, Console Archive migration converter, and Markdown/JSON export builders.
 */
object ChatSpaceCodec {
    const val MIGRATED_WORKSPACE_ID = "workspace_migrated_console"
    const val MIGRATED_WORKSPACE_NAME = "Migrated Console Archive"

    fun encodeProviders(list: List<ModelProviderConfig>): String {
        val arr = JSONArray()
        list.forEach { cfg ->
            arr.put(
                JSONObject().apply {
                    put("id", cfg.id)
                    put("name", cfg.name)
                    put("apiType", cfg.apiType.name)
                    put("baseUrl", cfg.baseUrl)
                    put("modelId", cfg.modelId)
                    put("enabled", cfg.enabled)
                    put("isDefault", cfg.isDefault)
                    put("inputCostPer1kUsd", cfg.inputCostPer1kUsd)
                    put("outputCostPer1kUsd", cfg.outputCostPer1kUsd)
                    put("keyPreview", cfg.keyPreview)
                    put("updatedAtMillis", cfg.updatedAtMillis)
                    put(
                        "capabilities",
                        JSONObject().apply {
                            put("tools", cfg.capabilities.tools)
                            put("vision", cfg.capabilities.vision)
                            put("imageGen", cfg.capabilities.imageGen)
                            put("videoGen", cfg.capabilities.videoGen)
                            put("thinking", cfg.capabilities.thinking)
                        },
                    )
                },
            )
        }
        return arr.toString()
    }

    fun decodeProviders(raw: String?): List<ModelProviderConfig> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val apiType = runCatching {
                        ProviderApiType.valueOf(o.optString("apiType", ProviderApiType.OPENAI_COMPAT.name))
                    }.getOrDefault(ProviderApiType.OPENAI_COMPAT)
                    val capObj = o.optJSONObject("capabilities")
                    add(
                        ModelProviderConfig(
                            id = o.optString("id").ifBlank { continue },
                            name = o.optString("name", ""),
                            apiType = apiType,
                            baseUrl = o.optString("baseUrl", ""),
                            modelId = o.optString("modelId", ""),
                            capabilities = ModelCapabilities(
                                tools = capObj?.optBoolean("tools", false) ?: false,
                                vision = capObj?.optBoolean("vision", false) ?: false,
                                imageGen = capObj?.optBoolean("imageGen", false) ?: false,
                                videoGen = capObj?.optBoolean("videoGen", false) ?: false,
                                thinking = capObj?.optBoolean("thinking", false) ?: false,
                            ),
                            enabled = o.optBoolean("enabled", true),
                            isDefault = o.optBoolean("isDefault", false),
                            inputCostPer1kUsd = o.optDouble("inputCostPer1kUsd", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                            outputCostPer1kUsd = o.optDouble("outputCostPer1kUsd", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                            keyPreview = o.optString("keyPreview", ""),
                            updatedAtMillis = o.optLong("updatedAtMillis", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeWorkspaces(list: List<ChatWorkspace>): String {
        val arr = JSONArray()
        list.forEach { ws ->
            arr.put(
                JSONObject().apply {
                    put("id", ws.id)
                    put("name", ws.name)
                    put("rootPath", ws.rootPath)
                    put("isSystemMigrated", ws.isSystemMigrated)
                    put("updatedAtMillis", ws.updatedAtMillis)
                },
            )
        }
        return arr.toString()
    }

    fun decodeWorkspaces(raw: String?): List<ChatWorkspace> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        ChatWorkspace(
                            id = o.optString("id").ifBlank { continue },
                            name = o.optString("name", "Workspace"),
                            rootPath = o.optString("rootPath", ""),
                            isSystemMigrated = o.optBoolean("isSystemMigrated", false),
                            updatedAtMillis = o.optLong("updatedAtMillis", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun encodeThreads(list: List<ChatThread>): String {
        val arr = JSONArray()
        list.forEach { thread ->
            arr.put(encodeThreadJson(thread))
        }
        return arr.toString()
    }

    fun encodeThreadJson(thread: ChatThread): JSONObject {
        val msgs = JSONArray()
        thread.messages.forEach { msg ->
            val atts = JSONArray()
            msg.attachments.forEach { att ->
                atts.put(
                    JSONObject().apply {
                        put("id", att.id)
                        put("kind", att.kind.name)
                        put("displayName", att.displayName)
                        put("mimeType", att.mimeType)
                        put("uriString", att.uriString)
                        put("byteSize", att.byteSize)
                        att.localPath?.let { put("localPath", it) }
                    },
                )
            }
            msgs.put(
                JSONObject().apply {
                    put("id", msg.id)
                    put("role", msg.role.name)
                    put("text", msg.text)
                    if (atts.length() > 0) put("attachments", atts)
                    msg.reasoningSummary?.let { put("reasoningSummary", it) }
                    msg.errorMessage?.let { put("errorMessage", it) }
                    msg.providerLabel?.let { put("providerLabel", it) }
                    msg.modelId?.let { put("modelId", it) }
                    put("timestampMillis", msg.timestampMillis)
                    put("inputTokens", msg.inputTokens)
                    put("outputTokens", msg.outputTokens)
                    put("costEstimateUsd", msg.costEstimateUsd)
                    if (msg.timelineSteps.isNotEmpty()) {
                        val tArr = JSONArray()
                        msg.timelineSteps.forEach { s ->
                            tArr.put(
                                JSONObject().apply {
                                    put("id", s.id)
                                    put("kind", s.kind.name)
                                    put("title", s.title)
                                    put("detail", s.detail)
                                    put("status", s.status.name)
                                    put("durationMs", s.durationMs)
                                    put("timestampMillis", s.timestampMillis)
                                },
                            )
                        }
                        put("timelineSteps", tArr)
                    }
                    if (msg.checklist.isNotEmpty()) {
                        val cArr = JSONArray()
                        msg.checklist.forEach { c ->
                            cArr.put(
                                JSONObject().apply {
                                    put("id", c.id)
                                    put("label", c.label)
                                    put("completed", c.completed)
                                },
                            )
                        }
                        put("checklist", cArr)
                    }
                    if (msg.fileDiffs.isNotEmpty()) {
                        val dArr = JSONArray()
                        msg.fileDiffs.forEach { d ->
                            dArr.put(
                                JSONObject().apply {
                                    put("id", d.id)
                                    put("relativePath", d.relativePath)
                                    put("oldContent", d.oldContent)
                                    put("newContent", d.newContent)
                                    put("unifiedDiff", d.unifiedDiff)
                                    put("resolution", d.resolution.name)
                                },
                            )
                        }
                        put("fileDiffs", dArr)
                    }
                    msg.planProposal?.let { p ->
                        put(
                            "planProposal",
                            JSONObject().apply {
                                put("id", p.id)
                                put("summary", p.summary)
                                put("steps", JSONArray(p.steps))
                                put("approved", p.approved)
                                put("rejected", p.rejected)
                            },
                        )
                    }
                    if (msg.searchSources.isNotEmpty()) {
                        val sArr = JSONArray()
                        msg.searchSources.forEach { src ->
                            sArr.put(
                                JSONObject().apply {
                                    put("title", src.title)
                                    put("url", src.url)
                                    put("snippet", src.snippet)
                                },
                            )
                        }
                        put("searchSources", sArr)
                    }
                },
            )
        }
        return JSONObject().apply {
            put("id", thread.id)
            put("workspaceId", thread.workspaceId)
            put("title", thread.title)
            put("pinned", thread.pinned)
            put("migratedFromConsole", thread.migratedFromConsole)
            thread.sourceConsoleBranchId?.let { put("sourceConsoleBranchId", it) }
            put("updatedAtMillis", thread.updatedAtMillis)
            put("messages", msgs)
        }
    }

    fun decodeThreads(raw: String?): List<ChatThread> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").ifBlank { continue }
                    val msgsArr = o.optJSONArray("messages") ?: JSONArray()
                    val messages = buildList {
                        for (j in 0 until msgsArr.length()) {
                            val m = msgsArr.optJSONObject(j) ?: continue
                            val role = runCatching {
                                ChatRole.valueOf(m.optString("role", ChatRole.USER.name))
                            }.getOrDefault(ChatRole.USER)
                            val attArr = m.optJSONArray("attachments") ?: JSONArray()
                            val attachments = buildList {
                                for (k in 0 until attArr.length()) {
                                    val a = attArr.optJSONObject(k) ?: continue
                                    val kind = runCatching {
                                        AttachmentKind.valueOf(a.optString("kind", AttachmentKind.FILE.name))
                                    }.getOrDefault(AttachmentKind.FILE)
                                    add(
                                        ChatAttachment(
                                            id = a.optString("id").ifBlank { continue },
                                            kind = kind,
                                            displayName = a.optString("displayName", "attachment"),
                                            mimeType = a.optString("mimeType", "application/octet-stream"),
                                            uriString = a.optString("uriString", ""),
                                            byteSize = a.optLong("byteSize", 0L),
                                            localPath = a.optString("localPath").takeIf { it.isNotBlank() },
                                        ),
                                    )
                                }
                            }
                            val timelineArr = m.optJSONArray("timelineSteps")
                            val timelineSteps = if (timelineArr != null) {
                                buildList {
                                    for (ti in 0 until timelineArr.length()) {
                                        val so = timelineArr.optJSONObject(ti) ?: continue
                                        add(
                                            AgentTimelineStep(
                                                id = so.optString("id").ifBlank { continue },
                                                kind = runCatching { AgentStepKind.valueOf(so.optString("kind")) }.getOrDefault(AgentStepKind.THINKING),
                                                title = so.optString("title", ""),
                                                detail = so.optString("detail", ""),
                                                status = runCatching { AgentStepStatus.valueOf(so.optString("status")) }.getOrDefault(AgentStepStatus.SUCCEEDED),
                                                durationMs = so.optLong("durationMs", 0L),
                                                timestampMillis = so.optLong("timestampMillis", 0L),
                                            ),
                                        )
                                    }
                                }
                            } else emptyList()
                            val checkArr = m.optJSONArray("checklist")
                            val checklist = if (checkArr != null) {
                                buildList {
                                    for (ci in 0 until checkArr.length()) {
                                        val co = checkArr.optJSONObject(ci) ?: continue
                                        add(
                                            AgentChecklistItem(
                                                id = co.optString("id").ifBlank { continue },
                                                label = co.optString("label", ""),
                                                completed = co.optBoolean("completed", false),
                                            ),
                                        )
                                    }
                                }
                            } else emptyList()
                            val diffsArr = m.optJSONArray("fileDiffs")
                            val fileDiffs = if (diffsArr != null) {
                                buildList {
                                    for (di in 0 until diffsArr.length()) {
                                        val dObj = diffsArr.optJSONObject(di) ?: continue
                                        add(
                                            PendingFileDiff(
                                                id = dObj.optString("id").ifBlank { continue },
                                                relativePath = dObj.optString("relativePath", ""),
                                                oldContent = dObj.optString("oldContent", ""),
                                                newContent = dObj.optString("newContent", ""),
                                                unifiedDiff = dObj.optString("unifiedDiff", ""),
                                                resolution = runCatching { DiffResolution.valueOf(dObj.optString("resolution")) }.getOrDefault(DiffResolution.PENDING),
                                            ),
                                        )
                                    }
                                }
                            } else emptyList()
                            val planObj = m.optJSONObject("planProposal")
                            val planProposal = if (planObj != null) {
                                val stepsArr = planObj.optJSONArray("steps")
                                val steps = buildList {
                                    if (stepsArr != null) {
                                        for (si in 0 until stepsArr.length()) {
                                            add(stepsArr.optString(si))
                                        }
                                    }
                                }
                                AgentPlanProposal(
                                    id = planObj.optString("id").ifBlank { "plan" },
                                    summary = planObj.optString("summary", ""),
                                    steps = steps,
                                    approved = planObj.optBoolean("approved", false),
                                    rejected = planObj.optBoolean("rejected", false),
                                )
                            } else null
                            val srcArr = m.optJSONArray("searchSources")
                            val searchSources = if (srcArr != null) {
                                buildList {
                                    for (si in 0 until srcArr.length()) {
                                        val so = srcArr.optJSONObject(si) ?: continue
                                        val url = so.optString("url").trim()
                                        if (url.isEmpty()) continue
                                        add(
                                            SearchSource(
                                                title = so.optString("title", url),
                                                url = url,
                                                snippet = so.optString("snippet", ""),
                                            ),
                                        )
                                    }
                                }
                            } else emptyList()
                            add(
                                ChatMessage(
                                    id = m.optString("id").ifBlank { continue },
                                    role = role,
                                    text = m.optString("text", ""),
                                    attachments = attachments,
                                    reasoningSummary = m.optString("reasoningSummary").takeIf { it.isNotEmpty() },
                                    isStreaming = false,
                                    errorMessage = m.optString("errorMessage").takeIf { it.isNotBlank() },
                                    providerLabel = m.optString("providerLabel").takeIf { it.isNotBlank() },
                                    modelId = m.optString("modelId").takeIf { it.isNotBlank() },
                                    timestampMillis = m.optLong("timestampMillis", System.currentTimeMillis()),
                                    inputTokens = m.optInt("inputTokens", 0),
                                    outputTokens = m.optInt("outputTokens", 0),
                                    costEstimateUsd = m.optDouble("costEstimateUsd", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                                    timelineSteps = timelineSteps,
                                    checklist = checklist,
                                    fileDiffs = fileDiffs,
                                    planProposal = planProposal,
                                    searchSources = searchSources,
                                ),
                            )
                        }
                    }
                    add(
                        ChatThread(
                            id = id,
                            workspaceId = o.optString("workspaceId", "workspace_default"),
                            title = o.optString("title", "New Chat"),
                            pinned = o.optBoolean("pinned", false),
                            migratedFromConsole = o.optBoolean("migratedFromConsole", false),
                            sourceConsoleBranchId = o.optString("sourceConsoleBranchId").takeIf { it.isNotBlank() },
                            updatedAtMillis = o.optLong("updatedAtMillis", System.currentTimeMillis()),
                            messages = messages,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Converts existing [ConsoleBranch] archive entries into [ChatThread] items without
     * mutating or deleting the original console archive.
     */
    fun convertConsoleBranch(
        branch: ConsoleBranch,
        fullTextLookup: (entryId: String, fallbackText: String) -> String,
    ): ChatThread {
        val messages = branch.entries.map { entry ->
            val role = when (entry.kind) {
                ConsoleEntryKind.VOICE_INPUT,
                ConsoleEntryKind.TEXT_INPUT,
                ConsoleEntryKind.VISION,
                -> ChatRole.USER
                ConsoleEntryKind.JARVIS_REPLY -> ChatRole.ASSISTANT
                ConsoleEntryKind.NOTE,
                ConsoleEntryKind.SYSTEM,
                -> ChatRole.SYSTEM
            }
            val body = fullTextLookup(entry.id, entry.text).ifBlank { entry.displayPreview }
            ChatMessage(
                id = "console_${entry.id}",
                role = role,
                text = body,
                providerLabel = entry.routeLabel ?: entry.kind.label,
                modelId = entry.modelName,
                timestampMillis = entry.timestampMillis,
            )
        }
        return ChatThread(
            id = "migrated_${branch.id}",
            workspaceId = MIGRATED_WORKSPACE_ID,
            title = branch.title.ifBlank { "Console Session" },
            pinned = false,
            migratedFromConsole = true,
            sourceConsoleBranchId = branch.id,
            updatedAtMillis = branch.updatedAtMillis,
            messages = messages,
        )
    }

    fun exportThreadMarkdown(thread: ChatThread): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return buildString {
            append("# ").append(thread.title).append("\n\n")
            if (thread.migratedFromConsole) {
                append("_Migrated from VYOM Console Archive_\n\n")
            }
            append("_Updated: ").append(fmt.format(Date(thread.updatedAtMillis))).append("_\n\n---\n\n")
            thread.messages.forEach { msg ->
                val who = when (msg.role) {
                    ChatRole.USER -> "You"
                    ChatRole.ASSISTANT -> msg.providerLabel?.takeIf { it.isNotBlank() } ?: "Assistant"
                    ChatRole.SYSTEM -> "System"
                }
                append("### ").append(who)
                if (!msg.modelId.isNullOrBlank()) {
                    append(" (`").append(msg.modelId).append("`)")
                }
                append("\n\n")
                if (!msg.reasoningSummary.isNullOrBlank()) {
                    append("> **Reasoning:**\n> ")
                    append(msg.reasoningSummary.replace("\n", "\n> "))
                    append("\n\n")
                }
                append(msg.text).append("\n\n")
                if (msg.attachments.isNotEmpty()) {
                    append("_Attachments: ")
                    append(msg.attachments.joinToString(", ") { it.displayName })
                    append("_\n\n")
                }
            }
        }
    }

    fun exportThreadJson(thread: ChatThread): String = encodeThreadJson(thread).toString(2)
}
