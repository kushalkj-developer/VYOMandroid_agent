package com.example.voice

import android.content.Context
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Pure-Kotlin SentencePiece Unigram / BPE tokenizer backed by Sherpa-ONNX's `bpe.model`
 * and `tokens.txt` so ANY custom wake phrase (e.g. "Hey Vyom", "Hey Kushal") is converted
 * at runtime into exact Sherpa KeywordSpotter BPE tokens without Python or app restarts.
 */
class SherpaBpeTokenizer private constructor(
    private val pieceScores: Map<String, Float>,
    private val validTokens: Set<String>,
) {

    data class TokenizedKeyword(
        val phrase: String,
        val tokens: List<String>,
        val tokensLine: String,
        val keywordSpecLine: String,
        val isValid: Boolean,
        val missingCharacters: String = "",
    )

    fun tokenizePhrase(
        rawPhrase: String,
        sensitivity: WakeWordSensitivity = WakeWordSensitivity.MEDIUM,
    ): TokenizedKeyword {
        val clean = WakeWordMatcher.sanitizePhraseInput(rawPhrase)
        if (clean.isBlank()) {
            return TokenizedKeyword(
                phrase = "",
                tokens = emptyList(),
                tokensLine = "",
                keywordSpecLine = "",
                isValid = false,
            )
        }

        // Clean to characters present in GigaSpeech BPE alphabet (A-Z, apostrophe, spaces).
        val upperWords = clean.uppercase(Locale.US)
            .replace(Regex("[^A-Z'\\s]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }

        if (upperWords.isEmpty()) {
            return TokenizedKeyword(
                phrase = clean,
                tokens = emptyList(),
                tokensLine = "",
                keywordSpecLine = "",
                isValid = false,
            )
        }

        val normalizedInput = upperWords.joinToString(separator = "", transform = { "${SPIECE_UNDERLINE}$it" })
        val n = normalizedInput.length
        val bestScore = DoubleArray(n + 1) { Double.NEGATIVE_INFINITY }
        val nextBreak = IntArray(n + 1) { -1 }
        bestScore[n] = 0.0

        val maxPieceLen = pieceScores.keys.maxOfOrNull { it.length }?.coerceAtLeast(1) ?: 16

        for (idx in n - 1 downTo 0) {
            val maxEnd = (idx + maxPieceLen).coerceAtMost(n)
            for (end in (idx + 1)..maxEnd) {
                val sub = normalizedInput.substring(idx, end)
                val sc = pieceScores[sub] ?: continue
                if (sub !in validTokens) continue
                val tailScore = bestScore[end]
                if (tailScore == Double.NEGATIVE_INFINITY) continue
                val candidate = sc.toDouble() + tailScore
                if (candidate > bestScore[idx]) {
                    bestScore[idx] = candidate
                    nextBreak[idx] = end
                }
            }
            // Fallback single-char step if present in validTokens
            if (nextBreak[idx] == -1) {
                val single = normalizedInput.substring(idx, idx + 1)
                if (single in validTokens && bestScore[idx + 1] != Double.NEGATIVE_INFINITY) {
                    bestScore[idx] = -50.0 + bestScore[idx + 1]
                    nextBreak[idx] = idx + 1
                }
            }
        }

        if (nextBreak[0] == -1) {
            val missing = normalizedInput.filter { it.toString() !in validTokens }.toSet().joinToString("")
            return TokenizedKeyword(
                phrase = clean,
                tokens = emptyList(),
                tokensLine = "",
                keywordSpecLine = "",
                isValid = false,
                missingCharacters = missing,
            )
        }

        val emitted = mutableListOf<String>()
        var pos = 0
        while (pos < n) {
            val nxt = nextBreak[pos]
            if (nxt <= pos) break
            emitted.add(normalizedInput.substring(pos, nxt))
            pos = nxt
        }

        val tokensLine = emitted.joinToString(" ")
        val alias = clean.replace(Regex("\\s+"), "_")
        val scoreStr = String.format(Locale.US, "%.2f", sensitivity.keywordsScore)
        val threshStr = String.format(Locale.US, "%.2f", sensitivity.keywordsThreshold)
        val keywordSpecLine = "$tokensLine :$scoreStr #$threshStr @$alias"

        return TokenizedKeyword(
            phrase = clean,
            tokens = emitted,
            tokensLine = tokensLine,
            keywordSpecLine = keywordSpecLine,
            isValid = emitted.isNotEmpty(),
        )
    }

    fun buildKeywordsFileContent(
        phrases: List<String>,
        sensitivity: WakeWordSensitivity,
    ): String {
        return phrases
            .map { WakeWordMatcher.sanitizePhraseInput(it) }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase(Locale.US) }
            .map { tokenizePhrase(it, sensitivity) }
            .filter { it.isValid }
            .joinToString("\n") { it.keywordSpecLine }
    }

    companion object {
        private const val SPIECE_UNDERLINE = "\u2581"
        private const val ASSET_MODEL_DIR = "sherpa_kws"

        fun fromAssets(context: Context): SherpaBpeTokenizer {
            return context.assets.open("$ASSET_MODEL_DIR/bpe.model").use { bpeStream ->
                context.assets.open("$ASSET_MODEL_DIR/tokens.txt").use { tokensStream ->
                    fromStreams(bpeStream, tokensStream)
                }
            }
        }

        fun fromDirectory(modelDir: File): SherpaBpeTokenizer {
            val bpeFile = File(modelDir, "bpe.model")
            val tokensFile = File(modelDir, "tokens.txt")
            return bpeFile.inputStream().use { bpeStream ->
                tokensFile.inputStream().use { tokensStream ->
                    fromStreams(bpeStream, tokensStream)
                }
            }
        }

        fun fromStreams(bpeStream: InputStream, tokensStream: InputStream): SherpaBpeTokenizer {
            val validTokens = tokensStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.mapNotNull { line ->
                    val parts = line.trim().split(Regex("\\s+"))
                    parts.firstOrNull()?.takeIf { it.isNotEmpty() }
                }.toSet()
            }
            val scores = parseSentencePieceModelScores(bpeStream.readBytes())
            return SherpaBpeTokenizer(
                pieceScores = scores,
                validTokens = validTokens,
            )
        }

        /**
         * Minimal protobuf wire-format parser for SentencePiece `ModelProto`:
         * field 1 (repeated SentencePiece message):
         *   - field 1 (string piece)
         *   - field 2 (float score)
         *   - field 3 (enum type: 1 = NORMAL)
         */
        internal fun parseSentencePieceModelScores(bytes: ByteArray): Map<String, Float> {
            val scores = LinkedHashMap<String, Float>(512)
            var idx = 0
            while (idx < bytes.size) {
                val (tag, afterTag) = readVarint(bytes, idx)
                idx = afterTag
                val fieldNum = tag ushr 3
                val wireType = tag and 0x7
                when (wireType) {
                    2 -> { // Length-delimited
                        val (len, afterLen) = readVarint(bytes, idx)
                        val end = (afterLen + len).coerceAtMost(bytes.size)
                        if (fieldNum == 1) {
                            parsePieceEntry(bytes, afterLen, end)?.let { (piece, score) ->
                                scores[piece] = score
                            }
                        }
                        idx = end
                    }
                    0 -> {
                        val (_, next) = readVarint(bytes, idx)
                        idx = next
                    }
                    1 -> idx += 8
                    5 -> idx += 4
                    else -> break
                }
            }
            return scores
        }

        private fun parsePieceEntry(bytes: ByteArray, start: Int, end: Int): Pair<String, Float>? {
            var i = start
            var piece: String? = null
            var score = 0f
            var type = 1
            while (i < end) {
                val (tag, afterTag) = readVarint(bytes, i)
                i = afterTag
                val fieldNum = tag ushr 3
                val wireType = tag and 0x7
                when (wireType) {
                    2 -> {
                        val (len, afterLen) = readVarint(bytes, i)
                        val strEnd = (afterLen + len).coerceAtMost(end)
                        if (fieldNum == 1) {
                            piece = String(bytes, afterLen, strEnd - afterLen, Charsets.UTF_8)
                        }
                        i = strEnd
                    }
                    5 -> {
                        if (i + 4 <= end && fieldNum == 2) {
                            score = ByteBuffer.wrap(bytes, i, 4).order(ByteOrder.LITTLE_ENDIAN).float
                        }
                        i += 4
                    }
                    0 -> {
                        val (value, next) = readVarint(bytes, i)
                        if (fieldNum == 3) type = value
                        i = next
                    }
                    1 -> i += 8
                    else -> break
                }
            }
            val resolved = piece ?: return null
            if (type != 1 || resolved.isEmpty()) return null
            return resolved to score
        }

        private fun readVarint(bytes: ByteArray, start: Int): Pair<Int, Int> {
            var result = 0
            var shift = 0
            var i = start
            while (i < bytes.size) {
                val b = bytes[i].toInt() and 0xFF
                i++
                result = result or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
            }
            return result to i
        }
    }
}
