package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.live.VoiceStylePreset
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoiceTuningBottomSheet(
    selectedStyle: VoiceStylePreset,
    speechRate: Float,
    neuralVoiceEnabled: Boolean,
    proModeEnabled: Boolean,
    lowLatencyEnabled: Boolean,
    onSelectStyle: (VoiceStylePreset) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onNeuralVoiceChange: (Boolean) -> Unit,
    onProModeChange: (Boolean) -> Unit,
    onLowLatencyChange: (Boolean) -> Unit,
    onTestVoice: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardDark,
        contentColor = TextBody,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(
                text = stringResource(R.string.live_voice_sheet_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.live_voice_style_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.accent,
                )
                Text(
                    text = stringResource(R.string.live_voice_style_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VoiceStylePreset.entries.forEach { preset ->
                        HudSelectChip(
                            label = "${preset.displayName} · ${preset.toneTag}",
                            selected = preset == selectedStyle,
                            onClick = { onSelectStyle(preset) },
                            tag = "voice_style_${preset.name.lowercase(Locale.US)}",
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.live_voice_speed_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accent,
                    )
                    Text(
                        text = String.format(Locale.US, "%.2f×", speechRate),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                }
                Slider(
                    value = speechRate,
                    onValueChange = onSpeechRateChange,
                    valueRange = 0.75f..1.50f,
                    steps = 14,
                    colors = SliderDefaults.colors(
                        thumbColor = palette.primary,
                        activeTrackColor = palette.primary,
                        inactiveTrackColor = palette.borderSoft,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("live_voice_speed_slider"),
                )
            }

            HudSettingToggleRow(
                title = stringResource(R.string.neural_voice_title),
                subtitle = stringResource(R.string.neural_voice_desc),
                checked = neuralVoiceEnabled,
                onCheckedChange = onNeuralVoiceChange,
                tag = "live_neural_voice_switch",
            )

            HudSettingToggleRow(
                title = stringResource(R.string.pro_mode_title),
                subtitle = stringResource(R.string.pro_mode_desc),
                checked = proModeEnabled,
                onCheckedChange = onProModeChange,
                tag = "live_pro_mode_switch",
            )

            HudSettingToggleRow(
                title = stringResource(R.string.live_low_latency_title),
                subtitle = stringResource(R.string.live_low_latency_desc),
                checked = lowLatencyEnabled,
                onCheckedChange = onLowLatencyChange,
                tag = "live_low_latency_switch",
            )

            OutlinedButton(
                onClick = onTestVoice,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("live_test_voice_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.VolumeUp,
                    contentDescription = null,
                    tint = palette.accent,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.test_voice_btn).uppercase(Locale.US),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
fun YouTubeLinkDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var urlDraft by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        titleContentColor = Color.White,
        textContentColor = TextBody,
        title = { Text(stringResource(R.string.live_youtube_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.live_youtube_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                Spacer(modifier = Modifier.height(2.dp))
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    placeholder = { Text(stringResource(R.string.live_youtube_dialog_hint)) },
                    singleLine = true,
                    colors = hudTextFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("live_youtube_url_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(urlDraft.trim()) },
                enabled = urlDraft.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primary,
                    contentColor = VoidBlack,
                ),
                modifier = Modifier.heightIn(min = 48.dp).testTag("live_youtube_attach_confirm"),
            ) {
                Text(stringResource(R.string.live_youtube_dialog_attach))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.live_youtube_dialog_cancel), color = TextMuted)
            }
        },
    )
}
