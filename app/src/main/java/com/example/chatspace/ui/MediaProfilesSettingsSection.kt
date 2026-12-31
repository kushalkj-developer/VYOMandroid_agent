package com.example.chatspace.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chatspace.media.MediaApiFormat
import com.example.chatspace.media.MediaGenerationProfile
import com.example.chatspace.media.MediaProfileKind
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack

/**
 * Settings > Models section for dedicated Image & Video generation API profiles.
 * All fields start EMPTY — keys are encrypted via Android Keystore AES-256-GCM.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaProfilesSettingsSection(
    profiles: List<MediaGenerationProfile>,
    onSaveProfile: (
        existingId: String?,
        kind: MediaProfileKind,
        name: String,
        apiFormat: MediaApiFormat,
        baseUrl: String,
        modelId: String,
        rawApiKey: String,
    ) -> Result<MediaGenerationProfile>,
    onToggleEnabled: (profileId: String, enabled: Boolean) -> Unit,
    onDeleteProfile: (profileId: String) -> Unit,
) {
    val palette = LocalOrbPalette.current
    var editingId by remember { mutableStateOf<String?>(null) }
    var kindDraft by remember { mutableStateOf(MediaProfileKind.IMAGE) }
    var formatDraft by remember { mutableStateOf(MediaApiFormat.OPENAI_IMAGES) }
    var nameDraft by remember { mutableStateOf("") }
    var baseUrlDraft by remember { mutableStateOf("") }
    var modelIdDraft by remember { mutableStateOf("") }
    var apiKeyDraft by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    fun resetForm() {
        editingId = null
        nameDraft = ""
        baseUrlDraft = ""
        modelIdDraft = ""
        apiKeyDraft = ""
        showKey = false
        formError = null
        formatDraft = if (kindDraft == MediaProfileKind.VIDEO) {
            MediaApiFormat.GEMINI_REST
        } else {
            MediaApiFormat.OPENAI_IMAGES
        }
    }

    val availableFormats = remember(kindDraft) {
        MediaApiFormat.entries.filter {
            if (kindDraft == MediaProfileKind.VIDEO) it.supportsVideo else it.supportsImage
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark.copy(alpha = 0.90f),
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (editingId == null) "Image & Video Generation Models" else "Edit Media Profile",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                        Text(
                            text = "Dedicated API profiles for Image and Video tabs. You can also reuse chat providers flagged Image Gen or Video Gen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextDim,
                        )
                    }
                    if (editingId != null) {
                        TextButton(
                            onClick = { resetForm() },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Cancel", color = TextMuted) }
                    }
                }

                // Kind selector: Image | Video
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MediaProfileKind.entries.forEach { k ->
                        FilterChip(
                            selected = kindDraft == k,
                            onClick = {
                                kindDraft = k
                                formatDraft = if (k == MediaProfileKind.VIDEO) {
                                    MediaApiFormat.GEMINI_REST
                                } else {
                                    MediaApiFormat.OPENAI_IMAGES
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (k == MediaProfileKind.IMAGE) Icons.Rounded.Image else Icons.Rounded.Videocam,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text(k.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primary.copy(alpha = 0.25f),
                                selectedLabelColor = palette.accent,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("media_profile_kind_${k.name.lowercase()}"),
                        )
                    }
                }

                // API format selector
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    availableFormats.forEach { fmt ->
                        FilterChip(
                            selected = formatDraft == fmt,
                            onClick = { formatDraft = fmt },
                            label = { Text(fmt.displayName, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.accent.copy(alpha = 0.22f),
                                selectedLabelColor = palette.accent,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("media_profile_format_${fmt.name.lowercase()}"),
                        )
                    }
                }

                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Profile Name") },
                    placeholder = { Text("Optional label (e.g. Studio ${kindDraft.label})") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("media_profile_name_input"),
                )

                OutlinedTextField(
                    value = baseUrlDraft,
                    onValueChange = { baseUrlDraft = it },
                    label = { Text("Base URL") },
                    placeholder = { Text(formatDraft.baseUrlHint) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    trailingIcon = {
                        if (baseUrlDraft.isBlank()) {
                            TextButton(
                                onClick = { baseUrlDraft = formatDraft.baseUrlHint },
                                modifier = Modifier.testTag("media_profile_fill_url_btn"),
                            ) {
                                Text("Fill URL", fontSize = 11.sp, color = palette.accent)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("media_profile_base_url_input"),
                )

                OutlinedTextField(
                    value = modelIdDraft,
                    onValueChange = { modelIdDraft = it },
                    label = { Text("${kindDraft.label} Model ID") },
                    placeholder = { Text("Enter exact API model ID") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("media_profile_model_id_input"),
                )

                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    label = { Text("API Key") },
                    placeholder = {
                        Text(
                            if (editingId != null) "Leave blank to keep saved key"
                            else "Paste API key (encrypted on save)",
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = palette.accent) },
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showKey) "Hide API key" else "Show API key",
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("media_profile_api_key_input"),
                )

                formError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF6B6B),
                    )
                }

                Button(
                    onClick = {
                        val res = onSaveProfile(
                            editingId,
                            kindDraft,
                            nameDraft,
                            formatDraft,
                            baseUrlDraft,
                            modelIdDraft,
                            apiKeyDraft,
                        )
                        res.onSuccess { resetForm() }
                            .onFailure { err -> formError = err.message ?: "Could not save profile." }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("media_profile_save_btn"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (editingId == null) "Save ${kindDraft.label} Profile" else "Update Profile")
                }
            }
        }

        if (profiles.isNotEmpty()) {
            Text(
                text = "Saved Media Profiles (${profiles.size})",
                style = MaterialTheme.typography.titleSmall,
                color = TextMuted,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            profiles.forEach { p ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = CardDark.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("media_profile_card_${p.id}"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = if (p.kind == MediaProfileKind.IMAGE) Icons.Rounded.Image else Icons.Rounded.Videocam,
                                    contentDescription = p.kind.label,
                                    tint = palette.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column {
                                    Text(
                                        text = p.displayLabel,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "${p.kind.label} · ${p.apiFormat.displayName} · ${p.modelId}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted,
                                    )
                                    if (p.keyPreview.isNotBlank()) {
                                        Text(
                                            text = "Key: ${p.keyPreview}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                            color = TextDim,
                                        )
                                    }
                                }
                            }
                            Switch(
                                checked = p.enabled,
                                onCheckedChange = { onToggleEnabled(p.id, it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = VoidBlack,
                                    checkedTrackColor = palette.accent,
                                ),
                            )
                        }
                        HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            IconButton(
                                onClick = {
                                    editingId = p.id
                                    kindDraft = p.kind
                                    formatDraft = p.apiFormat
                                    nameDraft = p.name
                                    baseUrlDraft = p.baseUrl
                                    modelIdDraft = p.modelId
                                    apiKeyDraft = ""
                                    formError = null
                                },
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit media profile", tint = TextBody)
                            }
                            IconButton(onClick = { onDeleteProfile(p.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete media profile", tint = Color(0xFFFF7A7A))
                            }
                        }
                    }
                }
            }
        }
    }
}
