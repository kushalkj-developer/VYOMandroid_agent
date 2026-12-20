package com.example.live

import android.graphics.RectF
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class ArVisionTargetBox(
    val id: String,
    val label: String,
    val summary: String,
    val ymin: Int,
    val xmin: Int,
    val ymax: Int,
    val xmax: Int,
    val confidence: Float = 0.9f,
) {
    fun toCanvasRect(canvasWidth: Float, canvasHeight: Float): RectF {
        val left = (xmin.coerceIn(0, 1000) / 1000f) * canvasWidth
        val top = (ymin.coerceIn(0, 1000) / 1000f) * canvasHeight
        val right = (xmax.coerceIn(xmin + 10, 1000) / 1000f) * canvasWidth
        val bottom = (ymax.coerceIn(ymin + 10, 1000) / 1000f) * canvasHeight
        return RectF(left, top, right, bottom)
    }
}

data class ArVisionExtraction(
    val spokenText: String,
    val boxes: List<ArVisionTargetBox>,
)

/**
 * Parses normalized [ymin, xmin, ymax, xmax] (0..1000) bounding-box detections
 * from multimodal Gemini Vision replies for the AR Live Camera Vision HUD.
 */
object ArCameraVisionEngine {

    private val AR_KEYWORDS_REGEX = Regex(
        """\b(scan\s+this|explain\s+this\s+diagram|highlight\s+(?:the\s+)?parts|identify\s+(?:the\s+)?(?:parts|objects|components)|what\s+parts\s+are|point\s+out|label\s+this|ar\s+scan)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val FENCED_AR_REGEX = Regex(
        """```(?:ar_boxes|ar|vision_boxes)\s*\n?(\{[\s\S]*?\}|\[[\s\S]*?\])\s*```""",
        RegexOption.IGNORE_CASE,
    )
    private val TAG_AR_REGEX = Regex(
        """<ar_boxes>\s*(\{[\s\S]*?\}|\[[\s\S]*?\])\s*</ar_boxes>""",
        RegexOption.IGNORE_CASE,
    )

    fun isArScanPrompt(prompt: String): Boolean = AR_KEYWORDS_REGEX.containsMatchIn(prompt)

    fun buildArVisionPrompt(userPrompt: String): String {
        val base = userPrompt.trim().ifEmpty { "Scan and highlight the key parts in view." }
        return buildString {
            append(base)
            append("\nAfter your concise spoken explanation, append ONE block:\n")
            append("```ar_boxes\n")
            append("[{\"label\":\"Item\",\"summary\":\"1-sentence purpose\",\"box_2d\":[ymin,xmin,ymax,xmax]}]\n")
            append("```\n")
            append("Coordinates MUST be integers from 0 to 1000 in [ymin, xmin, ymax, xmax] order for up to 5 visible objects.")
        }
    }

    fun extractFromResponse(rawResponse: String): ArVisionExtraction {
        if (rawResponse.isBlank()) return ArVisionExtraction("", emptyList())
        val fenced = FENCED_AR_REGEX.find(rawResponse)
        val tag = if (fenced == null) TAG_AR_REGEX.find(rawResponse) else null
        val match = fenced ?: tag ?: return ArVisionExtraction(rawResponse.trim(), emptyList())

        val jsonPart = match.groupValues.getOrNull(1)?.trim().orEmpty()
        val boxes = parseBoundingBoxes(jsonPart)
        val cleanText = rawResponse.removeRange(match.range)
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
            .ifBlank {
                if (boxes.isNotEmpty()) {
                    "Detected ${boxes.joinToString(", ") { it.label }}."
                } else {
                    ""
                }
            }
        return ArVisionExtraction(spokenText = cleanText, boxes = boxes)
    }

    fun parseBoundingBoxes(rawJson: String): List<ArVisionTargetBox> {
        if (rawJson.isBlank() || rawJson.length > 16_000) return emptyList()
        return try {
            val arr = if (rawJson.trimStart().startsWith("{")) {
                val obj = JSONObject(rawJson)
                obj.optJSONArray("boxes") ?: obj.optJSONArray("objects") ?: obj.optJSONArray("detections") ?: return emptyList()
            } else {
                JSONArray(rawJson)
            }
            buildList {
                for (i in 0 until arr.length().coerceAtMost(8)) {
                    val item = arr.optJSONObject(i) ?: continue
                    val label = item.optString("label", item.optString("name", "")).trim().take(36)
                    if (label.isEmpty()) continue
                    val coords = item.optJSONArray("box_2d") ?: item.optJSONArray("bbox") ?: item.optJSONArray("box")
                    val ymin: Int
                    val xmin: Int
                    val ymax: Int
                    val xmax: Int
                    if (coords != null && coords.length() >= 4) {
                        ymin = coords.optInt(0, 0).coerceIn(0, 990)
                        xmin = coords.optInt(1, 0).coerceIn(0, 990)
                        ymax = coords.optInt(2, 1000).coerceIn(ymin + 10, 1000)
                        xmax = coords.optInt(3, 1000).coerceIn(xmin + 10, 1000)
                    } else {
                        ymin = item.optInt("ymin", 150).coerceIn(0, 990)
                        xmin = item.optInt("xmin", 150).coerceIn(0, 990)
                        ymax = item.optInt("ymax", 850).coerceIn(ymin + 10, 1000)
                        xmax = item.optInt("xmax", 850).coerceIn(xmin + 10, 1000)
                    }
                    add(
                        ArVisionTargetBox(
                            id = "ar_${i}_${label.lowercase(Locale.US).replace(' ', '_')}",
                            label = label,
                            summary = item.optString("summary", item.optString("description", "")).trim().take(180),
                            ymin = ymin,
                            xmin = xmin,
                            ymax = ymax,
                            xmax = xmax,
                            confidence = item.optDouble("confidence", 0.92).toFloat().coerceIn(0.1f, 1.0f),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
