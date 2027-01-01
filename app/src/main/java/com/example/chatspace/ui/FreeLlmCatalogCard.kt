package com.example.chatspace.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.chatspace.ChatSpaceUiState
import com.example.chatspace.ChatSpaceViewModel
import com.example.chatspace.router.CatalogDiscoveryState
import com.example.chatspace.router.KeyUsageMetrics
import com.example.chatspace.router.PoolKeyConfig
import com.example.chatspace.router.ProviderPreset
import com.example.chatspace.router.ProviderTier
import com.example.chatspace.router.RoutingMode
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextDim
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val FreeTierGreen = Color(0xFF4ADE80)
private val PaidTierAmber = Color(0xFFFBBF24)

@Composable
fun ProviderTierBadge(
    tier: ProviderTier,
    modifier: Modifier = Modifier,
) {
    val palette = LocalOrbPalette.current
    val tint = when (tier) {
        ProviderTier.FREE_TIER -> FreeTierGreen
        ProviderTier.KEYLESS_FREE -> palette.accent
        ProviderTier.PAID_BYO -> PaidTierAmber
    }
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = tint.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.42f)),
        modifier = modifier,
    ) {
        Text(
            text = tier.shortBadge,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = tint,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FreeLlmCatalogCard(
    state: ChatSpaceUiState,
    chatViewModel: ChatSpaceViewModel,
) {
    val palette = LocalOrbPalette.current
    val clipboard = LocalClipboardManager.current

    var selectedTier by remember { mutableStateOf(ProviderTier.FREE_TIER) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedPreset by remember { mutableStateOf(ProviderPreset.GROQ) }
    var keyDraft by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }

    // Collapsed Advanced fields (auto-expanded only when required by provider)
    var advancedExpanded by remember { mutableStateOf(false) }
    var labelDraft by remember { mutableStateOf("") }
    var baseUrlDraft by remember { mutableStateOf("") }
    var modelDraft by remember { mutableStateOf("") }

    // Sync feed URL editor
    var showSyncSettings by remember { mutableStateOf(false) }
    var feedUrlDraft by remember(state.catalogFeedUrl) { mutableStateOf(state.catalogFeedUrl) }

    // Auto-expand Advanced if user selects Cloudflare or Custom/Ollama
    LaunchedEffect(selectedPreset) {
        if (selectedPreset.requiresAccountId || selectedPreset.requiresCustomUrl) {
            advancedExpanded = true
        }
        baseUrlDraft = selectedPreset.defaultBaseUrl
        modelDraft = ""
        labelDraft = ""
    }

    // Clear key input on successful save
    LaunchedEffect(state.catalogDiscoveryState) {
        if (state.catalogDiscoveryState is CatalogDiscoveryState.Success) {
            keyDraft = ""
            showKey = false
        }
    }

    val filteredPresets = remember(selectedTier, searchQuery) {
        val q = searchQuery.trim().lowercase()
        val base = if (q.isNotEmpty()) {
            ProviderPreset.entries.filter {
                it.displayName.lowercase().contains(q) ||
                    it.tier.displayTitle.lowercase().contains(q) ||
                    it.defaultModels.any { m -> m.lowercase().contains(q) }
            }
        } else {
            ProviderPreset.byTier(selectedTier)
        }
        base
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CardDark.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("freellm_smart_router_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header + Sync Catalog action
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "FreeLLM Smart Router",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                    )
                    val syncText = if (state.lastCatalogSyncMs > 0L) {
                        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
                        "Last synced ${fmt.format(Date(state.lastCatalogSyncMs))}"
                    } else {
                        "${ProviderPreset.entries.size} built-in providers across 3 tiers"
                    }
                    Text(
                        text = syncText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                OutlinedButton(
                    onClick = { chatViewModel.syncProviderCatalog() },
                    enabled = !state.isCatalogSyncing,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("sync_provider_catalog_btn"),
                ) {
                    if (state.isCatalogSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = palette.accent,
                        )
                    } else {
                        Icon(Icons.Rounded.Sync, contentDescription = "Sync catalog", modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Sync")
                }
            }

            state.catalogSyncMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ChatMinimalColors.PillSurface,
                    border = BorderStroke(1.dp, ChatMinimalColors.Hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { showSyncSettings = !showSyncSettings },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(if (showSyncSettings) "Hide" else "Feed URL", color = palette.accent)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = showSyncSettings) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = feedUrlDraft,
                        onValueChange = { feedUrlDraft = it },
                        label = { Text("HTTPS JSON Catalog Feed URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("catalog_feed_url_input"),
                    )
                    Button(
                        onClick = { chatViewModel.syncProviderCatalog(feedUrlDraft) },
                        enabled = !state.isCatalogSyncing,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("Sync from URL")
                    }
                }
            }

            // 1. Routing Strategy
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RoutingMode.entries.forEach { mode ->
                    val isSel = state.routingMode == mode
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSel) palette.accent.copy(alpha = 0.22f) else ChatMinimalColors.Canvas,
                        border = BorderStroke(1.dp, if (isSel) palette.accent else BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable { chatViewModel.setRoutingMode(mode) }
                            .testTag("settings_routing_mode_${mode.name.lowercase()}"),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                            Text(
                                text = mode.shortBadge,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isSel) palette.accent else Color.White,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = BorderSubtle)

            // 2. 3-Tier Category Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ProviderTier.entries.forEach { tier ->
                    val isSel = selectedTier == tier && searchQuery.isBlank()
                    val count = ProviderPreset.byTier(tier).size
                    val tint = when (tier) {
                        ProviderTier.FREE_TIER -> FreeTierGreen
                        ProviderTier.KEYLESS_FREE -> palette.accent
                        ProviderTier.PAID_BYO -> PaidTierAmber
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSel) tint.copy(alpha = 0.18f) else ChatMinimalColors.Canvas,
                        border = BorderStroke(1.dp, if (isSel) tint else BorderSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clickable {
                                selectedTier = tier
                                searchQuery = ""
                                if (tier != ProviderTier.KEYLESS_FREE) {
                                    selectedPreset = ProviderPreset.byTier(tier).first()
                                }
                                chatViewModel.clearCatalogDiscoveryState()
                            }
                            .testTag("tier_tab_${tier.name.lowercase()}"),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = tier.displayTitle,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (isSel) tint else Color.White,
                                maxLines = 1,
                            )
                            Text(
                                text = "$count APIs",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = TextMuted,
                            )
                        }
                    }
                }
            }

            Text(
                text = if (searchQuery.isNotBlank()) {
                    "Searching all ${ProviderPreset.entries.size} providers…"
                } else {
                    selectedTier.description
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
            )

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search providers or models…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("provider_search_input"),
            )

            // 3. Keyless One-Tap Cards vs. Keyed Paste-Only Flow
            val showKeylessCards = selectedTier == ProviderTier.KEYLESS_FREE && searchQuery.isBlank()
            if (showKeylessCards) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    filteredPresets.forEach { preset ->
                        val existing = state.poolKeys.firstOrNull { it.provider == preset && it.isKeyless }
                        val isBusy = state.catalogDiscoveryState is CatalogDiscoveryState.Fetching &&
                            (state.catalogDiscoveryState as CatalogDiscoveryState.Fetching).providerName == preset.displayName
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = VoidBlack.copy(alpha = 0.6f),
                            border = BorderStroke(
                                1.dp,
                                if (existing?.isEnabled == true) palette.accent.copy(alpha = 0.55f) else BorderSubtle,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = preset.displayName,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = Color.White,
                                        )
                                        ProviderTierBadge(preset.tier)
                                    }
                                    Text(
                                        text = if (existing != null) {
                                            "Model: ${existing.modelId} · ${existing.effectiveModels.size} available"
                                        } else {
                                            "${preset.defaultModels.firstOrNull().orEmpty()} · ${preset.defaultRpm} RPM"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                if (existing != null) {
                                    Switch(
                                        checked = existing.isEnabled,
                                        onCheckedChange = { chatViewModel.togglePoolKey(existing.id, it) },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = VoidBlack,
                                            checkedTrackColor = palette.accent,
                                        ),
                                        modifier = Modifier.testTag("keyless_toggle_${preset.name.lowercase()}"),
                                    )
                                } else {
                                    Button(
                                        onClick = { chatViewModel.enableKeylessProvider(preset) },
                                        enabled = !isBusy,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = palette.accent,
                                            contentColor = VoidBlack,
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("enable_keyless_${preset.name.lowercase()}"),
                                    ) {
                                        if (isBusy) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = VoidBlack)
                                        } else {
                                            Text("Enable", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Provider Preset Chips
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    filteredPresets.forEach { preset ->
                        val isSel = selectedPreset == preset && !preset.isKeyless
                        FilterChip(
                            selected = isSel,
                            onClick = {
                                if (preset.isKeyless) {
                                    chatViewModel.enableKeylessProvider(preset)
                                } else {
                                    selectedPreset = preset
                                    chatViewModel.clearCatalogDiscoveryState()
                                }
                            },
                            label = {
                                Text(
                                    text = if (preset.isKeyless) "${preset.displayName} (No Key)" else preset.displayName,
                                    maxLines = 1,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = palette.primary.copy(alpha = 0.35f),
                                selectedLabelColor = palette.accent,
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("preset_${preset.name.lowercase()}"),
                        )
                    }
                }

                // Paste-Only Box for selected keyed provider
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VoidBlack.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = selectedPreset.displayName,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                )
                                ProviderTierBadge(selectedPreset.tier)
                            }
                            Text(
                                text = "${selectedPreset.defaultRpm} RPM",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accent,
                            )
                        }

                        // Paste-only key field + one-tap clipboard paste & auto-activate
                        OutlinedTextField(
                            value = keyDraft,
                            onValueChange = {
                                keyDraft = it
                                if (state.catalogDiscoveryState is CatalogDiscoveryState.Error) {
                                    chatViewModel.clearCatalogDiscoveryState()
                                }
                            },
                            label = { Text("Paste API Key") },
                            placeholder = { Text(selectedPreset.keyHint) },
                            singleLine = true,
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, tint = palette.accent) },
                            trailingIcon = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                                            if (clip.isNotEmpty()) {
                                                keyDraft = clip
                                                chatViewModel.pasteAndActivatePoolKey(
                                                    provider = selectedPreset,
                                                    rawApiKey = clip,
                                                    customBaseUrl = baseUrlDraft.takeIf { it.isNotBlank() && it != selectedPreset.defaultBaseUrl },
                                                    customModelId = modelDraft.takeIf { it.isNotBlank() },
                                                    customLabel = labelDraft.takeIf { it.isNotBlank() },
                                                )
                                            }
                                        },
                                        modifier = Modifier.testTag("paste_and_activate_btn"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentPaste,
                                            contentDescription = "Paste and auto-fetch models",
                                            tint = palette.accent,
                                        )
                                    }
                                    IconButton(onClick = { showKey = !showKey }) {
                                        Icon(
                                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showKey) "Hide key" else "Show key",
                                        )
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pool_api_key_input"),
                        )

                        // Inline live discovery status
                        DiscoveryStatusBanner(state.catalogDiscoveryState)

                        // Primary Verify & Add button
                        val isFetching = state.catalogDiscoveryState is CatalogDiscoveryState.Fetching
                        Button(
                            onClick = {
                                chatViewModel.pasteAndActivatePoolKey(
                                    provider = selectedPreset,
                                    rawApiKey = keyDraft,
                                    customBaseUrl = baseUrlDraft.takeIf { it.isNotBlank() },
                                    customModelId = modelDraft.takeIf { it.isNotBlank() },
                                    customLabel = labelDraft.takeIf { it.isNotBlank() },
                                )
                            },
                            enabled = !isFetching,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = VoidBlack,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("add_key_to_pool_button"),
                        ) {
                            if (isFetching) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = VoidBlack,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Fetching live models…", fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Verify & Auto-Add Key", fontWeight = FontWeight.Bold)
                            }
                        }

                        // Collapsed Advanced section
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { advancedExpanded = !advancedExpanded }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Advanced (Base URL, Model ID, Label)",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextMuted,
                            )
                            Icon(
                                imageVector = if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (advancedExpanded) "Collapse advanced" else "Expand advanced",
                                tint = TextMuted,
                            )
                        }

                        AnimatedVisibility(visible = advancedExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = baseUrlDraft,
                                    onValueChange = { baseUrlDraft = it },
                                    label = {
                                        Text(
                                            if (selectedPreset.requiresAccountId) {
                                                "Base URL (replace {ACCOUNT_ID})"
                                            } else {
                                                "Base URL (auto-filled)"
                                            },
                                        )
                                    },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("pool_base_url_input"),
                                )
                                OutlinedTextField(
                                    value = modelDraft,
                                    onValueChange = { modelDraft = it },
                                    label = { Text("Override Model ID (optional)") },
                                    placeholder = { Text(selectedPreset.defaultModels.firstOrNull().orEmpty()) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("pool_model_id_input"),
                                )
                                OutlinedTextField(
                                    value = labelDraft,
                                    onValueChange = { labelDraft = it },
                                    label = { Text("Nickname (optional)") },
                                    placeholder = { Text("${selectedPreset.displayName} Key") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth().testTag("pool_key_label_input"),
                                )
                                if (selectedPreset.defaultModels.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        selectedPreset.defaultModels.forEach { m ->
                                            val isM = modelDraft == m
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (isM) palette.accent.copy(alpha = 0.25f) else CardDark,
                                                border = BorderStroke(1.dp, if (isM) palette.accent else BorderSubtle),
                                                modifier = Modifier
                                                    .heightIn(min = 48.dp)
                                                    .clickable { modelDraft = m },
                                            ) {
                                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                                    Text(
                                                        text = m,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (isM) palette.accent else Color.White,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Configured Active Pool List
            HorizontalDivider(color = BorderSubtle)
            Text(
                text = "Active Pool (${state.poolKeys.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )

            if (state.poolKeys.isEmpty()) {
                Text(
                    text = "No keys active yet. Tap Enable in Fully Free or paste an API key in Free Tier above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.poolKeys.forEach { key ->
                        PoolKeyRowCard(
                            keyConfig = key,
                            metrics = state.poolMetrics[key.id] ?: KeyUsageMetrics(key.id),
                            isPinned = key.id == state.pinnedKeyId,
                            onToggle = { chatViewModel.togglePoolKey(key.id, it) },
                            onSelectModel = { modelId -> chatViewModel.updatePoolKeyModel(key.id, modelId) },
                            onResetCooldown = { chatViewModel.clearPoolKeyCooldown(key.id) },
                            onDelete = { chatViewModel.deletePoolKey(key.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveryStatusBanner(state: CatalogDiscoveryState) {
    val palette = LocalOrbPalette.current
    when (state) {
        CatalogDiscoveryState.Idle -> Unit
        is CatalogDiscoveryState.Fetching -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 2.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = palette.accent)
                Text(
                    text = "Checking ${state.providerName} and loading live models…",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.accent,
                )
            }
        }
        is CatalogDiscoveryState.Success -> {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = FreeTierGreen.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, FreeTierGreen.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = FreeTierGreen, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (state.usedFallback) {
                            "${state.providerName} saved · Preset default: ${state.activeModel}"
                        } else {
                            "${state.providerName} active · ${state.modelCount} live models (${state.activeModel})"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = FreeTierGreen,
                    )
                }
            }
        }
        is CatalogDiscoveryState.Error -> {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0x28FF6B6B),
                border = BorderStroke(1.dp, Color(0x80FF6B6B)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(16.dp))
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFF8A8A),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PoolKeyRowCard(
    keyConfig: PoolKeyConfig,
    metrics: KeyUsageMetrics,
    isPinned: Boolean,
    onToggle: (Boolean) -> Unit,
    onSelectModel: (String) -> Unit,
    onResetCooldown: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = LocalOrbPalette.current
    var showModels by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = VoidBlack.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, if (keyConfig.isInCooldown) Color(0xFFFFB74D) else BorderSubtle),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = keyConfig.displayTitle,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        ProviderTierBadge(keyConfig.tier)
                        if (isPinned) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = palette.accent.copy(alpha = 0.2f),
                            ) {
                                Text(
                                    text = "PIN",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                    color = palette.accent,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = "${keyConfig.modelId} · ${keyConfig.keyMaskedPreview}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(
                    checked = keyConfig.isEnabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBlack,
                        checkedTrackColor = palette.accent,
                    ),
                )
            }

            // Metrics & status pills
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (keyConfig.isInCooldown) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0x33FFB74D),
                        modifier = Modifier
                            .heightIn(min = 32.dp)
                            .clickable(onClick = onResetCooldown),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color(0xFFFFB74D), modifier = Modifier.size(12.dp))
                            Text(
                                text = "Cooldown ${keyConfig.cooldownRemainingSeconds}s · Tap to reset",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = Color(0xFFFFB74D),
                            )
                        }
                    }
                } else {
                    Surface(shape = RoundedCornerShape(8.dp), color = Color(0x224CAF50)) {
                        Text(
                            text = "Active",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = FreeTierGreen,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }
                Surface(shape = RoundedCornerShape(8.dp), color = CardDark) {
                    Text(
                        text = "RPM ${metrics.requestsMinute}/${keyConfig.rpmLimit}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextBody,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
                Surface(shape = RoundedCornerShape(8.dp), color = CardDark) {
                    Text(
                        text = "Today ${metrics.requestsToday}/${keyConfig.rpdLimit}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = TextBody,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    )
                }
                val totalTokens = metrics.totalInputTokens + metrics.totalOutputTokens
                if (totalTokens > 0) {
                    Surface(shape = RoundedCornerShape(8.dp), color = CardDark) {
                        Text(
                            text = "$totalTokens tok",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = TextMuted,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }
                if (keyConfig.effectiveModels.size > 1) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = palette.accent.copy(alpha = 0.14f),
                        modifier = Modifier.clickable { showModels = !showModels },
                    ) {
                        Text(
                            text = "${keyConfig.effectiveModels.size} models ${if (showModels) "▲" else "▼"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = palette.accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            AnimatedVisibility(visible = showModels) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    keyConfig.effectiveModels.take(18).forEach { m ->
                        val isActive = m == keyConfig.modelId
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isActive) palette.accent.copy(alpha = 0.22f) else CardDark,
                            border = BorderStroke(1.dp, if (isActive) palette.accent else BorderSubtle),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable {
                                    onSelectModel(m)
                                    showModels = false
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                Text(
                                    text = m,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isActive) palette.accent else Color.White,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete key",
                        tint = Color(0xFFFF6B6B),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}
