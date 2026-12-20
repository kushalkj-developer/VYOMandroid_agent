package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.HudAtmosphere
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.VoiceEngineViewModel
import com.example.voice.VoiceUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentStudyBuddyScreen(
    state: VoiceUiState,
    viewModel: VoiceEngineViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val palette = LocalOrbPalette.current
    val doc = state.documentStudyState
    var selectedPage by remember(doc.totalPages) { mutableIntStateOf(1) }
    var docQuestion by remember { mutableStateOf("") }

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.loadStudyDocument(uri)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack),
    ) {
        HudAtmosphere()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("doc_buddy_back_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = palette.accent,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = null,
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DOCUMENT STUDY BUDDY",
                        style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.2.sp),
                        color = Color.White,
                    )
                    Text(
                        text = doc.statusBanner,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }

            if (doc.isBusy) {
                LinearProgressIndicator(
                    color = palette.accent,
                    trackColor = MutedDark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                HudGlassCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (doc.loaded) doc.title else "No Document Loaded",
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                )
                                Text(
                                    text = if (doc.loaded) "${doc.totalPages} pages · ${doc.mimeType}" else "Pick a PDF, TXT, or Markdown notes file",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted,
                                )
                            }
                            Button(
                                onClick = {
                                    docPickerLauncher.launch(arrayOf("application/pdf", "text/plain", "text/markdown", "*/*"))
                                },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.primary, contentColor = VoidBlack),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("doc_buddy_pick_btn"),
                            ) {
                                Icon(imageVector = Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("OPEN FILE", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp))
                            }
                        }

                        if (doc.loaded) {
                            if (doc.totalPages > 1) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    (1..doc.totalPages.coerceAtMost(8)).forEach { page ->
                                        HudSelectChip(
                                            label = "Page $page",
                                            selected = selectedPage == page,
                                            onClick = { selectedPage = page },
                                            tag = "doc_page_chip_$page",
                                        )
                                    }
                                }
                            }

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.summarizeActiveDocument(speakResult = true) },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, palette.accentBorderSoft),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("doc_summarize_btn"),
                                ) {
                                    Icon(imageVector = Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("SUMMARIZE", style = MaterialTheme.typography.labelSmall)
                                }

                                OutlinedButton(
                                    onClick = { viewModel.explainDocumentPage(selectedPage, speakResult = true) },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, palette.borderSoft),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.accent),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("doc_explain_page_btn"),
                                ) {
                                    Text("EXPLAIN PAGE $selectedPage", style = MaterialTheme.typography.labelSmall)
                                }

                                OutlinedButton(
                                    onClick = { viewModel.readActiveDocumentAloud(selectedPage) },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, BorderSubtle),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextBody),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("doc_read_aloud_btn"),
                                ) {
                                    Icon(imageVector = Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("READ ALOUD", style = MaterialTheme.typography.labelSmall)
                                }

                                OutlinedButton(
                                    onClick = { viewModel.startDocumentQuiz(speakFirstQuestion = true) },
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, palette.primary),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.primary),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("doc_quiz_btn"),
                                ) {
                                    Icon(imageVector = Icons.Rounded.Quiz, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("QUIZ ME", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                if (doc.summaryText.isNotBlank()) {
                    HudSectionLabel("Summary")
                    HudGlassCard {
                        Text(
                            text = doc.summaryText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextBody,
                            modifier = Modifier.testTag("doc_summary_text"),
                        )
                    }
                }

                if (doc.explanationText.isNotBlank()) {
                    HudSectionLabel("Page ${doc.explainedPage ?: selectedPage} Breakdown")
                    HudGlassCard {
                        Text(
                            text = doc.explanationText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextBody,
                            modifier = Modifier.testTag("doc_explanation_text"),
                        )
                    }
                }

                val q = doc.currentQuestion
                if (q != null) {
                    HudSectionLabel("Study Quiz · Score ${doc.quizScore}/${doc.quizAnsweredCount}")
                    HudGlassCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Q${q.index + 1} (Page ${q.pageRef}): ${q.question}",
                                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                            q.options.forEachIndexed { idx, opt ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MutedDark)
                                        .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                        .clickable { viewModel.submitDocumentQuizOption(idx) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                        .testTag("doc_quiz_opt_$idx"),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${('A' + idx)}. $opt",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextBody,
                                    )
                                }
                            }
                            if (doc.lastQuizFeedback.isNotBlank()) {
                                Text(
                                    text = doc.lastQuizFeedback,
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    color = palette.accent,
                                    modifier = Modifier.testTag("doc_quiz_feedback"),
                                )
                            }
                        }
                    }
                }

                if (doc.loaded) {
                    val askDoc = {
                        val qText = docQuestion.trim()
                        if (qText.isNotEmpty()) {
                            docQuestion = ""
                            viewModel.submitTextQuery("Regarding the document ${doc.title}: $qText")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = docQuestion,
                            onValueChange = { docQuestion = it },
                            placeholder = { Text("Ask Z.I.O a question about this document...", color = TextMuted) },
                            singleLine = true,
                            colors = hudTextFieldColors(),
                            shape = CircleShape,
                            modifier = Modifier.weight(1f).testTag("doc_question_input"),
                        )
                        IconButton(
                            onClick = askDoc,
                            enabled = docQuestion.isNotBlank(),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(if (docQuestion.isNotBlank()) palette.primary else MutedDark)
                                .testTag("doc_question_send_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Ask about document",
                                tint = if (docQuestion.isNotBlank()) VoidBlack else TextMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}
