package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.live.LiveInterpreterEngine
import com.example.live.SpeakerSide
import com.example.system.WeatherNavigationClient
import com.example.ui.components.HudAtmosphere
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.MutedDark
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import com.example.voice.VoiceEngineViewModel
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LiveInterpreterScreen(
    viewModel: VoiceEngineViewModel,
    onBack: () -> Unit,
) {
    val handleBack = {
        viewModel.stopInterpreterListening()
        onBack()
    }
    BackHandler(onBack = handleBack)

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopInterpreterListening()
        }
    }

    val context = LocalContext.current
    val palette = LocalOrbPalette.current
    val interp by viewModel.interpreterState.collectAsStateWithLifecycle()
    var typedDraft by remember { mutableStateOf("") }
    var typedSide by remember { mutableStateOf(SpeakerSide.USER) }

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
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = handleBack,
                        modifier = Modifier.testTag("interpreter_back_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = palette.accent,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Translate,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = "LIVE INTERPRETER",
                            style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.2.sp),
                            color = Color.White,
                        )
                        Text(
                            text = interp.statusText,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                }

                Row {
                    IconButton(
                        onClick = {
                            val export = viewModel.buildInterpreterExportText()
                            if (export.isNotBlank()) {
                                WeatherNavigationClient.shareText(context, "Z.I.O Interpreter", export)
                            }
                        },
                        modifier = Modifier.testTag("interpreter_share_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share translation transcript",
                            tint = palette.accent,
                        )
                    }
                    IconButton(
                        onClick = viewModel::clearInterpreterTranscript,
                        modifier = Modifier.testTag("interpreter_clear_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = "Clear translation log",
                            tint = TextMuted,
                        )
                    }
                }
            }

            // Dual language pair selector
            HudGlassCard(modifier = Modifier.widthIn(max = 760.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "YOUR LANGUAGE: ${interp.userLanguage.displayName}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = palette.accent,
                        )
                        IconButton(
                            onClick = viewModel::swapInterpreterLanguages,
                            modifier = Modifier.testTag("interpreter_swap_langs_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = "Swap languages",
                                tint = palette.primary,
                            )
                        }
                        Text(
                            text = "PARTNER: ${interp.partnerLanguage.displayName}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = palette.accent,
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LiveInterpreterEngine.SUPPORTED_LANGUAGES.forEach { lang ->
                            val isSelected = lang.code == interp.userLanguage.code
                            HudSelectChip(
                                label = "You: ${lang.displayName}",
                                selected = isSelected,
                                onClick = { viewModel.setInterpreterUserLanguage(lang) },
                                tag = "interp_user_${lang.code.lowercase(Locale.US)}",
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LiveInterpreterEngine.SUPPORTED_LANGUAGES.forEach { lang ->
                            val isSelected = lang.code == interp.partnerLanguage.code
                            HudSelectChip(
                                label = "Partner: ${lang.displayName}",
                                selected = isSelected,
                                onClick = { viewModel.setInterpreterPartnerLanguage(lang) },
                                tag = "interp_partner_${lang.code.lowercase(Locale.US)}",
                            )
                        }
                    }
                }
            }

            // Dual Speaker Mic Buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val userListening = interp.listeningSide == SpeakerSide.USER
                Button(
                    onClick = {
                        typedSide = SpeakerSide.USER
                        if (userListening) viewModel.stopInterpreterListening()
                        else viewModel.startInterpreterListening(SpeakerSide.USER)
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (userListening) palette.primary else CardDark,
                        contentColor = if (userListening) VoidBlack else palette.accent,
                    ),
                    border = BorderStroke(1.dp, palette.borderMed),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .testTag("interpreter_speak_user_btn"),
                ) {
                    Icon(
                        imageVector = if (userListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (userListening) "STOP (${interp.userLanguage.displayName})" else "SPEAK (${interp.userLanguage.displayName})",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                val partnerListening = interp.listeningSide == SpeakerSide.PARTNER
                OutlinedButton(
                    onClick = {
                        typedSide = SpeakerSide.PARTNER
                        if (partnerListening) viewModel.stopInterpreterListening()
                        else viewModel.startInterpreterListening(SpeakerSide.PARTNER)
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (partnerListening) palette.primary else BorderSubtle),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (partnerListening) palette.container else MutedDark,
                        contentColor = palette.accent,
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .testTag("interpreter_speak_partner_btn"),
                ) {
                    Icon(
                        imageVector = if (partnerListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (partnerListening) "STOP (${interp.partnerLanguage.displayName})" else "THEIRS (${interp.partnerLanguage.displayName})",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            // Live Translated Dialogue Feed
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(interp.turns.reversed(), key = { it.id }) { turn ->
                    val isUser = turn.speakerSide == SpeakerSide.USER
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isUser) CardDark else MutedDark)
                            .border(1.dp, if (isUser) palette.borderSoft else BorderSubtle, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "${turn.sourceLangName} -> ${turn.targetLangName}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = palette.accent,
                        )
                        Text(
                            text = turn.originalText,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                        Text(
                            text = turn.translatedText,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                        )
                    }
                }
            }

            // Text fallback input
            val sendTyped = {
                val clean = typedDraft.trim()
                if (clean.isNotEmpty()) {
                    typedDraft = ""
                    viewModel.submitInterpreterText(typedSide, clean)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = typedDraft,
                    onValueChange = { typedDraft = it },
                    placeholder = {
                        val sideName = if (typedSide == SpeakerSide.USER) interp.userLanguage.displayName else interp.partnerLanguage.displayName
                        Text("Type phrase in $sideName...", color = TextMuted)
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { sendTyped() }),
                    colors = hudTextFieldColors(),
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("interpreter_text_input"),
                )
                IconButton(
                    onClick = sendTyped,
                    enabled = typedDraft.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (typedDraft.isNotBlank()) palette.primary else MutedDark)
                        .testTag("interpreter_send_text_btn"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Translate phrase",
                        tint = if (typedDraft.isNotBlank()) VoidBlack else TextMuted,
                    )
                }
            }
        }
    }
}
