package com.example.agent

import android.app.Application
import com.example.connectors.AppConnectorApiClient
import com.example.connectors.AppConnectorId
import com.example.connectors.AppConnectorPlanRequest
import com.example.connectors.AppConnectorRegistry
import com.example.connectors.AppConnectorUiItem
import com.example.connectors.AppConnectorsPreferenceStore
import com.example.connectors.ConnectorOperation
import com.example.connectors.ConnectorsPreferenceStore
import com.example.connectors.GoogleConnectorExecutor
import com.example.connectors.GoogleConnectorId
import com.example.connectors.GoogleConnectorRegistry
import com.example.connectors.GoogleConnectorUiItem
import com.example.connectors.McpClientEngine
import com.example.connectors.McpPreferenceStore
import com.example.voice.QueryRoute
import com.example.voice.VoiceEngineStatus
import com.example.voice.VoiceUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

sealed interface ConnectorResolution {
    data object NotApplicable : ConnectorResolution
    data class RequiresMcpConfirmation(
        val verifyPrompt: String,
    ) : ConnectorResolution
    data class Failed(
        val badge: String,
        val engineLabel: String,
        val message: String,
    ) : ConnectorResolution
    data class DirectReply(
        val badge: String,
        val engineLabel: String,
        val spokenText: String,
    ) : ConnectorResolution
    data class GroundedContext(
        val badge: String,
        val contextNote: String,
    ) : ConnectorResolution
}

/**
 * Single unified executor for Google Workspace, App, and custom MCP connectors across
 * both single-route and multi-step compound browsing plans.
 */
