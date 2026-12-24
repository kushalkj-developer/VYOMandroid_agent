package com.example.system

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.voice.OnDeviceAiProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.zip.Inflater

data class DocumentPage(
    val pageNumber: Int,
    val text: String,
)

data class DocumentQuizQuestion(
    val index: Int,
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String,
    val pageRef: Int = 1,
)

data class DocumentStudyState(
    val loaded: Boolean = false,
    val title: String = "",
    val mimeType: String = "",
    val totalPages: Int = 0,
    val pages: List<DocumentPage> = emptyList(),
    val fullTextPreview: String = "",
    val summaryText: String = "",
    val explanationText: String = "",
    val explainedPage: Int? = null,
    val quizQuestions: List<DocumentQuizQuestion> = emptyList(),
    val currentQuizIndex: Int = 0,
    val quizScore: Int = 0,
    val quizAnsweredCount: Int = 0,
    val lastQuizFeedback: String = "",
    val isBusy: Boolean = false,
    val statusBanner: String = "Select a PDF or TXT file via Android Storage Picker",
) {
    val currentQuestion: DocumentQuizQuestion?
        get() = quizQuestions.getOrNull(currentQuizIndex)
}

/**
 * PDF & Document Study Buddy engine using Play-compliant ACTION_OPEN_DOCUMENT SAF URIs.
 * Performs real Android PdfRenderer page verification + raw PDF BT/ET & FlateDecode text
 * extraction (plus direct .txt ingestion), summarization, simple page explanation,
 * interactive quiz generation & scoring, and active document Q&A context.
 */
object DocumentStudyEngine {

    private val _state = MutableStateFlow(DocumentStudyState())
    val state: StateFlow<DocumentStudyState> = _state.asStateFlow()

    suspend fun loadDocumentFromUri(context: Context, uri: Uri): DocumentStudyState = withContext(Dispatchers.IO) {
        _state.update { it.copy(isBusy = true, statusBanner = "Reading document...") }
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.US)
        val displayName = resolveDisplayName(context, uri)
        val isPdf = mime.contains("pdf") || displayName.lowercase(Locale.US).endsWith(".pdf")

        try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Unable to read selected file.")

            val pages: List<DocumentPage>
            val rendererPageCount: Int

            if (isPdf) {
                rendererPageCount = inspectPdfRendererPageCount(context, uri)
                pages = extractPdfPages(rawBytes, expectedPageCount = rendererPageCount)
            } else {
                val text = rawBytes.toString(StandardCharsets.UTF_8)
                pages = splitPlainTextIntoPages(text)
                rendererPageCount = pages.size
            }

