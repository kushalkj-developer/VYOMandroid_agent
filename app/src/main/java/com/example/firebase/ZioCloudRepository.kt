package com.example.firebase

import android.content.Context
import com.example.R
import com.example.live.JarvisTask
import com.example.live.VoiceStylePreset
import com.example.macro.CustomAppMacro
import com.example.macro.MacroSpecialMatcher
import com.example.macro.MacroStep
import com.example.macro.MacroStepTimeoutPreset
import com.example.macro.MacroStepType
import com.example.system.ConsoleBranch
import com.example.system.ConsoleEntry
import com.example.system.ConsoleEntryKind
import com.example.system.JarvisRoutine
import com.example.system.RoutineAction
import com.example.ui.theme.OrbThemeMode
import com.example.voice.ApiEngineMode
import com.example.voice.AssistantTone
import com.example.voice.EpisodicCategory
import com.example.voice.EpisodicMemory
import com.example.voice.JarvisSettings
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

data class CloudProfilePayload(
    val userName: String,
    val userCity: String,
    val assistantTone: AssistantTone,
    val wakePhrase: String,
    val voiceStyle: VoiceStylePreset,
    val speechRate: Float,
    val orbTheme: OrbThemeMode,
    val apiEngineMode: ApiEngineMode,
    val commuteDestination: String,
    val busyModeEnabled: Boolean,
    val busyContext: String,
    val urgentKeywords: String,
    val ttsEnabled: Boolean,
    val neuralVoiceEnabled: Boolean,
    val autoListenAfterReply: Boolean,
    val proModeEnabled: Boolean,
    val lowLatencyLiveMode: Boolean,
    val screenControlEnabled: Boolean,
    val confirmBeforeSending: Boolean,
    val macroStepTimeout: MacroStepTimeoutPreset,
    val whatsappMacroEnabled: Boolean,
    val youtubeMacroEnabled: Boolean,
    val genericAppSearchMacroEnabled: Boolean,
    val relationships: Map<String, String>,
    val customWordFixes: Map<String, String>,
)

data class CloudRestoreSnapshot(
    val profile: CloudProfilePayload? = null,
    val memories: List<String> = emptyList(),
    val routines: List<JarvisRoutine> = emptyList(),
    val tasks: List<JarvisTask> = emptyList(),
    val shopping: List<String> = emptyList(),
    val episodicMemories: List<EpisodicMemory> = emptyList(),
    val customMacros: List<CustomAppMacro> = emptyList(),
    val consoleBranches: List<ConsoleBranch> = emptyList(),
)

/**
 * Zero-trust Cloud Firestore repository bound exclusively to `R.string.firestore_database_id`.
 * Never stores raw or encrypted Gemini API keys in Firestore.
 */
class ZioCloudRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        resolveFirestore(context),
    )

    private val auth get() = Firebase.auth

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("User must be signed in before accessing Firestore.")
        }
        return uid
    }

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(INVALID_ID_CHARS, "_").trim('_').take(120)
        return cleaned.ifEmpty { "doc_${System.nanoTime()}" }
    }

    private fun userRoot(uid: String) = db.collection("users").document(uid)

    fun observeMemories(uid: String): Flow<List<String>> {
        val path = "users/$uid/memories"
        return userRoot(uid).collection("memories")
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.getString("content")?.trim()?.takeIf { it.isNotEmpty() }
                }
            }
            .catch { error ->
                val fsErr = unwrapFirestoreError(error)
                if (fsErr == null && error is CancellationException) throw error
                if (auth.currentUser?.uid == uid) {
                    handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                }
                throw error
            }
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    suspend fun saveProfileSettings(settings: JarvisSettings): Result<Unit> {
        var path = "users/unauthenticated/profile/settings"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("profile").document("settings")
            path = ref.path
            val existing = ref.get().await()
            val mutableFields = buildProfileFields(settings)
            if (existing.exists()) {
                val updateMap = mutableFields.toMutableMap().apply {
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.update(updateMap).await()
            } else {
                val createMap = mutableFields.toMutableMap().apply {
                    put("userId", uid)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                ref.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun buildProfileFields(s: JarvisSettings): Map<String, Any> = mapOf(
        "userName" to s.userName.trim().take(40),
        "userCity" to s.userCity.trim().take(60),
        "assistantTone" to s.assistantTone.name,
        "wakePhrase" to s.wakePhrase.trim().ifEmpty { "Hey VYOM" }.take(60),
        "voiceStyle" to s.voiceStyle.name,
        "speechRate" to s.speechRate.toDouble().coerceIn(0.75, 1.5),
        "orbTheme" to s.orbTheme.name,
        "apiEngineMode" to s.apiEngineMode.name,
        "commuteDestination" to s.commuteDestination.trim().take(120),
        "busyModeEnabled" to s.busyModeEnabled,
        "busyContext" to s.busyContext.trim().take(120),
        "urgentKeywords" to s.urgentKeywords.trim().take(200),
        "ttsEnabled" to s.ttsEnabled,
        "neuralVoiceEnabled" to s.neuralVoiceEnabled,
        "autoListenAfterReply" to s.autoListenAfterReply,
        "proModeEnabled" to s.proModeEnabled,
        "lowLatencyLiveMode" to s.lowLatencyLiveMode,
        "screenControlEnabled" to s.screenControlEnabled,
        "confirmBeforeSending" to s.confirmBeforeSending,
        "macroStepTimeout" to s.macroStepTimeout.name,
        "whatsappMacroEnabled" to s.whatsappMacroEnabled,
        "youtubeMacroEnabled" to s.youtubeMacroEnabled,
        "genericAppSearchMacroEnabled" to s.genericAppSearchMacroEnabled,
        "relationships" to s.relationships.entries.take(40).associate { it.key.take(32) to it.value.take(64) },
        "customWordFixes" to s.customWordFixes.entries.take(50).associate { it.key.take(40) to it.value.take(40) },
    )

    suspend fun upsertMemory(id: String, content: String): Result<Unit> {
        val clean = content.trim().take(240)
        if (clean.isEmpty()) return Result.success(Unit)
        val docId = sanitizeDocId(id)
        var path = "users/unauthenticated/memories/$docId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("memories").document(docId)
            path = ref.path
            if (ref.get().await().exists()) {
                ref.update(mapOf("content" to clean, "updatedAt" to FieldValue.serverTimestamp())).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "content" to clean,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertTask(task: JarvisTask): Result<Unit> {
        val docId = sanitizeDocId(task.id)
        val cleanTitle = task.title.trim().take(200)
        if (cleanTitle.isEmpty()) return Result.success(Unit)
        var path = "users/unauthenticated/tasks/$docId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("tasks").document(docId)
            path = ref.path
            if (ref.get().await().exists()) {
                ref.update(
                    mapOf(
                        "title" to cleanTitle,
                        "completed" to task.completed,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "title" to cleanTitle,
                        "completed" to task.completed,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(taskId: String): Result<Unit> =
        deleteUserDoc("tasks", sanitizeDocId(taskId))

    suspend fun upsertRoutine(routine: JarvisRoutine): Result<Unit> {
        val docId = sanitizeDocId(routine.id)
        val cleanTitle = routine.title.trim().take(60)
        val cleanTrigger = routine.triggerPhrase.trim().take(60)
        val actionNames = routine.actions.map { it.name }.take(8)
        if (cleanTitle.isEmpty() || cleanTrigger.isEmpty() || actionNames.isEmpty()) return Result.success(Unit)
        var path = "users/unauthenticated/routines/$docId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("routines").document(docId)
            path = ref.path
            if (ref.get().await().exists()) {
                ref.update(
                    mapOf(
                        "title" to cleanTitle,
                        "triggerPhrase" to cleanTrigger,
                        "actions" to actionNames,
                        "enabled" to routine.enabled,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "title" to cleanTitle,
                        "triggerPhrase" to cleanTrigger,
                        "actions" to actionNames,
                        "enabled" to routine.enabled,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRoutine(routineId: String): Result<Unit> =
        deleteUserDoc("routines", sanitizeDocId(routineId))

    suspend fun upsertShoppingItem(id: String, title: String): Result<Unit> {
        val docId = sanitizeDocId(id)
        val clean = title.trim().take(120)
        if (clean.isEmpty()) return Result.success(Unit)
        var path = "users/unauthenticated/shopping/$docId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("shopping").document(docId)
            path = ref.path
            if (ref.get().await().exists()) {
                ref.update(mapOf("title" to clean, "updatedAt" to FieldValue.serverTimestamp())).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "title" to clean,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertEpisodicMemory(memory: EpisodicMemory): Result<Unit> {
        val docId = sanitizeDocId(memory.id)
        val cleanFact = memory.fact.trim().take(320)
        if (cleanFact.isEmpty()) return Result.success(Unit)
        val kw = memory.keywords.map { it.trim().take(32) }.filter { it.isNotEmpty() }.take(20)
        val importance = memory.importance.coerceIn(1, 10)
        var path = "users/unauthenticated/episodic/$docId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("episodic").document(docId)
            path = ref.path
            if (ref.get().await().exists()) {
                ref.update(
                    mapOf(
                        "fact" to cleanFact,
                        "category" to memory.category.name,
                        "keywords" to kw,
                        "importance" to importance,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "fact" to cleanFact,
                        "category" to memory.category.name,
                        "keywords" to kw,
                        "importance" to importance,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteEpisodicMemory(id: String): Result<Unit> =
        deleteUserDoc("episodic", sanitizeDocId(id))

    suspend fun upsertAppMacro(macro: CustomAppMacro): Result<Unit> {
        val docId = sanitizeDocId(macro.id)
        val cleanTitle = macro.title.trim().take(60)
        val cleanTrigger = macro.triggerPhrase.trim().take(80)
        val cleanApp = macro.targetAppName.trim().take(60)
        val stepsList = macro.steps.take(16).map { st ->
            mapOf(
                "type" to st.type.name,
                "target" to st.target.take(80),
                "value" to st.value.take(120),
                "stageLabel" to st.stageLabel.take(32),
                "specialMatcher" to st.specialMatcher.name,
                "optional" to st.optional,
            )
        }
        if (cleanTitle.isEmpty() || cleanTrigger.isEmpty() || cleanApp.isEmpty() || stepsList.isEmpty()) {
            return Result.success(Unit)
        }
        var path = "users/unauthenticated/macros/$docId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("macros").document(docId)
            path = ref.path
            if (ref.get().await().exists()) {
                ref.update(
                    mapOf(
                        "title" to cleanTitle,
                        "triggerPhrase" to cleanTrigger,
                        "targetAppName" to cleanApp,
                        "steps" to stepsList,
                        "enabled" to macro.enabled,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "title" to cleanTitle,
                        "triggerPhrase" to cleanTrigger,
                        "targetAppName" to cleanApp,
                        "steps" to stepsList,
                        "enabled" to macro.enabled,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAppMacro(id: String): Result<Unit> =
        deleteUserDoc("macros", sanitizeDocId(id))

    suspend fun upsertConsoleBranch(branch: ConsoleBranch): Result<Unit> {
        val branchId = sanitizeDocId(branch.id)
        val cleanTitle = branch.title.trim().ifEmpty { "Session" }.take(80)
        var path = "users/unauthenticated/console_branches/$branchId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("console_branches").document(branchId)
            path = ref.path
            if (ref.get().await().exists()) {
                ref.update(
                    mapOf(
                        "title" to cleanTitle,
                        "liveSession" to branch.isLiveSession,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "title" to cleanTitle,
                        "liveSession" to branch.isLiveSession,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun addConsoleEntry(branchId: String, entry: ConsoleEntry): Result<Unit> {
        val cleanBranchId = sanitizeDocId(branchId)
        val cleanEntryId = sanitizeDocId(entry.id)
        val preview = entry.displayPreview.trim()
        val rawText = entry.text.trim()
        val effectiveBytes = maxOf(
            entry.byteSize,
            com.example.system.ConsoleTextMetrics.utf8ByteLength(rawText),
        )
        val isLargeBlob = entry.localOnlyLargeBlob ||
            effectiveBytes > com.example.system.ConsoleTextMetrics.FIRESTORE_SAFE_BYTES
        val syncedText = if (isLargeBlob) {
            preview.take(com.example.system.ConsoleTextMetrics.PREVIEW_MAX_CHARS)
        } else {
            rawText.ifEmpty { preview }.take(8_000)
        }
        if (syncedText.isEmpty() && preview.isEmpty()) return Result.success(Unit)
        var path = "users/unauthenticated/console_branches/$cleanBranchId/entries/$cleanEntryId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid)
                .collection("console_branches")
                .document(cleanBranchId)
                .collection("entries")
                .document(cleanEntryId)
            path = ref.path
            if (ref.get().await().exists()) {
                return Result.success(Unit)
            }
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "kind" to entry.kind.name,
                "text" to syncedText,
                "sourcesCount" to entry.sourcesCount.coerceIn(0, 50),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            entry.routeLabel?.trim()?.takeIf { it.isNotEmpty() }?.let {
                payload["routeLabel"] = it.take(24)
            }
            entry.modelName?.trim()?.takeIf { it.isNotEmpty() }?.let {
                payload["modelName"] = it.take(64)
            }
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemoryByContent(content: String): Result<Unit> {
        val clean = content.trim().lowercase(java.util.Locale.US)
        if (clean.isEmpty()) return Result.success(Unit)
        return deleteUserDoc("memories", sanitizeDocId("note_${clean.hashCode().toUInt()}"))
    }

    suspend fun deleteConsoleEntry(branchId: String, entryId: String): Result<Unit> {
        val cleanBranchId = sanitizeDocId(branchId)
        val cleanEntryId = sanitizeDocId(entryId)
        var path = "users/unauthenticated/console_branches/$cleanBranchId/entries/$cleanEntryId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid)
                .collection("console_branches")
                .document(cleanBranchId)
                .collection("entries")
                .document(cleanEntryId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteConsoleBranch(branchId: String): Result<Unit> {
        val cleanBranchId = sanitizeDocId(branchId)
        var path = "users/unauthenticated/console_branches/$cleanBranchId"
        return try {
            val uid = requireUserId()
            val branchRef = userRoot(uid).collection("console_branches").document(cleanBranchId)
            path = branchRef.path
            val entryDocs = branchRef.collection("entries").get().await().documents
            entryDocs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            branchRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearConsoleArchive(): Result<Unit> {
        var path = "users/unauthenticated/console_branches"
        return try {
            val uid = requireUserId()
            val colRef = userRoot(uid).collection("console_branches")
            path = colRef.path
            val branchDocs = colRef.get().await().documents
            branchDocs.forEach { bDoc ->
                val entryDocs = bDoc.reference.collection("entries").get().await().documents
                entryDocs.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
                bDoc.reference.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearUserCollection(collection: String): Result<Unit> {
        var path = "users/unauthenticated/$collection"
        return try {
            val uid = requireUserId()
            val colRef = userRoot(uid).collection(collection)
            path = colRef.path
            val docs = colRef.get().await().documents
            docs.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun deleteUserDoc(collection: String, docId: String): Result<Unit> {
        var path = "users/unauthenticated/$collection/$docId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection(collection).document(docId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun syncAllLocalToCloud(
        settings: JarvisSettings,
        notes: List<String>,
        routines: List<JarvisRoutine>,
        tasks: List<JarvisTask>,
        shoppingList: List<String>,
        episodicMemories: List<EpisodicMemory>,
        customMacros: List<CustomAppMacro>,
        consoleBranches: List<ConsoleBranch>,
    ): Result<Int> {
        return try {
            requireUserId()
            var count = 0
            saveProfileSettings(settings).getOrThrow()
            count++
            notes.take(40).forEach { note ->
                if (note.isNotBlank()) {
                    val key = "note_${note.trim().lowercase(java.util.Locale.US).hashCode().toUInt()}"
                    upsertMemory(key, note).getOrThrow()
                    count++
                }
            }
            routines.take(30).forEach { routine ->
                upsertRoutine(routine).getOrThrow()
                count++
            }
            tasks.take(60).forEach { task ->
                upsertTask(task).getOrThrow()
                count++
            }
            shoppingList.take(40).forEachIndexed { idx, item ->
                if (item.isNotBlank()) {
                    upsertShoppingItem("shop_${idx}_${item.hashCode().toUInt()}", item).getOrThrow()
                    count++
                }
            }
            episodicMemories.take(60).forEach { mem ->
                upsertEpisodicMemory(mem).getOrThrow()
                count++
            }
            customMacros.take(30).forEach { macro ->
                upsertAppMacro(macro).getOrThrow()
                count++
            }
            consoleBranches.take(15).forEach { branch ->
                upsertConsoleBranch(branch).getOrThrow()
                count++
                branch.entries.takeLast(20).forEach { entry ->
                    addConsoleEntry(branch.id, entry).getOrThrow()
                    count++
                }
            }
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchAllFromCloud(): Result<CloudRestoreSnapshot> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val root = userRoot(uid)
            path = root.path
            val est = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

            val profileDoc = root.collection("profile").document("settings").get().await()
            val profile = if (profileDoc.exists()) parseProfile(profileDoc) else null

            val memories = root.collection("memories").get().await().documents.mapNotNull {
                it.getString("content")?.trim()?.takeIf { c -> c.isNotEmpty() }
            }

            val routines = root.collection("routines").get().await().documents.mapNotNull { doc ->
                val title = doc.getString("title")?.trim().orEmpty()
                val trigger = doc.getString("triggerPhrase")?.trim().orEmpty()
                val actionRaw = (doc.get("actions") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                val actions = actionRaw.mapNotNull { name -> RoutineAction.entries.firstOrNull { it.name == name } }
                if (title.isEmpty() || trigger.isEmpty() || actions.isEmpty()) null
                else JarvisRoutine(
                    id = doc.id,
                    title = title,
                    triggerPhrase = trigger,
                    actions = actions,
                    enabled = doc.getBoolean("enabled") ?: true,
                )
            }

            val tasks = root.collection("tasks").get().await().documents.mapNotNull { doc ->
                val title = doc.getString("title")?.trim().orEmpty()
                if (title.isEmpty()) null
                else JarvisTask(
                    id = doc.id,
                    title = title,
                    completed = doc.getBoolean("completed") ?: false,
                    createdAtMillis = doc.getTimestamp("createdAt", est)?.toDate()?.time ?: System.currentTimeMillis(),
                )
            }

            val shopping = root.collection("shopping").get().await().documents.mapNotNull {
                it.getString("title")?.trim()?.takeIf { s -> s.isNotEmpty() }
            }

            val episodic = root.collection("episodic").get().await().documents.mapNotNull { doc ->
                val fact = doc.getString("fact")?.trim().orEmpty()
                if (fact.isEmpty()) null
                else {
                    val catName = doc.getString("category").orEmpty()
                    val cat = EpisodicCategory.entries.firstOrNull { it.name == catName } ?: EpisodicCategory.FACT
                    val kw = (doc.get("keywords") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                    val imp = (doc.get("importance") as? Number)?.toInt() ?: 1
                    EpisodicMemory(
                        id = doc.id,
                        fact = fact,
                        category = cat,
                        keywords = kw,
                        createdAtMillis = doc.getTimestamp("createdAt", est)?.toDate()?.time ?: System.currentTimeMillis(),
                        importance = imp,
                    )
                }
            }

            val macros = root.collection("macros").get().await().documents.mapNotNull { doc ->
                val title = doc.getString("title")?.trim().orEmpty()
                val trigger = doc.getString("triggerPhrase")?.trim().orEmpty()
                val appName = doc.getString("targetAppName")?.trim().orEmpty()
                val rawSteps = (doc.get("steps") as? List<*>)?.mapNotNull { item ->
                    val m = item as? Map<*, *> ?: return@mapNotNull null
                    val typeName = m["type"] as? String ?: return@mapNotNull null
                    val type = MacroStepType.entries.firstOrNull { it.name == typeName } ?: return@mapNotNull null
                    val matcherName = m["specialMatcher"] as? String ?: MacroSpecialMatcher.NONE.name
                    val matcher = MacroSpecialMatcher.entries.firstOrNull { it.name == matcherName }
                        ?: MacroSpecialMatcher.NONE
                    MacroStep(
                        type = type,
                        target = (m["target"] as? String).orEmpty(),
                        value = (m["value"] as? String).orEmpty(),
                        stageLabel = (m["stageLabel"] as? String).orEmpty(),
                        specialMatcher = matcher,
                        optional = (m["optional"] as? Boolean) ?: false,
                    )
                }.orEmpty()
                if (title.isEmpty() || trigger.isEmpty() || appName.isEmpty() || rawSteps.isEmpty()) null
                else CustomAppMacro(
                    id = doc.id,
                    title = title,
                    triggerPhrase = trigger,
                    targetAppName = appName,
                    steps = rawSteps,
                    enabled = doc.getBoolean("enabled") ?: true,
                )
            }

            val branches = root.collection("console_branches").get().await().documents.mapNotNull { bDoc ->
                val title = bDoc.getString("title")?.trim().orEmpty()
                if (title.isEmpty()) null
                else {
                    val entries = bDoc.reference.collection("entries").get().await().documents.mapNotNull { eDoc ->
                        val text = eDoc.getString("text")?.trim().orEmpty()
                        if (text.isEmpty()) null
                        else {
                            val kindRaw = eDoc.getString("kind").orEmpty()
                            val kind = ConsoleEntryKind.entries.firstOrNull { it.name == kindRaw }
                                ?: ConsoleEntryKind.SYSTEM
                            val catRaw = eDoc.getString("category").orEmpty()
                            val category = com.example.system.ConsoleCategory.entries.firstOrNull { it.name == catRaw }
                                ?: kind.defaultCategory()
                            val preview = eDoc.getString("previewSnippet")?.takeIf { it.isNotBlank() }
                                ?: com.example.system.ConsoleTextMetrics.buildPreview(text)
                            val bytes = (eDoc.get("byteSize") as? Number)?.toLong()
                                ?: com.example.system.ConsoleTextMetrics.utf8ByteLength(text)
                            ConsoleEntry(
                                id = eDoc.id,
                                kind = kind,
                                text = text,
                                timestampMillis = eDoc.getTimestamp("createdAt", est)?.toDate()?.time
                                    ?: System.currentTimeMillis(),
                                routeLabel = eDoc.getString("routeLabel"),
                                modelName = eDoc.getString("modelName"),
                                sourcesCount = (eDoc.get("sourcesCount") as? Number)?.toInt() ?: 0,
                                category = category,
                                charCount = (eDoc.get("charCount") as? Number)?.toInt() ?: text.length,
                                wordCount = (eDoc.get("wordCount") as? Number)?.toInt()
                                    ?: com.example.system.ConsoleTextMetrics.countWords(text),
                                byteSize = bytes,
                                previewSnippet = preview,
                                localOnlyLargeBlob = eDoc.getBoolean("localOnlyLargeBlob")
                                    ?: (bytes > com.example.system.ConsoleTextMetrics.FIRESTORE_SAFE_BYTES),
                            )
                        }
                    }.sortedBy { it.timestampMillis }
                    ConsoleBranch(
                        id = bDoc.id,
                        title = title,
                        createdAtMillis = bDoc.getTimestamp("createdAt", est)?.toDate()?.time ?: System.currentTimeMillis(),
                        updatedAtMillis = bDoc.getTimestamp("updatedAt", est)?.toDate()?.time ?: System.currentTimeMillis(),
                        entries = entries,
                        isLiveSession = bDoc.getBoolean("liveSession") ?: false,
                    )
                }
            }.sortedByDescending { it.updatedAtMillis }

            Result.success(
                CloudRestoreSnapshot(
                    profile = profile,
                    memories = memories,
                    routines = routines,
                    tasks = tasks,
                    shopping = shopping,
                    episodicMemories = episodic,
                    customMacros = macros,
                    consoleBranches = branches,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    private fun parseProfile(doc: DocumentSnapshot): CloudProfilePayload {
        val toneRaw = doc.getString("assistantTone").orEmpty()
        val voiceRaw = doc.getString("voiceStyle").orEmpty()
        val themeRaw = doc.getString("orbTheme").orEmpty()
        val engineRaw = doc.getString("apiEngineMode").orEmpty()
        val timeoutRaw = doc.getString("macroStepTimeout").orEmpty()

        val relMap = (doc.get("relationships") as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) ->
                val ks = k as? String ?: return@mapNotNull null
                val vs = v as? String ?: return@mapNotNull null
                ks to vs
            }?.toMap().orEmpty()
        val fixMap = (doc.get("customWordFixes") as? Map<*, *>)?.entries
            ?.mapNotNull { (k, v) ->
                val ks = k as? String ?: return@mapNotNull null
                val vs = v as? String ?: return@mapNotNull null
                ks to vs
            }?.toMap().orEmpty()

        return CloudProfilePayload(
            userName = doc.getString("userName").orEmpty(),
            userCity = doc.getString("userCity").orEmpty(),
            assistantTone = AssistantTone.entries.firstOrNull { it.name == toneRaw } ?: AssistantTone.CONCISE,
            wakePhrase = doc.getString("wakePhrase").orEmpty().ifBlank { "Hey VYOM" },
            voiceStyle = VoiceStylePreset.entries.firstOrNull { it.name == voiceRaw } ?: VoiceStylePreset.US_CRISP,
            speechRate = ((doc.get("speechRate") as? Number)?.toFloat() ?: 1.1f).coerceIn(0.75f, 1.5f),
            orbTheme = OrbThemeMode.entries.firstOrNull { it.name == themeRaw } ?: OrbThemeMode.AMBER_MK2,
            apiEngineMode = ApiEngineMode.entries.firstOrNull { it.name == engineRaw } ?: ApiEngineMode.AUTO_PREFER_KEY,
            commuteDestination = doc.getString("commuteDestination").orEmpty(),
            busyModeEnabled = doc.getBoolean("busyModeEnabled") ?: false,
            busyContext = doc.getString("busyContext").orEmpty(),
            urgentKeywords = doc.getString("urgentKeywords").orEmpty(),
            ttsEnabled = doc.getBoolean("ttsEnabled") ?: true,
            neuralVoiceEnabled = doc.getBoolean("neuralVoiceEnabled") ?: true,
            autoListenAfterReply = doc.getBoolean("autoListenAfterReply") ?: true,
            proModeEnabled = doc.getBoolean("proModeEnabled") ?: false,
            lowLatencyLiveMode = doc.getBoolean("lowLatencyLiveMode") ?: true,
            screenControlEnabled = doc.getBoolean("screenControlEnabled") ?: true,
            confirmBeforeSending = doc.getBoolean("confirmBeforeSending") ?: true,
            macroStepTimeout = MacroStepTimeoutPreset.entries.firstOrNull { it.name == timeoutRaw }
                ?: MacroStepTimeoutPreset.NORMAL,
            whatsappMacroEnabled = doc.getBoolean("whatsappMacroEnabled") ?: true,
            youtubeMacroEnabled = doc.getBoolean("youtubeMacroEnabled") ?: true,
            genericAppSearchMacroEnabled = doc.getBoolean("genericAppSearchMacroEnabled") ?: true,
            relationships = relMap,
            customWordFixes = fixMap,
        )
    }

    companion object {
        private val INVALID_ID_CHARS = Regex("[^a-zA-Z0-9_\\-]+")

        fun resolveFirestore(context: Context): FirebaseFirestore {
            val dbId = try {
                val resId = context.resources.getIdentifier("firestore_database_id", "string", context.packageName)
                if (resId != 0) context.getString(resId) else ""
            } catch (_: Exception) {
                ""
            }
            val resolvedId = if (dbId.isNotBlank()) dbId else FirebaseInitializer.DEFAULT_DATABASE_ID
            return if (resolvedId.isNotBlank() && resolvedId != "(default)") {
                try {
                    FirebaseFirestore.getInstance(resolvedId)
                } catch (_: Exception) {
                    try {
                        FirebaseFirestore.getInstance()
                    } catch (_: Exception) {
                        FirebaseFirestore.getInstance()
                    }
                }
            } else {
                FirebaseFirestore.getInstance()
            }
        }
    }
}
