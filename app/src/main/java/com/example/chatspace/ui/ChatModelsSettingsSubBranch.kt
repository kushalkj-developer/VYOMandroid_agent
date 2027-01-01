package com.example.chatspace.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.chatspace.ChatSpaceViewModel
import com.example.chatspace.model.ModelCapabilities
import com.example.chatspace.model.ModelProviderConfig
import com.example.chatspace.model.ProviderApiType
import com.example.chatspace.router.KeyUsageMetrics
import com.example.chatspace.router.PoolKeyConfig
import com.example.chatspace.router.ProviderPreset
import com.example.chatspace.router.RoutingMode
import com.example.chatspace.search.SearchProviderType
import androidx.compose.material.icons.rounded.Refresh
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack

/**
 * Settings > Models screen.
 * All add-provider fields start completely EMPTY — no hardcoded model names, URLs, or API keys.
 * Also includes an optional opt-in toggle to reuse VYOM's existing configured Gemini setup.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatModelsSettingsSubBranch(
    chatViewModel: ChatSpaceViewModel,
    onBackToRoot: () -> Unit,
) {
    BackHandler(onBack = onBackToRoot)

    val state by chatViewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalOrbPalette.current

    // Strictly empty initial fields for BYO provider creation
    var editingProviderId by remember { mutableStateOf<String?>(null) }
    var nameDraft by remember { mutableStateOf("") }
    var apiTypeDraft by remember { mutableStateOf(ProviderApiType.OPENROUTER) }
    var baseUrlDraft by remember { mutableStateOf("") }
    var apiKeyDraft by remember { mutableStateOf("") }
    var modelIdDraft by remember { mutableStateOf("") }
    var inputCostDraft by remember { mutableStateOf("") }
    var outputCostDraft by remember { mutableStateOf("") }
    var capTools by remember { mutableStateOf(false) }
    var capVision by remember { mutableStateOf(false) }
    var capImageGen by remember { mutableStateOf(false) }
    var capVideoGen by remember { mutableStateOf(false) }
    var capThinking by remember { mutableStateOf(false) }
    var setDefaultDraft by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<ModelProviderConfig?>(null) }

    androidx.compose.runtime.LaunchedEffect(state.pendingSettingsApiType) {
        val requested = chatViewModel.consumePendingSettingsApiType()
        if (requested != null && requested != ProviderApiType.VYOM_GEMINI_REUSE) {
            editingProviderId = null
            apiTypeDraft = requested
            nameDraft = ""
            baseUrlDraft = ""
            apiKeyDraft = ""
            modelIdDraft = ""
            formError = null
        }
    }

    fun resetForm() {
        editingProviderId = null
        nameDraft = ""
        apiTypeDraft = ProviderApiType.OPENAI_COMPAT
        baseUrlDraft = ""
        apiKeyDraft = ""
        modelIdDraft = ""
        inputCostDraft = ""
        outputCostDraft = ""
        capTools = false
        capVision = false
        capImageGen = false
        capVideoGen = false
        capThinking = false
        setDefaultDraft = false
        showKey = false
        formError = null
        chatViewModel.clearTestConnectionStatus()
    }

    val byoTypes = remember { ProviderApiType.byoSelectableTypes }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Optional shortcut to reuse VYOM's existing configured Gemini setup
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Reuse Existing VYOM Gemini",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                    )
                    Text(
                        text = if (state.existingGeminiAvailable) {
                            "Optional shortcut using the key & model already saved in Settings > API Engine."
                        } else {
                            "No key found in Settings > API Engine yet. You can add any BYO provider below."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = state.reuseExistingGeminiEnabled,
                    onCheckedChange = { chatViewModel.toggleReuseExistingVyomGemini(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBlack,
                        checkedTrackColor = palette.accent,
                    ),
                    modifier = Modifier.testTag("models_reuse_vyom_gemini_switch"),
                )
            }
        }

        // Banners
        state.statusBanner?.let { msg ->
            StatusBannerRow(
                text = msg,
                isError = false,
                onDismiss = { chatViewModel.dismissBanners() },
            )
        }
        state.errorBanner?.let { msg ->
            StatusBannerRow(
                text = msg,
                isError = true,
                onDismiss = { chatViewModel.dismissBanners() },
            )
        }

        // ─── 3-Tier FreeLLM Smart Router & Paste-Only Key Pool ───
        FreeLlmCatalogCard(
            state = state,
            chatViewModel = chatViewModel,
        )

        // Add / Edit Provider Form (starts completely empty)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark.copy(alpha = 0.90f),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (editingProviderId == null) "Add Model Provider" else "Edit Model Provider",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    if (editingProviderId != null) {
                        TextButton(
                            onClick = { resetForm() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("models_cancel_edit_btn"),
                        ) {
                            Text("Cancel", color = TextMuted)
                        }
                    }
                }

                Text(
                    text = "All fields start empty. API keys are encrypted with Android Keystore AES-256-GCM and never logged.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextDim,
                )

                // API Type chips
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    byoTypes.forEach { type ->
                        FilterChip(
                            selected = apiTypeDraft == type,
                            onClick = { apiTypeDraft = type },
                            label = { Text(type.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primary.copy(alpha = 0.25f),
                                selectedLabelColor = palette.accent,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("models_api_type_${type.name.lowercase()}"),
                        )
                    }
                }

                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Provider Name") },
                    placeholder = { Text("Optional display label") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("models_name_input"),
                )

                OutlinedTextField(
                    value = baseUrlDraft,
                    onValueChange = { baseUrlDraft = it },
                    label = { Text("Base URL") },
                    placeholder = { Text(apiTypeDraft.baseUrlHint) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    trailingIcon = {
                        if (baseUrlDraft.isBlank() && apiTypeDraft != ProviderApiType.OPENAI_COMPAT) {
                            TextButton(
                                onClick = { baseUrlDraft = apiTypeDraft.baseUrlHint },
                                modifier = Modifier.testTag("models_fill_endpoint_btn"),
                            ) {
                                Text("Fill URL", fontSize = 11.sp, color = palette.accent)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("models_base_url_input"),
                )

                OutlinedTextField(
                    value = modelIdDraft,
                    onValueChange = { modelIdDraft = it },
                    label = { Text("Model ID") },
                    placeholder = { Text("Enter exact provider model ID") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("models_model_id_input"),
                )

                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    label = { Text("API Key") },
                    placeholder = {
                        Text(
                            if (editingProviderId != null) "Leave blank to keep saved key"
                            else "Paste API key (encrypted on save)",
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = palette.accent) },
                    trailingIcon = {
                        IconButton(
                            onClick = { showKey = !showKey },
                            modifier = Modifier.testTag("models_toggle_key_visibility"),
                        ) {
                            Icon(
                                imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (showKey) "Hide API key" else "Show API key",
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("models_api_key_input"),
                )

                // Capabilities
                Text(
                    text = "Capabilities",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextBody,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CapabilityChip("Tools", capTools, "models_cap_tools") { capTools = it }
                    CapabilityChip("Vision", capVision, "models_cap_vision") { capVision = it }
                    CapabilityChip("Image Gen", capImageGen, "models_cap_image_gen") { capImageGen = it }
                    CapabilityChip("Video Gen", capVideoGen, "models_cap_video_gen") { capVideoGen = it }
                    CapabilityChip("Thinking", capThinking, "models_cap_thinking") { capThinking = it }
                }

                // Optional pricing for cost estimate
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = inputCostDraft,
                        onValueChange = { inputCostDraft = it },
                        label = { Text("Input $/1K tok") },
                        placeholder = { Text("0.00") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("models_input_cost"),
                    )
                    OutlinedTextField(
                        value = outputCostDraft,
                        onValueChange = { outputCostDraft = it },
                        label = { Text("Output $/1K tok") },
                        placeholder = { Text("0.00") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("models_output_cost"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Set as default model",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextBody,
                    )
                    Switch(
                        checked = setDefaultDraft,
                        onCheckedChange = { setDefaultDraft = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = VoidBlack,
                            checkedTrackColor = palette.accent,
                        ),
                        modifier = Modifier.testTag("models_set_default_switch"),
                    )
                }

                formError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF6B6B),
                    )
                }

                // Test Connection result
                val testState = state.testConnectionState
                AnimatedVisibility(visible = testState.message != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = if (testState.isError) Color(0x33FF5252) else palette.accent.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (testState.isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = palette.accent,
                            )
                        } else {
                            Icon(
                                imageVector = if (testState.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (testState.isError) Color(0xFFFF6B6B) else palette.accent,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Text(
                            text = testState.message.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (testState.isError) Color(0xFFFF9A9A) else Color.White,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            formError = null
                            val draftCfg = ModelProviderConfig(
                                id = editingProviderId ?: "draft_test",
                                name = nameDraft,
                                apiType = apiTypeDraft,
                                baseUrl = baseUrlDraft,
                                modelId = modelIdDraft,
                                capabilities = ModelCapabilities(
                                    tools = capTools,
                                    vision = capVision,
                                    imageGen = capImageGen,
                                    videoGen = capVideoGen,
                                    thinking = capThinking,
                                ),
                            )
                            chatViewModel.testProviderConnection(draftCfg, draftApiKey = apiKeyDraft)
                        },
                        enabled = !testState.isTesting,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("models_test_connection_btn"),
                    ) {
                        Icon(Icons.Rounded.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Test")
                    }

                    Button(
                        onClick = {
                            val inCost = inputCostDraft.toDoubleOrNull() ?: 0.0
                            val outCost = outputCostDraft.toDoubleOrNull() ?: 0.0
                            val result = chatViewModel.saveProvider(
                                existingId = editingProviderId,
                                name = nameDraft,
                                apiType = apiTypeDraft,
                                baseUrl = baseUrlDraft,
                                rawApiKey = apiKeyDraft,
                                modelId = modelIdDraft,
                                capabilities = ModelCapabilities(
                                    tools = capTools,
                                    vision = capVision,
                                    imageGen = capImageGen,
                                    videoGen = capVideoGen,
                                    thinking = capThinking,
                                ),
                                inputCostPer1k = inCost,
                                outputCostPer1k = outCost,
                                setAsDefault = setDefaultDraft,
                            )
                            result.onSuccess {
                                resetForm()
                            }.onFailure { err ->
                                formError = err.message ?: "Could not save provider."
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("models_save_provider_btn"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (editingProviderId == null) "Save Provider" else "Update")
                    }
                }
            }
        }

        // Saved Providers List
        Text(
            text = "Saved Providers (${state.providers.size})",
            style = MaterialTheme.typography.titleSmall,
            color = TextMuted,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        if (state.providers.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CardDark.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "No providers added yet. Add a BYO endpoint above or enable existing VYOM Gemini reuse.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextDim,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            state.providers.forEach { cfg ->
                SavedProviderCard(
                    config = cfg,
                    isTesting = state.testConnectionState.providerId == cfg.id && state.testConnectionState.isTesting,
                    onToggleEnabled = { chatViewModel.toggleProviderEnabled(cfg.id, it) },
                    onSetDefault = { chatViewModel.setDefaultProvider(cfg.id) },
                    onTest = { chatViewModel.testProviderConnection(cfg) },
                    onEdit = {
                        editingProviderId = cfg.id
                        nameDraft = cfg.name
                        apiTypeDraft = if (cfg.apiType == ProviderApiType.VYOM_GEMINI_REUSE) {
                            ProviderApiType.GEMINI
                        } else {
                            cfg.apiType
                        }
                        baseUrlDraft = cfg.baseUrl
                        modelIdDraft = cfg.modelId
                        apiKeyDraft = ""
                        inputCostDraft = if (cfg.inputCostPer1kUsd > 0.0) cfg.inputCostPer1kUsd.toString() else ""
                        outputCostDraft = if (cfg.outputCostPer1kUsd > 0.0) cfg.outputCostPer1kUsd.toString() else ""
                        capTools = cfg.capabilities.tools
                        capVision = cfg.capabilities.vision
                        capImageGen = cfg.capabilities.imageGen
                        capVideoGen = cfg.capabilities.videoGen
                        capThinking = cfg.capabilities.thinking
                        setDefaultDraft = cfg.isDefault
                        formError = null
                    },
                    onDelete = { deleteConfirmTarget = cfg },
                )
            }
        }
        // Dedicated Image & Video Generation Profiles (BYO API)
        MediaProfilesSettingsSection(
            profiles = state.mediaProfiles,
            onSaveProfile = { id, kind, name, format, baseUrl, modelId, key ->
                chatViewModel.saveMediaProfile(id, kind, name, format, baseUrl, modelId, key)
            },
            onToggleEnabled = { id, enabled ->
                chatViewModel.toggleMediaProfileEnabled(id, enabled)
            },
            onDeleteProfile = { id ->
                chatViewModel.deleteMediaProfile(id)
            },
        )

        // Phase 4 & 5: Pluggable Web Search Provider + Auto-Fallback
        WebSearchSettingsCard(
            config = state.webSearchConfig,
            onSave = { provider, endpointUrl, rawKey, enabled ->
                chatViewModel.saveWebSearchConfig(provider, endpointUrl, rawKey, enabled)
            },
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = CardDark.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Auto-Fallback on Error",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                    )
                    Text(
                        text = "Automatically retry once with the next enabled provider if a request fails.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = state.autoFallbackEnabled,
                    onCheckedChange = { chatViewModel.setAutoFallbackEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBlack,
                        checkedTrackColor = palette.accent,
                    ),
                    modifier = Modifier.testTag("models_auto_fallback_switch"),
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    deleteConfirmTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            title = { Text("Delete Provider?") },
            text = { Text("Remove ${target.displayLabel} and its encrypted API key from this device?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        chatViewModel.deleteProvider(target.id)
                        deleteConfirmTarget = null
                    },
                    modifier = Modifier.testTag("models_confirm_delete_btn"),
                ) {
                    Text("Delete", color = Color(0xFFFF6B6B))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun CapabilityChip(
    label: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalOrbPalette.current
    FilterChip(
        selected = checked,
        onClick = { onCheckedChange(!checked) },
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = palette.accent.copy(alpha = 0.22f),
            selectedLabelColor = palette.accent,
        ),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(tag),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedProviderCard(
    config: ModelProviderConfig,
    isTesting: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onSetDefault: () -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = CardDark.copy(alpha = 0.85f),
        border = BorderStroke(
            1.dp,
            if (config.isDefault) palette.accent.copy(alpha = 0.55f) else BorderSubtle,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("models_provider_card_${config.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = config.displayLabel,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                    )
                    Text(
                        text = "${config.apiType.displayName} · ${config.modelId.ifBlank { "Auto from VYOM" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                    if (config.keyPreview.isNotBlank()) {
                        Text(
                            text = "Key: ${config.keyPreview}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = TextDim,
                        )
                    }
                }
                Switch(
                    checked = config.enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBlack,
                        checkedTrackColor = palette.accent,
                    ),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (config.capabilities.tools) MiniCapTag("TOOLS")
                if (config.capabilities.vision) MiniCapTag("VISION")
                if (config.capabilities.imageGen) MiniCapTag("IMAGE GEN")
                if (config.capabilities.videoGen) MiniCapTag("VIDEO GEN")
                if (config.capabilities.thinking) MiniCapTag("THINKING")
                if (config.isDefault) MiniCapTag("DEFAULT", accent = palette.accent)
            }

            HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onSetDefault) {
                    Icon(
                        imageVector = if (config.isDefault) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = "Set default provider",
                        tint = if (config.isDefault) palette.accent else TextMuted,
                    )
                }
                IconButton(onClick = onTest, enabled = !isTesting) {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.NetworkCheck,
                            contentDescription = "Test provider connection",
                            tint = palette.accent,
                        )
                    }
                }
                if (config.apiType != ProviderApiType.VYOM_GEMINI_REUSE) {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit provider",
                            tint = TextBody,
                        )
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete provider",
                        tint = Color(0xFFFF7A7A),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniCapTag(text: String, accent: Color = TextMuted) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            color = accent,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun StatusBannerRow(
    text: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isError) Color(0x33FF5252) else palette.accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, if (isError) Color(0x66FF5252) else palette.accent.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) Color(0xFFFFA0A0) else Color.White,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("OK", color = if (isError) Color(0xFFFFA0A0) else palette.accent)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WebSearchSettingsCard(
    config: com.example.chatspace.search.WebSearchConfig,
    onSave: (SearchProviderType, String, String, Boolean) -> Unit,
) {
    val palette = LocalOrbPalette.current
    var providerDraft by remember(config.provider) { mutableStateOf(config.provider) }
    var endpointDraft by remember(config.endpointUrl) { mutableStateOf(config.endpointUrl) }
    var keyDraft by remember { mutableStateOf("") }
    var enabledDraft by remember(config.enabled) { mutableStateOf(config.enabled) }
    var showKey by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardDark.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, BorderSubtle),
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Web Search Provider",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Text(
                        text = "Pluggable search for tool-capable models. Key encrypted locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextDim,
                    )
                }
                Switch(
                    checked = enabledDraft,
                    onCheckedChange = { enabledDraft = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBlack,
                        checkedTrackColor = palette.accent,
                    ),
                    modifier = Modifier.testTag("search_enabled_switch"),
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SearchProviderType.entries.forEach { p ->
                    FilterChip(
                        selected = providerDraft == p,
                        onClick = { providerDraft = p },
                        label = { Text(p.displayName, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.primary.copy(alpha = 0.25f),
                            selectedLabelColor = palette.accent,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("search_provider_${p.name.lowercase()}"),
                    )
                }
            }

            OutlinedTextField(
                value = endpointDraft,
                onValueChange = { endpointDraft = it },
                label = { Text("Endpoint URL") },
                placeholder = { Text(providerDraft.endpointHint) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                trailingIcon = {
                    if (endpointDraft.isBlank()) {
                        TextButton(
                            onClick = { endpointDraft = providerDraft.endpointHint },
                            modifier = Modifier.testTag("search_fill_url_btn"),
                        ) {
                            Text("Fill URL", fontSize = 11.sp, color = palette.accent)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search_endpoint_input"),
            )

            if (providerDraft.requiresKey) {
                OutlinedTextField(
                    value = keyDraft,
                    onValueChange = { keyDraft = it },
                    label = { Text("Search API Key") },
                    placeholder = {
                        Text(
                            if (config.keyPreview.isNotBlank()) "Saved: ${config.keyPreview} (blank keeps)"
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
                                contentDescription = if (showKey) "Hide search key" else "Show search key",
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_api_key_input"),
                )
            }

            Button(
                onClick = {
                    onSave(providerDraft, endpointDraft, keyDraft, enabledDraft)
                    keyDraft = ""
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primary,
                    contentColor = VoidBlack,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("search_save_btn"),
            ) {
                Text("Save Web Search Settings")
            }
        }
    }
}

