package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.connectors.AppConnectMethod
import com.example.connectors.AppConnectorApiClient
import com.example.connectors.AppConnectorId
import com.example.connectors.AppConnectorUiItem
import com.example.connectors.ConnectorCategory
import com.example.connectors.ConnectorsHubSnapshot
import com.example.connectors.GoogleConnectorId
import com.example.connectors.GoogleConnectorUiItem
import com.example.connectors.GoogleWorkspaceOAuthManager
import com.example.connectors.McpServerConfig
import com.example.connectors.OAuthLaunchOutcome
import com.example.firebase.findActivity
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CardDark
import com.example.ui.theme.DestructiveRed
import com.example.ui.theme.LocalOrbPalette
import com.example.ui.theme.MutedDark
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextBody
import com.example.ui.theme.TextMuted
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.launch
import java.util.Locale

private enum class ConnectorsFilterTab(val label: String) {
    ALL("All"),
    APP_CONNECTORS("Spotify & Apps"),
    MCP_PLUGS("MCP Plugs"),
    MAIL_AND_CHAT("Mail & Chat"),
    CALENDAR_AND_PEOPLE("Calendar & Contacts"),
    DRIVE_AND_DOCS("Drive & Docs"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectorsScreenContent(
    snapshot: ConnectorsHubSnapshot,
    onRefresh: () -> Unit,
    onToggleEnabled: (GoogleConnectorId, Boolean) -> Unit,
    onConsentSuccess: (List<GoogleConnectorId>) -> Unit,
    onAuthorizationMessage: (String, String?) -> Unit,
    onRevokeAll: suspend () -> Unit,
    onToggleAppEnabled: (AppConnectorId, Boolean) -> Unit = { _, _ -> },
    onVerifyAndConnectAppToken: suspend (AppConnectorId, String) -> Result<String> = { _, _ ->
        Result.failure(IllegalStateException("Not wired"))
    },
    onStartSpotifyPkce: (String) -> Unit = {},
    onConnectWhatsAppBridge: () -> Unit = {},
    onDisconnectApp: (AppConnectorId) -> Unit = {},
    onAddMcpServer: suspend (name: String, endpointUrl: String, authHeaderName: String, authToken: String) -> Result<McpServerConfig> = { _, _, _, _ ->
        Result.failure(IllegalStateException("Not wired"))
    },
    onTestMcpServer: suspend (String) -> Result<McpServerConfig> = {
        Result.failure(IllegalStateException("Not wired"))
    },
    onToggleMcpEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onRemoveMcpServer: (String) -> Unit = {},
    onTryPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalOrbPalette.current
    var selectedTab by remember { mutableStateOf(ConnectorsFilterTab.ALL) }
    var pendingConnectorIds by remember { mutableStateOf<List<GoogleConnectorId>>(emptyList()) }
    var isWorking by remember { mutableStateOf(false) }
    var showWorkflowGuide by remember { mutableStateOf(true) }
    var activeAppSetupDialog by remember { mutableStateOf<AppConnectorUiItem?>(null) }
    var showAddMcpDialog by remember { mutableStateOf(false) }
    var busyMcpId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        onRefresh()
    }

    val consentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        isWorking = false
        val requested = pendingConnectorIds.ifEmpty { GoogleConnectorId.entries }
        val parsed = GoogleWorkspaceOAuthManager.parseConsentActivityResult(
            context = context,
            data = result.data,
            requestedConnectorIds = requested,
        )
        parsed.onSuccess {
            onConsentSuccess(requested)
            onAuthorizationMessage(
                "Connected ${requested.size} Google Workspace connector(s) via ${snapshot.googleAccountEmail.ifBlank { "Google" }}.",
                null,
            )
        }.onFailure { err ->
            onAuthorizationMessage("", err.message ?: "Google Workspace consent was cancelled.")
        }
    }

