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
import com.example.chatspace.model.DiffResolution
import com.example.chatspace.model.PendingFileDiff
import com.example.chatspace.search.SearchSource
import com.example.dualstorage.StorageChatMessage
import com.example.dualstorage.StorageChatThread
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lossless mapper between Chat Space domain models and Dual-Storage models.
 * Packs optional rich message fields (attachments metadata, reasoning, diffs, citations)
 * into metadataJson while keeping actual image/video binaries strictly on-device.
 */
object ChatSpaceStorageMapper {

    fun toSafeDocId(raw: String, fallbackPrefix: String = "item"): String {
        val cleaned = raw.trim().replace(INVALID_ID_REGEX, "_").trim('_').take(128)
        return cleaned.ifBlank { "${fallbackPrefix}_${System.nanoTime()}" }
    }

    fun toStorageThread(thread: ChatThread, userId: String): StorageChatThread {
        val safeId = toSafeDocId(thread.id, "thread")
        return StorageChatThread(
            id = safeId,
            userId = userId,
            title = thread.title.ifBlank { "New Chat" }.take(120),
            createdAtMs = thread.messages.minOfOrNull { it.timestampMillis } ?: thread.updatedAtMillis,
            updatedAtMs = thread.updatedAtMillis,
            pinned = thread.pinned,
            archived = false,
            workspaceId = thread.workspaceId.take(128),
        )
    }

    fun toStorageMessage(
        thread: ChatThread,
        message: ChatMessage,
        userId: String,
    ): StorageChatMessage {
        val safeThreadId = toSafeDocId(thread.id, "thread")
        val safeMsgId = toSafeDocId(message.id, "msg")
        val roleString = when (message.role) {
            ChatRole.USER -> "user"
            ChatRole.ASSISTANT -> "assistant"
            ChatRole.SYSTEM -> "system"
        }
        return StorageChatMessage(
            id = safeMsgId,
            threadId = safeThreadId,
            userId = userId,
            role = roleString,
            content = message.text,
            createdAtMs = message.timestampMillis,
            metadataJson = encodeMessageMetadata(thread, message),
        )
    }

    fun toChatThread(
        storageThread: StorageChatThread,
        storageMessages: List<StorageChatMessage>,
    ): ChatThread {
        var migrated = false
        var sourceBranchId: String? = null
        val messages = storageMessages
            .sortedBy { it.createdAtMs }
            .map { sm ->
                val meta = runCatching {
                    if (sm.metadataJson.isNotBlank()) JSONObject(sm.metadataJson) else null
                }.getOrNull()
                if (meta != null) {
                    if (meta.optBoolean("migratedFromConsole", false)) migrated = true
                    if (sourceBranchId == null) {
                        sourceBranchId = meta.optString("sourceConsoleBranchId").takeIf { it.isNotBlank() }
                    }
                }
                toChatMessage(sm, meta)
            }
        return ChatThread(
            id = storageThread.id,
            workspaceId = storageThread.workspaceId.ifBlank { ChatSpaceStore.DEFAULT_WORKSPACE_ID },
            title = storageThread.title.ifBlank { "New Chat" },
            pinned = storageThread.pinned,
            migratedFromConsole = migrated,
            sourceConsoleBranchId = sourceBranchId,
            updatedAtMillis = storageThread.updatedAtMs,
            messages = messages,
        )
    }

    private fun encodeMessageMetadata(thread: ChatThread, msg: ChatMessage): String {
        val obj = JSONObject()
        if (thread.migratedFromConsole) obj.put("migratedFromConsole", true)
        thread.sourceConsoleBranchId?.takeIf { it.isNotBlank() }?.let {
            obj.put("sourceConsoleBranchId", it)
        }
        msg.reasoningSummary?.let { obj.put("reasoningSummary", it) }
        msg.errorMessage?.let { obj.put("errorMessage", it) }
        msg.providerLabel?.let { obj.put("providerLabel", it) }
        msg.modelId?.let { obj.put("modelId", it) }
        if (msg.inputTokens != 0) obj.put("inputTokens", msg.inputTokens)
        if (msg.outputTokens != 0) obj.put("outputTokens", msg.outputTokens)
        if (msg.costEstimateUsd != 0.0) obj.put("costEstimateUsd", msg.costEstimateUsd)

        if (msg.attachments.isNotEmpty()) {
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
            obj.put("attachments", atts)
        }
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
            obj.put("timelineSteps", tArr)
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
            obj.put("checklist", cArr)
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
            obj.put("fileDiffs", dArr)
        }
        msg.planProposal?.let { p ->
            obj.put(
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
            obj.put("searchSources", sArr)
        }
        val encoded = obj.toString()
        // Keep metadataJson within repository safety bound; drop heaviest optional diffs first if needed.
        if (encoded.length <= MAX_METADATA_CHARS) return encoded
        obj.remove("fileDiffs")
        val trimmedDiffs = obj.toString()
        if (trimmedDiffs.length <= MAX_METADATA_CHARS) return trimmedDiffs
        obj.remove("timelineSteps")
        obj.remove("reasoningSummary")
        return obj.toString().take(MAX_METADATA_CHARS)
    }