            val combinedPreview = pages.joinToString("\n\n") { "[Page ${it.pageNumber}]\n${it.text}" }
            val next = DocumentStudyState(
                loaded = true,
                title = displayName,
                mimeType = if (isPdf) "application/pdf" else "text/plain",
                totalPages = pages.size.coerceAtLeast(rendererPageCount),
                pages = pages,
                fullTextPreview = combinedPreview.take(4000),
                isBusy = false,
                statusBanner = "Loaded ${displayName} (${pages.size} page${if (pages.size == 1) "" else "s"}).",
            )
            _state.value = next
            next
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            val failed = _state.value.copy(
                isBusy = false,
                statusBanner = "Could not load document: ${e.message ?: "Read error"}",
            )
            _state.value = failed
            failed
        }
    }

    fun loadRawTextForSession(title: String, rawText: String): DocumentStudyState {
        val pages = splitPlainTextIntoPages(rawText)
        val preview = pages.joinToString("\n\n") { "[Page ${it.pageNumber}]\n${it.text}" }
        val next = DocumentStudyState(
            loaded = true,
            title = title.ifBlank { "Study Notes.txt" },
            mimeType = "text/plain",
            totalPages = pages.size,
            pages = pages,
            fullTextPreview = preview.take(4000),
            isBusy = false,
            statusBanner = "Loaded $title (${pages.size} page${if (pages.size == 1) "" else "s"}).",
        )
        _state.value = next
        return next
    }

    suspend fun summarizeActiveDocument(
        context: Context,
        onlineSummarizer: (suspend (String) -> String?)? = null,
    ): String {
        val cur = _state.value
        if (!cur.loaded || cur.pages.isEmpty()) return "No document is loaded right now."
        _state.update { it.copy(isBusy = true, statusBanner = "Summarizing ${cur.title}...") }

        val joined = cur.pages.joinToString("\n\n") { "Page ${it.pageNumber}: ${it.text}" }.take(8000)
        val summary = if (onlineSummarizer != null) {
            val prompt = "Summarize this study document ('${cur.title}') in 4-6 crisp bullet points covering core concepts, definitions, and takeaways:\n$joined"
            try {
                onlineSummarizer(prompt)?.trim()?.takeIf { it.isNotEmpty() }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
        } else {
            null
        } ?: OnDeviceAiProvider.summarizeText(context, joined, maxSentences = 5)

        _state.update {
            it.copy(
                isBusy = false,
                summaryText = summary,
                statusBanner = "Summary ready for ${cur.title}",
            )
        }
        return summary
    }

    suspend fun explainPageSimply(
        context: Context,
        pageNumber: Int,
        onlineExplainer: (suspend (String) -> String?)? = null,
    ): String {
        val cur = _state.value
        if (!cur.loaded || cur.pages.isEmpty()) return "No document is loaded right now."
        val targetIdx = (pageNumber - 1).coerceIn(0, cur.pages.lastIndex)
        val page = cur.pages[targetIdx]
        _state.update { it.copy(isBusy = true, statusBanner = "Explaining page ${page.pageNumber}...") }

        val explanation = if (onlineExplainer != null) {
            val prompt = "Explain page ${page.pageNumber} of '${cur.title}' in plain, intuitive everyday language with an example:\n${page.text.take(4000)}"
            try {
                onlineExplainer(prompt)?.trim()?.takeIf { it.isNotEmpty() }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
        } else {
            null
        } ?: ("Here is the simple breakdown of page ${page.pageNumber}:\n" +
            OnDeviceAiProvider.extractiveSummarize(page.text, maxSentences = 4))

        _state.update {
            it.copy(
                isBusy = false,
                explainedPage = page.pageNumber,
                explanationText = explanation,
                statusBanner = "Explained page ${page.pageNumber}",
            )
        }
        return explanation
    }

    suspend fun startQuiz(
        onlineQuizGenerator: (suspend (String) -> String?)? = null,
    ): DocumentQuizQuestion? {
        val cur = _state.value
        if (!cur.loaded || cur.pages.isEmpty()) return null
        _state.update { it.copy(isBusy = true, statusBanner = "Generating interactive quiz...") }

        val excerpt = cur.pages.joinToString("\n") { "Page ${it.pageNumber}: ${it.text}" }.take(6000)
        val generated = if (onlineQuizGenerator != null) {
            val prompt = buildString {
                append("Create 4 multiple-choice study quiz questions strictly from this document. ")
                append("Respond with valid JSON array ONLY where each item has: ")
                append("{\"question\":\"...\",\"options\":[\"A\",\"B\",\"C\",\"D\"],\"correctIndex\":0,\"explanation\":\"...\",\"pageRef\":1}.\n")
                append(excerpt)
            }
            try {
                parseQuizJson(onlineQuizGenerator(prompt))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }.ifEmpty { buildLocalQuizFromPages(cur.pages, maxQuestions = 4) }

        _state.update {
            it.copy(
                isBusy = false,
                quizQuestions = generated,
                currentQuizIndex = 0,
                quizScore = 0,
                quizAnsweredCount = 0,
                lastQuizFeedback = if (generated.isEmpty()) "Not enough text to build a quiz." else "",
                statusBanner = if (generated.isEmpty()) "Unable to build quiz" else "Quiz active (${generated.size} questions)",
            )
        }
        return generated.firstOrNull()
    }

    fun submitQuizAnswer(selectedOptionIndex: Int): String {
        val cur = _state.value
        val q = cur.currentQuestion ?: return "No active quiz question."
        val isCorrect = selectedOptionIndex == q.correctIndex
        val nextScore = if (isCorrect) cur.quizScore + 1 else cur.quizScore
        val nextAnswered = cur.quizAnsweredCount + 1
        val correctLetter = listOf("A", "B", "C", "D").getOrElse(q.correctIndex) { "?" }
        val correctOpt = q.options.getOrElse(q.correctIndex) { "" }
        val feedback = if (isCorrect) {
            "Correct! Option $correctLetter ($correctOpt). ${q.explanation}"
        } else {
            "Not quite. The correct answer is $correctLetter: $correctOpt. ${q.explanation}"
        }
        val nextIndex = (cur.currentQuizIndex + 1).coerceAtMost(cur.quizQuestions.size)
        val finished = nextIndex >= cur.quizQuestions.size
        val fullStatus = if (finished) {
            "Quiz complete: $nextScore / ${cur.quizQuestions.size}."
        } else {
            "Score: $nextScore / $nextAnswered"
        }
        _state.update {
            it.copy(
                currentQuizIndex = if (finished) it.currentQuizIndex else nextIndex,
                quizScore = nextScore,
                quizAnsweredCount = nextAnswered,
                lastQuizFeedback = feedback + if (finished) "\nFinal Score: $nextScore / ${cur.quizQuestions.size}." else "",
                statusBanner = fullStatus,
            )
        }
        return feedback + if (finished) " Final score: $nextScore out of ${cur.quizQuestions.size}." else ""
    }

    fun tryEvaluateVoiceQuizAnswer(utterance: String): String? {
        val cur = _state.value
        val q = cur.currentQuestion ?: return null
        if (cur.quizAnsweredCount >= cur.quizQuestions.size) return null
        val norm = utterance.trim().lowercase(Locale.US)
        val letterIdx = when {
            norm == "a" || norm.startsWith("option a") || norm.startsWith("answer a") -> 0
            norm == "b" || norm.startsWith("option b") || norm.startsWith("answer b") -> 1
            norm == "c" || norm.startsWith("option c") || norm.startsWith("answer c") -> 2
            norm == "d" || norm.startsWith("option d") || norm.startsWith("answer d") -> 3
            norm == "1" || norm == "first" || norm == "one" -> 0
            norm == "2" || norm == "second" || norm == "two" -> 1
            norm == "3" || norm == "third" || norm == "three" -> 2
            norm == "4" || norm == "fourth" || norm == "four" -> 3
            else -> q.options.indexOfFirst { opt ->
                val o = opt.lowercase(Locale.US)
                o.isNotBlank() && (norm.contains(o) || o.contains(norm))
            }
        }
        return if (letterIdx in q.options.indices) submitQuizAnswer(letterIdx) else null
    }

    fun getReadAloudText(pageNumber: Int? = null): String {
        val cur = _state.value
        if (!cur.loaded || cur.pages.isEmpty()) return "No document loaded."
        val target = if (pageNumber != null) {
            cur.pages.getOrNull(pageNumber - 1) ?: cur.pages.first()
        } else {
            cur.pages.first()
        }
        return "Reading page ${target.pageNumber} of ${cur.title}: ${target.text.take(1500)}"
    }

    /**
     * Provides active document context so follow-up Q&A in VYOM answers from the loaded doc.
     */
    fun buildActiveContextBlock(query: String, maxChars: Int = 2200): String {
        val cur = _state.value
        if (!cur.loaded || cur.pages.isEmpty()) return ""
        val qTokens = query.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }
            .toSet()
        val bestPages = cur.pages
            .sortedByDescending { p ->
                val lower = p.text.lowercase(Locale.US)
                qTokens.count { lower.contains(it) }
            }
            .take(3)
        return buildString {
            append("[Active Study Document: ${cur.title} (${cur.totalPages} pages). ")
            bestPages.forEach { p ->
                append("Page ${p.pageNumber}: ${p.text.take(650)} | ")
            }
            append("]")
        }.take(maxChars)
    }

    fun clearDocument() {
        _state.value = DocumentStudyState()
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx)?.takeIf { it.isNotBlank() } else null
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        } ?: uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Document" } ?: "Document"
    }

    private fun inspectPdfRendererPageCount(context: Context, uri: Uri): Int {
        return try {
            val pfd: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: return 0
            pfd.use {
                PdfRenderer(it).use { renderer -> renderer.pageCount }
            }
        } catch (_: Exception) {
            0
        }
    }

    /**
     * Real PDF text extractor: decompresses FlateDecode PDF streams via java.util.zip.Inflater
     * and extracts BT..ET Tj/TJ literal strings cleanly.
     */
    internal fun extractPdfPages(pdfBytes: ByteArray, expectedPageCount: Int = 0): List<DocumentPage> {
        val rawLatin = String(pdfBytes, StandardCharsets.ISO_8859_1)
        val extractedChunks = ArrayList<String>()

        val streamRegex = Regex("""stream\r?\n(.*?)\r?\n?endstream""", setOf(RegexOption.DOT_MATCHES_ALL))
        streamRegex.findAll(rawLatin).forEach { match ->
            val rawStream = match.groupValues[1].toByteArray(StandardCharsets.ISO_8859_1)
            val decodedText = tryInflateBytes(rawStream)?.let {
                String(it, StandardCharsets.ISO_8859_1)
            } ?: match.groupValues[1]

            val text = extractPdfTextOperators(decodedText)
            if (text.isNotBlank()) {
                extractedChunks.add(text)
            }
        }

        // Also inspect uncompressed outer BT..ET blocks if present
        if (extractedChunks.isEmpty()) {
            val direct = extractPdfTextOperators(rawLatin)
            if (direct.isNotBlank()) extractedChunks.add(direct)
        }

        val merged = extractedChunks.joinToString("\n\n").trim()
        if (merged.isEmpty()) {
            val count = expectedPageCount.coerceAtLeast(1)
            return listOf(
                DocumentPage(
                    pageNumber = 1,
                    text = "PDF loaded ($count page${if (count == 1) "" else "s"}). This PDF appears image-scanned or encrypted; share specific notes or pick a text-based PDF/TXT file for deep Q&A.",
                ),
            )
        }

        return splitPlainTextIntoPages(merged, targetPages = expectedPageCount)
    }

    private fun tryInflateBytes(input: ByteArray): ByteArray? {
        if (input.size < 8) return null
        val inflater = Inflater()
        return try {
            inflater.setInput(input)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(2048)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buf, 0, n)
                }
            }
            val res = out.toByteArray()
            if (res.isNotEmpty()) res else null
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun extractPdfTextOperators(content: String): String {
        val sb = StringBuilder()
        val btEtRegex = Regex("""BT\b(.*?)\bET""", setOf(RegexOption.DOT_MATCHES_ALL))
        val blocks = btEtRegex.findAll(content).map { it.groupValues[1] }.toList()
        val scanTargets = if (blocks.isNotEmpty()) blocks else listOf(content)

        val tjRegex = Regex("""\(((?:\\.|[^\\()])*)\)\s*Tj|\[((?:.*?))\]\s*TJ""", setOf(RegexOption.DOT_MATCHES_ALL))
        val innerParenRegex = Regex("""\(((?:\\.|[^\\()])*)\)""")

        scanTargets.forEach { block ->
            var lineStarted = false
            tjRegex.findAll(block).forEach { m ->
                val single = m.groupValues[1]
                val arrayContent = m.groupValues[2]
                if (single.isNotEmpty()) {
                    sb.append(unescapePdfString(single))
                    lineStarted = true
                } else if (arrayContent.isNotEmpty()) {
                    innerParenRegex.findAll(arrayContent).forEach { part ->
                        sb.append(unescapePdfString(part.groupValues[1]))
                    }
                    lineStarted = true
                }
            }
            if (lineStarted) sb.append('\n')
        }
        return sb.toString()
            .replace(Regex("[ \t]+"), " ")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun unescapePdfString(raw: String): String {
        return raw
            .replace("\\n", "\n")
            .replace("\\r", "")
            .replace("\\t", " ")
            .replace("\\(", "(")
            .replace("\\)", ")")
            .replace("\\\\", "\\")
    }

    internal fun splitPlainTextIntoPages(rawText: String, targetPages: Int = 0): List<DocumentPage> {
        val clean = rawText.replace("\r\n", "\n").trim()
        if (clean.isEmpty()) return listOf(DocumentPage(1, ""))
        val formFeedSplit = clean.split('\u000C').map { it.trim() }.filter { it.isNotEmpty() }
        if (formFeedSplit.size > 1) {
            return formFeedSplit.mapIndexed { idx, txt -> DocumentPage(idx + 1, txt) }
        }
        val chunkSize = if (targetPages > 1) {
            (clean.length / targetPages).coerceIn(500, 2200)
        } else {
            1800
        }
        val pages = ArrayList<DocumentPage>()
        var start = 0
        var pageNum = 1
        while (start < clean.length) {
            var end = (start + chunkSize).coerceAtMost(clean.length)
            if (end < clean.length) {
                val breakIdx = clean.lastIndexOf(' ', end)
                if (breakIdx > start + 200) end = breakIdx
            }
            val slice = clean.substring(start, end).trim()
            if (slice.isNotEmpty()) {
                pages.add(DocumentPage(pageNum++, slice))
            }
            start = end + 1
        }
        return if (pages.isEmpty()) listOf(DocumentPage(1, clean)) else pages
    }

    internal fun parseQuizJson(raw: String?): List<DocumentQuizQuestion> {
        if (raw.isNullOrBlank()) return emptyList()
        val jsonStart = raw.indexOf('[')
        val jsonEnd = raw.lastIndexOf(']')
        if (jsonStart < 0 || jsonEnd <= jsonStart) return emptyList()
        return try {
            val arr = JSONArray(raw.substring(jsonStart, jsonEnd + 1))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val q = obj.optString("question").trim()
                    val optArr = obj.optJSONArray("options") ?: continue
                    val opts = (0 until optArr.length()).mapNotNull { idx ->
                        optArr.optString(idx)?.trim()?.takeIf { it.isNotEmpty() }
                    }
                    if (q.isNotEmpty() && opts.size >= 2) {
                        val correct = obj.optInt("correctIndex", 0).coerceIn(0, opts.lastIndex)
                        add(
                            DocumentQuizQuestion(
                                index = size + 1,
                                question = q,
                                options = opts.take(4),
                                correctIndex = correct,
                                explanation = obj.optString("explanation", "Derived from the loaded document."),
                                pageRef = obj.optInt("pageRef", 1).coerceAtLeast(1),
                            ),
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun buildLocalQuizFromPages(pages: List<DocumentPage>, maxQuestions: Int = 4): List<DocumentQuizQuestion> {
        val candidateSentences = pages.flatMap { p ->
            p.text.split(Regex("(?<=[.!?])\\s+|\\n+"))
                .map { it.trim() }
                .filter { it.length in 35..180 }
                .map { p.pageNumber to it }
        }
        if (candidateSentences.isEmpty()) return emptyList()
        return candidateSentences.take(maxQuestions).mapIndexed { idx, (pageNum, sentence) ->
            val words = sentence.split(Regex("\\s+")).filter { it.length >= 5 }
            val keyTerm = words.maxByOrNull { it.length }?.trim(',', '.', ';', ':', '(', ')') ?: "concept"
            val masked = sentence.replaceFirst(keyTerm, "______")
            val distractors = listOf("Latency", "Protocol", "Variance", "Syntax", "Module", "Matrix")
                .filterNot { it.equals(keyTerm, ignoreCase = true) }
                .take(3)
            val allOptions = (listOf(keyTerm) + distractors).toMutableList()
            val rotate = idx % allOptions.size
            val rotated = (allOptions.drop(rotate) + allOptions.take(rotate))
            val correctIdx = rotated.indexOf(keyTerm).coerceAtLeast(0)
            DocumentQuizQuestion(
                index = idx + 1,
                question = "Complete this key statement from page $pageNum: \"$masked\"",
                options = rotated,
                correctIndex = correctIdx,
                explanation = "Page $pageNum states: \"$sentence\"",
                pageRef = pageNum,
            )
        }
    }
}
