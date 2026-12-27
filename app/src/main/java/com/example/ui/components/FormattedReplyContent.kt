package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.delay
import java.util.Locale

sealed interface ReplySegment {
    data class TextBlock(val text: String) : ReplySegment
    data class CodeBlock(val language: String, val code: String) : ReplySegment
}

/**
 * Lossless line-by-line formatter parser that separates fenced Markdown code blocks
 * (` ```lang ... ``` `) from structured prose while preserving every line break, tab,
 * leading space, and spacing verbatim.
 */
object ReplyFormatParser {

    private val OPEN_FENCE_REGEX = Regex("""^\s{0,3}```(.*)$""")
    private val CLOSE_FENCE_REGEX = Regex("""^\s{0,3}```\s*$""")

    fun parse(rawText: String): List<ReplySegment> {
        if (rawText.isEmpty()) return emptyList()
        val normalizedNewlines = rawText.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalizedNewlines.split('\n')

        val segments = mutableListOf<ReplySegment>()
        val proseBuffer = mutableListOf<String>()
        val codeBuffer = mutableListOf<String>()
        var inCode = false
        var codeLang = ""

        fun flushProse() {
            if (proseBuffer.isEmpty()) return
            // Drop purely boundary blank lines injected adjacent to a code fence while preserving internal spacing.
            var start = 0
            var end = proseBuffer.size
            while (start < end && proseBuffer[start].isEmpty() && segments.isNotEmpty()) {
                start++
            }
            while (end > start && proseBuffer[end - 1].isEmpty() && inCode) {
                end--
            }
            if (start < end) {
                val joined = proseBuffer.subList(start, end).joinToString("\n")
                if (joined.isNotBlank()) {
                    segments += ReplySegment.TextBlock(joined)
                }
            }
            proseBuffer.clear()
        }

        lines.forEach { line ->
            if (!inCode) {
                val openMatch = OPEN_FENCE_REGEX.matchEntire(line)
                if (openMatch != null) {
                    inCode = true
                    codeLang = openMatch.groupValues[1].trim()
                    flushProse()
                } else {
                    proseBuffer += line
                }
            } else {
                if (CLOSE_FENCE_REGEX.matches(line)) {
                    segments += ReplySegment.CodeBlock(
                        language = codeLang,
                        code = codeBuffer.joinToString("\n"),
                    )
                    codeBuffer.clear()
                    codeLang = ""
                    inCode = false
                } else {
                    codeBuffer += line
                }
            }
        }

        if (inCode) {
            segments += ReplySegment.CodeBlock(
                language = codeLang,
                code = codeBuffer.joinToString("\n"),
            )
        } else if (proseBuffer.isNotEmpty()) {
            val joined = proseBuffer.joinToString("\n").trim('\n')
            if (joined.isNotEmpty()) {
                segments += ReplySegment.TextBlock(joined)
            }
        }

        return if (segments.isEmpty() && rawText.isNotBlank()) {
            listOf(ReplySegment.TextBlock(normalizedNewlines.trim('\n')))
        } else {
            segments
        }
    }
}

@Composable
fun FormattedReplyContent(
    text: String,
    modifier: Modifier = Modifier,
    textColor: Color = TextBody,
    textStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    textAlign: TextAlign = TextAlign.Start,
    testTagPrefix: String = "reply",
) {
    val segments = remember(text) { ReplyFormatParser.parse(text) }
    var codeIndexCounter = 0

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        segments.forEach { segment ->
            when (segment) {
                is ReplySegment.TextBlock -> {
                    Text(
                        text = segment.text,
                        style = textStyle,
                        color = textColor,
                        textAlign = textAlign,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is ReplySegment.CodeBlock -> {
                    val idx = codeIndexCounter++
                    CodeBlockSurface(
                        language = segment.language,
                        code = segment.code,
                        copyButtonTag = "${testTagPrefix}_copy_code_$idx",
                        codeTextTag = "${testTagPrefix}_code_text_$idx",
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeBlockSurface(
    language: String,
    code: String,
    copyButtonTag: String,
    codeTextTag: String,
) {
    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    var copiedRecently by remember(code) { mutableStateOf(false) }

    LaunchedEffect(copiedRecently) {
        if (copiedRecently) {
            delay(1_500L)
            copiedRecently = false
        }
    }

    val headerLabel = language.takeIf { it.isNotBlank() }?.uppercase(Locale.US) ?: "CODE"

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = VoidBlack.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardDark.copy(alpha = 0.92f))
                    .padding(start = 12.dp, end = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.0.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = palette.accent,
                )

                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText(headerLabel, code))
                            copiedRecently = true
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag(copyButtonTag),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = if (copiedRecently) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.reply_copy_code_cd),
                        tint = if (copiedRecently) Color(0xFF4ADE80) else palette.accent,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(
                            if (copiedRecently) R.string.reply_code_copied else R.string.reply_copy_code,
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.4.sp,
                        ),
                        color = if (copiedRecently) Color(0xFF4ADE80) else TextMuted,
                    )
                }
            }

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.55f))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MutedDark.copy(alpha = 0.25f))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = code,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 19.sp,
                        ),
                        softWrap = false,
                        color = Color(0xFFE6EDF3),
                        modifier = Modifier.testTag(codeTextTag),
                    )
                }
            }
        }
    }
}