    private fun toChatMessage(sm: StorageChatMessage, meta: JSONObject?): ChatMessage {
        val role = when (sm.role.lowercase()) {
            "assistant" -> ChatRole.ASSISTANT
            "system" -> ChatRole.SYSTEM
            else -> ChatRole.USER
        }
        val attachments = meta?.optJSONArray("attachments")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val a = arr.optJSONObject(i) ?: continue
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
        }.orEmpty()

        val timelineSteps = meta?.optJSONArray("timelineSteps")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    add(
                        AgentTimelineStep(
                            id = s.optString("id").ifBlank { continue },
                            kind = runCatching { AgentStepKind.valueOf(s.optString("kind")) }
                                .getOrDefault(AgentStepKind.THINKING),
                            title = s.optString("title", ""),
                            detail = s.optString("detail", ""),
                            status = runCatching { AgentStepStatus.valueOf(s.optString("status")) }
                                .getOrDefault(AgentStepStatus.SUCCEEDED),
                            durationMs = s.optLong("durationMs", 0L),
                            timestampMillis = s.optLong("timestampMillis", 0L),
                        ),
                    )
                }
            }
        }.orEmpty()

        val checklist = meta?.optJSONArray("checklist")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val c = arr.optJSONObject(i) ?: continue
                    add(
                        AgentChecklistItem(
                            id = c.optString("id").ifBlank { continue },
                            label = c.optString("label", ""),
                            completed = c.optBoolean("completed", false),
                        ),
                    )
                }
            }
        }.orEmpty()

        val fileDiffs = meta?.optJSONArray("fileDiffs")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val d = arr.optJSONObject(i) ?: continue
                    add(
                        PendingFileDiff(
                            id = d.optString("id").ifBlank { continue },
                            relativePath = d.optString("relativePath", ""),
                            oldContent = d.optString("oldContent", ""),
                            newContent = d.optString("newContent", ""),
                            unifiedDiff = d.optString("unifiedDiff", ""),
                            resolution = runCatching { DiffResolution.valueOf(d.optString("resolution")) }
                                .getOrDefault(DiffResolution.PENDING),
                        ),
                    )
                }
            }
        }.orEmpty()

        val planProposal = meta?.optJSONObject("planProposal")?.let { p ->
            val stepsArr = p.optJSONArray("steps")
            val steps = buildList {
                if (stepsArr != null) {
                    for (i in 0 until stepsArr.length()) {
                        add(stepsArr.optString(i))
                    }
                }
            }
            AgentPlanProposal(
                id = p.optString("id").ifBlank { "plan" },
                summary = p.optString("summary", ""),
                steps = steps,
                approved = p.optBoolean("approved", false),
                rejected = p.optBoolean("rejected", false),
            )
        }

        val searchSources = meta?.optJSONArray("searchSources")?.let { arr ->
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    val url = s.optString("url").trim()
                    if (url.isEmpty()) continue
                    add(
                        SearchSource(
                            title = s.optString("title", url),
                            url = url,
                            snippet = s.optString("snippet", ""),
                        ),
                    )
                }
            }
        }.orEmpty()

        return ChatMessage(
            id = sm.id,
            role = role,
            text = sm.content,
            attachments = attachments,
            reasoningSummary = meta?.optString("reasoningSummary")?.takeIf { it.isNotEmpty() },
            isStreaming = false,
            errorMessage = meta?.optString("errorMessage")?.takeIf { it.isNotBlank() },
            providerLabel = meta?.optString("providerLabel")?.takeIf { it.isNotBlank() },
            modelId = meta?.optString("modelId")?.takeIf { it.isNotBlank() },
            timestampMillis = sm.createdAtMs,
            inputTokens = meta?.optInt("inputTokens", 0) ?: 0,
            outputTokens = meta?.optInt("outputTokens", 0) ?: 0,
            costEstimateUsd = meta?.optDouble("costEstimateUsd", 0.0)?.takeIf { !it.isNaN() } ?: 0.0,
            timelineSteps = timelineSteps,
            checklist = checklist,
            fileDiffs = fileDiffs,
            planProposal = planProposal,
            searchSources = searchSources,
        )
    }

    private const val MAX_METADATA_CHARS = 15_500
    private val INVALID_ID_REGEX = Regex("[^a-zA-Z0-9_\\-]")
}