    fun launchConsentFor(ids: List<GoogleConnectorId>) {
        val activity = context.findActivity()
        if (activity == null) {
            onAuthorizationMessage("", "Unable to launch Google OAuth without an Activity.")
            return
        }
        pendingConnectorIds = ids
        isWorking = true
        scope.launch {
            when (
                val outcome = GoogleWorkspaceOAuthManager.requestConsentOrToken(
                    activity = activity,
                    connectorIds = ids,
                    accountEmail = snapshot.googleAccountEmail,
                )
            ) {
                is OAuthLaunchOutcome.AlreadyAuthorized -> {
                    isWorking = false
                    onConsentSuccess(ids)
                    onAuthorizationMessage(
                        "Google Workspace authorized (${ids.size} app${if (ids.size == 1) "" else "s"} ready).",
                        null,
                    )
                }
                is OAuthLaunchOutcome.NeedsUserConsent -> {
                    consentLauncher.launch(outcome.intentSenderRequest)
                }
                is OAuthLaunchOutcome.Failed -> {
                    isWorking = false
                    onAuthorizationMessage("", outcome.message)
                }
            }
        }
    }

    val filteredGoogleItems = remember(snapshot.connectors, selectedTab) {
        when (selectedTab) {
            ConnectorsFilterTab.ALL -> snapshot.connectors
            ConnectorsFilterTab.APP_CONNECTORS,
            ConnectorsFilterTab.MCP_PLUGS,
            -> emptyList()
            ConnectorsFilterTab.MAIL_AND_CHAT ->
                snapshot.connectors.filter { it.definition.category == ConnectorCategory.MAIL_AND_CHAT }
            ConnectorsFilterTab.CALENDAR_AND_PEOPLE ->
                snapshot.connectors.filter { it.definition.category == ConnectorCategory.CALENDAR_AND_PEOPLE }
            ConnectorsFilterTab.DRIVE_AND_DOCS ->
                snapshot.connectors.filter { it.definition.category == ConnectorCategory.DRIVE_AND_DOCS }
        }
    }
    val showAppConnectors = selectedTab == ConnectorsFilterTab.ALL || selectedTab == ConnectorsFilterTab.APP_CONNECTORS
    val showMcpPlugs = selectedTab == ConnectorsFilterTab.ALL || selectedTab == ConnectorsFilterTab.MCP_PLUGS

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 1. Account & Workspace Summary Card
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(28.dp),
                        )
                        Column {
                            Text(
                                text = if (snapshot.googleAccountEmail.isNotBlank()) {
                                    snapshot.googleAccountEmail
                                } else {
                                    "Google Account"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.connectors_header_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }
                    Surface(
                        color = palette.container.copy(alpha = 0.7f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                    ) {
                        Text(
                            text = "${snapshot.activeCount}/${snapshot.totalCount} LIVE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = palette.accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { launchConsentFor(GoogleConnectorId.entries) },
                        enabled = !isWorking,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("connectors_connect_all_btn"),
                    ) {
                        if (isWorking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = VoidBlack,
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Extension,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = stringResource(R.string.connectors_connect_all_btn),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    if (snapshot.connectors.any { it.oauthAuthorized }) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    isWorking = true
                                    onRevokeAll()
                                    isWorking = false
                                }
                            },
                            enabled = !isWorking,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("connectors_revoke_all_btn"),
                        ) {
                            Text(
                                text = stringResource(R.string.connectors_revoke_all_btn),
                                color = DestructiveRed,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                if (snapshot.statusMessage.isNotBlank()) {
                    Text(
                        text = snapshot.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = SuccessGreen,
                        modifier = Modifier.testTag("connectors_status_msg"),
                    )
                }
                if (!snapshot.errorMessage.isNullOrBlank()) {
                    Text(
                        text = snapshot.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = DestructiveRed,
                        modifier = Modifier.testTag("connectors_error_msg"),
                    )
                }
            }
        }

        // 2. Gemini / ChatGPT-Style 4-Stage Workflow Explainer Card
        HudGlassCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.connectors_workflow_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                        )
                    }
                    TextButton(
                        onClick = { showWorkflowGuide = !showWorkflowGuide },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = if (showWorkflowGuide) "Hide" else "Show",
                            color = palette.accent,
                        )
                    }
                }

                AnimatedVisibility(visible = showWorkflowGuide) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WorkflowStepRow(
                            step = "1",
                            title = "Intent Detection",
                            desc = "VYOM's Thinking Brain identifies which Google or manual app connector fits your request.",
                        )
                        WorkflowStepRow(
                            step = "2",
                            title = "Manual Connection & Toggle Check",
                            desc = "Verifies you manually connected the app and kept it toggled ON before reading or acting.",
                        )
                        WorkflowStepRow(
                            step = "3",
                            title = "Live Tool Call",
                            desc = "Calls Spotify, Google Workspace, Todoist, GitHub, Notion, or Slack APIs using your verified session.",
                        )
                        WorkflowStepRow(
                            step = "4",
                            title = "Grounded Output + Send Guard",
                            desc = "Gemini summarizes the real result cleanly. Sending Gmail, WhatsApp, or Slack ALWAYS asks \"Can I send?\" first.",
                        )
                    }
                }
            }
        }

        // 3. Category Filter Row
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConnectorsFilterTab.entries.forEach { tab ->
                val selected = selectedTab == tab
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .clickable { selectedTab = tab }
                        .testTag("connector_filter_${tab.name}"),
                ) {
                    Surface(
                        color = if (selected) palette.primary else MutedDark,
                        shape = CircleShape,
                        border = BorderStroke(
                            1.dp,
                            if (selected) palette.primary else BorderSubtle,
                        ),
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) VoidBlack else TextBody,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        // 4. Manual App Connectors (Spotify + Important Daily Apps)
        if (showAppConnectors) {
            HudSectionLabel("Spotify & Daily App Connectors (${snapshot.appConnectors.size} · Manual Connect)")
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                snapshot.appConnectors.forEach { item ->
                    ManualAppConnectorCard(
                        item = item,
                        onToggleEnabled = { enabled -> onToggleAppEnabled(item.definition.id, enabled) },
                        onConnectClick = { activeAppSetupDialog = item },
                        onDisconnectClick = { onDisconnectApp(item.definition.id) },
                        onTryPrompt = { prompt -> onTryPrompt(prompt) },
                    )
                }
            }
        }

        // 5. Google Workspace Connector Cards
        if (filteredGoogleItems.isNotEmpty()) {
            HudSectionLabel("Google Workspace Connectors (${filteredGoogleItems.size})")
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                filteredGoogleItems.forEach { item ->
                    GoogleConnectorCard(
                        item = item,
                        busy = isWorking,
                        onToggleEnabled = { enabled -> onToggleEnabled(item.definition.id, enabled) },
                        onConnectClick = { launchConsentFor(listOf(item.definition.id)) },
                        onTryPrompt = { prompt -> onTryPrompt(prompt) },
                    )
                }
            }
        }

        // 6. Custom MCP Plugs (Live HTTP / SSE JSON-RPC 2.0)
        if (showMcpPlugs) {
            HudSectionLabel("Custom MCP Plugs (${snapshot.mcpServers.size} · HTTP / SSE)")
            HudGlassCard(
                modifier = Modifier.testTag("mcp_hub_card"),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.connectors_mcp_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                )
                                Surface(
                                    color = palette.primary.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                                ) {
                                    Text(
                                        text = "LIVE",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = palette.accent,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.connectors_mcp_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }

                    Button(
                        onClick = { showAddMcpDialog = true },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mcp_add_server_btn"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Add MCP Server",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }

                    if (snapshot.mcpServers.isEmpty()) {
                        Text(
                            text = "No Custom MCP Plugs configured yet. Add any HTTPS or LAN Streamable-HTTP MCP server URL, optionally supply a Bearer token (KeyStore AES-256 encrypted), and VYOM auto-discovers its tools.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )
                    }
                }
            }

            if (snapshot.mcpServers.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    snapshot.mcpServers.forEach { server ->
                        McpServerCard(
                            server = server,
                            busy = busyMcpId == server.id,
                            onToggleEnabled = { enabled -> onToggleMcpEnabled(server.id, enabled) },
                            onRetestClick = {
                                scope.launch {
                                    busyMcpId = server.id
                                    onTestMcpServer(server.id)
                                    busyMcpId = null
                                }
                            },
                            onRemoveClick = { onRemoveMcpServer(server.id) },
                            onTryPrompt = { prompt -> onTryPrompt(prompt) },
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showAddMcpDialog) {
        AddMcpServerDialog(
            onDismiss = { showAddMcpDialog = false },
            onTestAndSave = { name, url, header, token ->
                onAddMcpServer(name, url, header, token)
            },
        )
    }

    val dialogItem = activeAppSetupDialog
    if (dialogItem != null) {
        AppConnectorSetupDialog(
            item = dialogItem,
            onDismiss = { activeAppSetupDialog = null },
            onStartSpotifyPkce = { clientId ->
                activeAppSetupDialog = null
                onStartSpotifyPkce(clientId)
            },
            onVerifyAndSaveToken = { token ->
                onVerifyAndConnectAppToken(dialogItem.definition.id, token)
            },
            onConfirmWhatsAppBridge = {
                activeAppSetupDialog = null
                onConnectWhatsAppBridge()
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun McpServerCard(
    server: McpServerConfig,
    busy: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onRetestClick: () -> Unit,
    onRemoveClick: () -> Unit,
    onTryPrompt: (String) -> Unit,
) {
    val palette = LocalOrbPalette.current
    val statusText = when {
        !server.lastError.isNullOrBlank() -> "ERROR"
        server.isActiveForAi -> "CONNECTED · ${server.tools.size} TOOLS"
        !server.enabled -> "PAUSED"
        else -> "NO TOOLS"
    }
    val statusColor = when {
        !server.lastError.isNullOrBlank() -> DestructiveRed
        server.isActiveForAi -> SuccessGreen
        else -> TextMuted
    }

    HudGlassCard(
        modifier = Modifier.testTag("mcp_server_card_${server.id}"),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        color = if (server.isActiveForAi) palette.primary.copy(alpha = 0.2f) else MutedDark,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (server.isActiveForAi) palette.primary else BorderSubtle,
                        ),
                    ) {
                        Text(
                            text = "MCP",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                            ),
                            color = if (server.isActiveForAi) palette.accent else TextBody,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    Column {
                        Text(
                            text = server.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.8.sp,
                            ),
                            color = statusColor,
                        )
                    }
                }

                Switch(
                    checked = server.enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBlack,
                        checkedTrackColor = palette.primary,
                    ),
                    modifier = Modifier.testTag("mcp_toggle_${server.id}"),
                )
            }

            Text(
                text = server.endpointUrl,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = TextMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (!server.lastError.isNullOrBlank()) {
                Text(
                    text = server.lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = DestructiveRed,
                )
            } else if (server.statusMessage.isNotBlank()) {
                Text(
                    text = server.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.accent,
                )
            }

            if (server.tools.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    server.tools.take(10).forEach { tool ->
                        Surface(
                            color = CardDark.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (tool.isLikelyMutating) DestructiveRed.copy(alpha = 0.45f) else BorderSubtle,
                            ),
                        ) {
                            Text(
                                text = if (tool.isLikelyMutating) "${tool.name} • write" else tool.name,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = if (tool.isLikelyMutating) DestructiveRed else TextBody,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (server.tools.size > 10) {
                        Text(
                            text = "+${server.tools.size - 10} more",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onRetestClick,
                    enabled = !busy,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("mcp_retest_${server.id}"),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = palette.accent,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Retest MCP server",
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Retest", color = palette.accent, style = MaterialTheme.typography.labelMedium)
                }

                val firstTool = server.tools.firstOrNull()
                if (firstTool != null) {
                    OutlinedButton(
                        onClick = { onTryPrompt("@mcp ${server.name} run ${firstTool.name}") },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mcp_try_${server.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Try", color = palette.accent, style = MaterialTheme.typography.labelMedium)
                    }
                }

                OutlinedButton(
                    onClick = onRemoveClick,
                    enabled = !busy,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("mcp_remove_${server.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Remove MCP server",
                        tint = DestructiveRed,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Remove", color = DestructiveRed, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun AddMcpServerDialog(
    onDismiss: () -> Unit,
    onTestAndSave: suspend (name: String, endpointUrl: String, authHeaderName: String, authToken: String) -> Result<McpServerConfig>,
) {
    val palette = LocalOrbPalette.current
    val scope = rememberCoroutineScope()
    var nameDraft by remember { mutableStateOf("") }
    var urlDraft by remember { mutableStateOf("") }
    var headerDraft by remember { mutableStateOf("Authorization") }
    var tokenDraft by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!testing) onDismiss() },
        containerColor = CardDark,
        titleContentColor = Color.White,
        textContentColor = TextBody,
        title = {
            Text(
                text = "Add Custom MCP Plug",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "VYOM calls initialize and tools/list over HTTP/SSE JSON-RPC 2.0. Any auth secret is encrypted via Android KeyStore AES-256.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Server Label (e.g. HomeTools)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_dialog_name_input"),
                )
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    label = { Text("MCP HTTP/SSE Endpoint URL") },
                    placeholder = { Text("https://mcp.example.com/mcp") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_dialog_url_input"),
                )
                OutlinedTextField(
                    value = headerDraft,
                    onValueChange = { headerDraft = it },
                    label = { Text("Auth Header Name (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_dialog_header_input"),
                )
                OutlinedTextField(
                    value = tokenDraft,
                    onValueChange = { tokenDraft = it },
                    label = { Text("Bearer Token / Secret (optional)") },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(
                            onClick = { showToken = !showToken },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(if (showToken) "Hide" else "Show", fontSize = 11.sp, color = palette.accent)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp_dialog_token_input"),
                )
                if (!errMsg.isNullOrBlank()) {
                    Text(
                        text = errMsg.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = DestructiveRed,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    scope.launch {
                        testing = true
                        errMsg = null
                        val res = onTestAndSave(nameDraft, urlDraft, headerDraft, tokenDraft)
                        testing = false
                        res.onSuccess {
                            onDismiss()
                        }.onFailure { err ->
                            errMsg = err.message ?: "MCP connection failed."
                        }
                    }
                },
                enabled = !testing && nameDraft.isNotBlank() && urlDraft.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.primary,
                    contentColor = VoidBlack,
                ),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mcp_dialog_save_btn"),
            ) {
                if (testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = VoidBlack,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text("Test & Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !testing,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Cancel", color = TextMuted)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManualAppConnectorCard(
    item: AppConnectorUiItem,
    onToggleEnabled: (Boolean) -> Unit,
    onConnectClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    onTryPrompt: (String) -> Unit,
) {
    val def = item.definition
    val palette = LocalOrbPalette.current
    val statusText: String
    val statusColor: Color
    when {
        item.isActiveForAi -> {
            statusText = if (item.accountLabel.isNotBlank()) "CONNECTED · ${item.accountLabel}" else "CONNECTED"
            statusColor = SuccessGreen
        }
        item.connected && !item.enabled -> {
            statusText = "CONNECTED · PAUSED"
            statusColor = TextMuted
        }
        else -> {
            statusText = "MANUAL CONNECT REQUIRED"
            statusColor = palette.accent
        }
    }

    HudGlassCard(
        modifier = Modifier.testTag("app_connector_card_${def.id.wireKey}"),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        color = if (item.isActiveForAi) palette.primary.copy(alpha = 0.2f) else MutedDark,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (item.isActiveForAi) palette.primary else BorderSubtle),
                    ) {
                        Text(
                            text = def.id.badgeCode,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                            ),
                            color = if (item.isActiveForAi) palette.accent else TextBody,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    Column {
                        Text(
                            text = def.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.7.sp,
                            ),
                            color = statusColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("app_connector_status_${def.id.wireKey}"),
                        )
                    }
                }

                Switch(
                    checked = item.enabled,
                    enabled = item.connected,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBlack,
                        checkedTrackColor = palette.primary,
                    ),
                    modifier = Modifier.testTag("app_connector_toggle_${def.id.wireKey}"),
                )
            }

            Text(
                text = def.shortDescription,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                def.capabilities.forEach { cap ->
                    Surface(
                        color = CardDark.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                    ) {
                        Text(
                            text = cap,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = TextBody,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (item.lastResultSummary.isNotBlank()) {
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))
                Text(
                    text = "Last activity: ${item.lastResultSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (item.connected) {
                    OutlinedButton(
                        onClick = onDisconnectClick,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, DestructiveRed.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("app_connector_disconnect_${def.id.wireKey}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            tint = DestructiveRed,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Disconnect",
                            color = DestructiveRed,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                } else {
                    Button(
                        onClick = onConnectClick,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("app_connector_connect_${def.id.wireKey}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "CONNECT ${def.name.uppercase(Locale.US)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }

                val sample = def.samplePrompts.firstOrNull()
                if (!sample.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onTryPrompt(sample) },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("app_connector_try_${def.id.wireKey}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.connectors_try_prompt_btn),
                            color = palette.accent,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppConnectorSetupDialog(
    item: AppConnectorUiItem,
    onDismiss: () -> Unit,
    onStartSpotifyPkce: (String) -> Unit,
    onVerifyAndSaveToken: suspend (String) -> Result<String>,
    onConfirmWhatsAppBridge: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalOrbPalette.current
    val def = item.definition

    var tokenDraft by remember { mutableStateOf("") }
    var spotifyClientIdDraft by remember { mutableStateOf("") }
    var verifying by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!verifying) onDismiss() },
        containerColor = CardDark,
        titleContentColor = Color.White,
        textContentColor = TextBody,
        title = {
            Text(
                text = "Connect ${def.name}",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = def.setupInstructions,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )

                when (def.connectMethod) {
                    AppConnectMethod.ANDROID_PERMISSION_BRIDGE -> {
                        val waInstalled = remember { AppConnectorApiClient.isWhatsAppInstalled(context) }
                        Text(
                            text = if (waInstalled) {
                                "WhatsApp detected on device. Confirm below to connect VYOM to your WhatsApp notifications & verified send flow."
                            } else {
                                "WhatsApp app was not detected on this device yet. You can still link Notification Bridge if using WhatsApp on another profile."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextBody,
                        )
                    }

                    AppConnectMethod.SPOTIFY_OAUTH_OR_TOKEN -> {
                        OutlinedTextField(
                            value = spotifyClientIdDraft,
                            onValueChange = { spotifyClientIdDraft = it },
                            label = { Text("Spotify Client ID (OAuth PKCE)") },
                            placeholder = { Text("Paste Spotify Developer Client ID") },
                            singleLine = true,
                            colors = hudTextFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("spotify_client_id_input"),
                        )
                        Button(
                            onClick = {
                                val cid = spotifyClientIdDraft.trim()
                                if (cid.isEmpty()) {
                                    errMsg = "Enter a Spotify Client ID to launch Spotify OAuth login, or paste an OAuth Bearer token below."
                                } else {
                                    onStartSpotifyPkce(cid)
                                }
                            },
                            enabled = !verifying,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.primary,
                                contentColor = VoidBlack,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("spotify_oauth_login_btn"),
                        ) {
                            Text("CONNECT WITH SPOTIFY OAUTH", fontWeight = FontWeight.Bold)
                        }

                        HorizontalDivider(color = BorderSubtle.copy(alpha = 0.5f))

                        OutlinedTextField(
                            value = tokenDraft,
                            onValueChange = { tokenDraft = it },
                            label = { Text("Or Paste Spotify Bearer Token") },
                            placeholder = { Text("BQ...") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            colors = hudTextFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("app_connector_token_input"),
                        )
                    }

                    AppConnectMethod.API_TOKEN -> {
                        OutlinedTextField(
                            value = tokenDraft,
                            onValueChange = { tokenDraft = it },
                            label = { Text(def.tokenHint) },
                            singleLine = true,
                            visualTransformation = if (tokenDraft.length > 4) {
                                PasswordVisualTransformation()
                            } else {
                                VisualTransformation.None
                            },
                            colors = hudTextFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("app_connector_token_input"),
                        )
                    }
                }

                val dialogErrMsg = errMsg
                if (!dialogErrMsg.isNullOrBlank()) {
                    Text(
                        text = dialogErrMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = DestructiveRed,
                        modifier = Modifier.testTag("app_connector_dialog_error"),
                    )
                }
            }
        },
        confirmButton = {
            if (def.connectMethod == AppConnectMethod.ANDROID_PERMISSION_BRIDGE) {
                Button(
                    onClick = onConfirmWhatsAppBridge,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("app_connector_confirm_btn"),
                ) {
                    Text("Connect ${def.name}", fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = {
                        verifying = true
                        errMsg = null
                        scope.launch {
                            val res = onVerifyAndSaveToken(tokenDraft)
                            verifying = false
                            res.onSuccess {
                                onDismiss()
                            }.onFailure { err ->
                                errMsg = err.message ?: "Verification failed."
                            }
                        }
                    },
                    enabled = !verifying && tokenDraft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.primary,
                        contentColor = VoidBlack,
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("app_connector_verify_btn"),
                ) {
                    if (verifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = VoidBlack,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Verify & Connect", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !verifying,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Cancel", color = TextMuted)
            }
        },
    )
}

@Composable
private fun WorkflowStepRow(
    step: String,
    title: String,
    desc: String,
) {
    val palette = LocalOrbPalette.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(palette.primary.copy(alpha = 0.2f))
                .border(1.dp, palette.primary, CircleShape),
        ) {
            Text(
                text = step,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = palette.accent,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = TextBody,
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoogleConnectorCard(
    item: GoogleConnectorUiItem,
    busy: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onConnectClick: () -> Unit,
    onTryPrompt: (String) -> Unit,
) {
    val def = item.definition
    val palette = LocalOrbPalette.current
    val statusText: String
    val statusColor: Color
    when {
        item.isActiveForAi -> {
            statusText = stringResource(R.string.connectors_connected_badge)
            statusColor = SuccessGreen
        }
        !item.enabled -> {
            statusText = stringResource(R.string.connectors_disabled_badge)
            statusColor = TextMuted
        }
        else -> {
            statusText = stringResource(R.string.connectors_needs_consent_badge)
            statusColor = palette.accent
        }
    }

    HudGlassCard(
        modifier = Modifier.testTag("connector_card_${def.id.wireKey}"),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        color = if (item.isActiveForAi) palette.primary.copy(alpha = 0.2f) else MutedDark,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (item.isActiveForAi) palette.primary else BorderSubtle,
                        ),
                    ) {
                        Text(
                            text = def.id.badgeCode,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                            ),
                            color = if (item.isActiveForAi) palette.accent else TextBody,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    Column {
                        Text(
                            text = def.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 0.8.sp,
                            ),
                            color = statusColor,
                            modifier = Modifier.testTag("connector_status_${def.id.wireKey}"),
                        )
                    }
                }

                Switch(
                    checked = item.enabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VoidBlack,
                        checkedTrackColor = palette.primary,
                    ),
                    modifier = Modifier.testTag("connector_toggle_${def.id.wireKey}"),
                )
            }

            Text(
                text = def.shortDescription,
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                def.capabilities.forEach { cap ->
                    Surface(
                        color = CardDark.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                    ) {
                        Text(
                            text = cap,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = TextBody,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            if (item.lastResultSummary.isNotBlank()) {
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.45f))
                Text(
                    text = "Last activity: ${item.lastResultSummary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.accent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.oauthAuthorized) {
                    OutlinedButton(
                        onClick = onConnectClick,
                        enabled = !busy,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("connector_reconnect_${def.id.wireKey}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = SuccessGreen,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Authorized",
                            color = SuccessGreen,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                } else {
                    Button(
                        onClick = onConnectClick,
                        enabled = !busy,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.primary,
                            contentColor = VoidBlack,
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("connector_connect_${def.id.wireKey}"),
                    ) {
                        Text(
                            text = "${stringResource(R.string.connectors_connect_btn)} ${def.name.uppercase(Locale.US)}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }

                val sample = def.samplePrompts.firstOrNull()
                if (!sample.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onTryPrompt(sample) },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("connector_try_${def.id.wireKey}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.connectors_try_prompt_btn),
                            color = palette.accent,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}