class VyomConnectorDispatcher(
    private val application: Application,
    private val scope: CoroutineScope,
    private val connectorsPrefs: ConnectorsPreferenceStore,
    private val appConnectorsPrefs: AppConnectorsPreferenceStore,
    private val mcpPrefs: McpPreferenceStore,
    private val uiStateProvider: () -> VoiceUiState,
    private val refreshConnectorsState: () -> Unit,
    private val onStatusThinking: (badge: String) -> Unit,
    private val onUpdateTrace: (badge: String, engineLabel: String, summary: String) -> Unit,
    private val onSpeak: (message: String, resumeListening: Boolean) -> Unit,
    private val onSendGroundedAi: (
        transcriptDisplay: String,
        aiPrompt: String,
        badge: String,
        extraContextNote: String,
        routeTierOverride: QueryRoute?,
        thinkingLevel: String,
    ) -> Unit,
) {

    fun checkSingleRouteMcpConfirmation(
        decision: ApiRouteDecision,
        rawUtterance: String,
        skipSendConfirm: Boolean,
    ): String? {
        if (!com.example.firebase.OwnerFeatureAccess.isOwnerCurrentUser()) return null
        if (skipSendConfirm) return null
        val servers = uiStateProvider().connectorsSnapshot.mcpServers
        val mcpMatch = McpPreferenceStore.findMentionedServer(
            query = decision.connectorQuery.ifBlank { rawUtterance },
            servers = servers,
        )
        val targetTool = mcpMatch?.second ?: return null
        if (!targetTool.isLikelyMutating) return null
        return "MCP tool ${targetTool.name} on ${mcpMatch.first.name} can modify external data. Shall I proceed?"
    }

    fun dispatchSingleRouteIfApplicable(
        decision: ApiRouteDecision,
        rawUtterance: String,
        searchPrompt: String,
        effectiveRouting: ApiRoutingResult,
    ): Boolean {
        if (!com.example.firebase.OwnerFeatureAccess.isOwnerCurrentUser()) return false
        val query = decision.connectorQuery.ifBlank { searchPrompt }
        val googleId = GoogleConnectorId.fromWireKey(decision.connectorId)
        val appId = AppConnectorId.fromWireKey(decision.connectorId)
        val servers = uiStateProvider().connectorsSnapshot.mcpServers
        val mcpMatch = McpPreferenceStore.findMentionedServer(query, servers)
        val isMcp = decision.connectorId.equals("MCP", ignoreCase = true) || mcpMatch != null

        if (googleId == null && appId == null && !isMcp) {
            return false
        }

        val initialBadge = when {
            googleId != null -> "CONNECTOR · ${googleId.badgeCode}"
            appId != null -> "CONNECTOR · ${appId.badgeCode}"
            else -> {
                val matchServer = mcpMatch?.first
                    ?: McpPreferenceStore.findMentionedServer(rawUtterance, servers)?.first
                    ?: servers.firstOrNull { it.isActiveForAi }
                matchServer?.let { "MCP · ${it.name.take(12).uppercase(Locale.US)}" } ?: "CONNECTOR · MCP"
            }
        }
        onStatusThinking(initialBadge)

        scope.launch {
            val outcome = resolveSuspend(
                decision = decision,
                rawUtterance = rawUtterance,
                fallbackQuery = searchPrompt,
                allowDirectSendReply = true,
            )
            when (outcome) {
                ConnectorResolution.NotApplicable -> Unit
                is ConnectorResolution.RequiresMcpConfirmation -> Unit
                is ConnectorResolution.Failed -> {
                    onUpdateTrace(outcome.badge, outcome.engineLabel, outcome.message)
                    onSpeak(outcome.message, uiStateProvider().settings.autoListenAfterReply)
                }
                is ConnectorResolution.DirectReply -> {
                    onUpdateTrace(outcome.badge, outcome.engineLabel, outcome.spokenText)
                    onSpeak(outcome.spokenText, uiStateProvider().settings.autoListenAfterReply)
                }
                is ConnectorResolution.GroundedContext -> {
                    val deepOverride = if (effectiveRouting.thinkingDepth == ThinkingDepth.DEEP) {
                        QueryRoute.COMPLEX
                    } else {
                        null
                    }
                    onSendGroundedAi(
                        rawUtterance,
                        searchPrompt,
                        outcome.badge,
                        outcome.contextNote,
                        deepOverride,
                        effectiveRouting.thinkingDepth.thinkingLevelName,
                    )
                }
            }
        }
        return true
    }

    suspend fun resolveSuspend(
        decision: ApiRouteDecision,
        rawUtterance: String,
        fallbackQuery: String,
        allowDirectSendReply: Boolean,
    ): ConnectorResolution {
        val snapshot = uiStateProvider().connectorsSnapshot
        val query = decision.connectorQuery.ifBlank { fallbackQuery }
        val op = ConnectorOperation.fromWireKey(decision.connectorOperation)

        val googleId = GoogleConnectorId.fromWireKey(decision.connectorId)
        if (googleId != null) {
            val badge = "CONNECTOR · ${googleId.badgeCode}"
            val item = snapshot.itemFor(googleId) ?: GoogleConnectorUiItem(
                definition = GoogleConnectorRegistry.definitionFor(googleId),
                enabled = true,
                oauthAuthorized = false,
            )
            val outcome = GoogleConnectorExecutor.execute(
                context = application,
                plan = com.example.connectors.ConnectorPlanRequest(
                    connectorId = googleId,
                    operation = op,
                    query = query,
                ),
                connectorItem = item,
                prefsStore = connectorsPrefs,
            )
            refreshConnectorsState()
            if (!outcome.ok) {
                return ConnectorResolution.Failed(
                    badge = badge,
                    engineLabel = "Connector (${item.definition.name})",
                    message = outcome.userMessage,
                )
            }
            if (allowDirectSendReply && op == ConnectorOperation.SEND) {
                return ConnectorResolution.DirectReply(
                    badge = badge,
                    engineLabel = "Connector (${item.definition.name})",
                    spokenText = outcome.groundedContext,
                )
            }
            return ConnectorResolution.GroundedContext(
                badge = badge,
                contextNote = "Google ${item.definition.name} Connector Live Data:\n${outcome.groundedContext}",
            )
        }

        val appId = AppConnectorId.fromWireKey(decision.connectorId)
        if (appId != null) {
            val badge = "CONNECTOR · ${appId.badgeCode}"
            val item = snapshot.appItemFor(appId) ?: AppConnectorUiItem(
                definition = AppConnectorRegistry.definitionFor(appId),
            )
            val outcome = AppConnectorApiClient.execute(
                context = application,
                plan = AppConnectorPlanRequest(
                    connectorId = appId,
                    operation = op,
                    query = query,
                ),
                item = item,
                store = appConnectorsPrefs,
            )
            refreshConnectorsState()
            if (!outcome.ok) {
                return ConnectorResolution.Failed(
                    badge = badge,
                    engineLabel = "Connector (${item.definition.name})",
                    message = outcome.userMessage,
                )
            }
            return ConnectorResolution.GroundedContext(
                badge = badge,
                contextNote = "${item.definition.name} Connector Live Data:\n${outcome.groundedContext}",
            )
        }

        val servers = snapshot.mcpServers
        val match = McpPreferenceStore.findMentionedServer(query, servers)
            ?: McpPreferenceStore.findMentionedServer(rawUtterance, servers)
            ?: servers.firstOrNull { it.isActiveForAi }?.let { srv ->
                srv to McpPreferenceStore.bestToolInServer(query, srv)
            }
        val isMcp = decision.connectorId.equals("MCP", ignoreCase = true) ||
            McpPreferenceStore.findMentionedServer(query, servers) != null
        if (!isMcp) return ConnectorResolution.NotApplicable

        val server = match?.first
            ?: return ConnectorResolution.Failed(
                badge = "CONNECTOR · MCP",
                engineLabel = "MCP",
                message = "No Custom MCP Plug server is connected yet. Add one under Connectors > MCP Plugs.",
            )
        val badge = "MCP · ${server.name.take(12).uppercase(Locale.US)}"
        if (!server.enabled) {
            return ConnectorResolution.Failed(
                badge = badge,
                engineLabel = "MCP (${server.name})",
                message = "MCP server ${server.name} is paused. Enable it in Connectors first.",
            )
        }
        val tool = match.second
            ?: return ConnectorResolution.Failed(
                badge = badge,
                engineLabel = "MCP (${server.name})",
                message = "MCP server ${server.name} has no discovered tools yet. Tap Retest in Connectors.",
            )

        val token = mcpPrefs.getAuthToken(server.id)
        val mcpRes = McpClientEngine.callTool(
            config = server,
            authToken = token,
            tool = tool,
            userPrompt = query.ifBlank { rawUtterance },
        )
        if (!mcpRes.ok) {
            return ConnectorResolution.Failed(
                badge = badge,
                engineLabel = "MCP (${server.name} · ${tool.name})",
                message = mcpRes.errorMessage ?: "MCP tool ${tool.name} failed.",
            )
        }
        return ConnectorResolution.GroundedContext(
            badge = badge,
            contextNote = "Custom MCP Plug Live Output (${server.name} -> ${tool.name}):\n${mcpRes.outputText}",
        )
    }
}
