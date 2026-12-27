package com.example.connectors

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Gemini / ChatGPT-style runtime connector executor:
 * 1) Validates connector enablement & OAuth authorization
 * 2) Obtains short-lived OAuth Bearer token via GoogleWorkspaceOAuthManager
 * 3) Runs the live Google Workspace REST API call (retrying once cleanly on 401)
 * 4) Returns grounded Workspace output so VYOM synthesizes a verified response.
 */
object GoogleConnectorExecutor {

    private const val TAG = "GoogleConnectorExec"

    suspend fun execute(
        context: Context,
        plan: ConnectorPlanRequest,
        connectorItem: GoogleConnectorUiItem,
        prefsStore: ConnectorsPreferenceStore,
    ): ConnectorExecutionOutcome {
        val def = connectorItem.definition
        if (!com.example.firebase.OwnerFeatureAccess.isOwnerCurrentUser()) {
            return ConnectorExecutionOutcome(
                connectorId = def.id,
                operation = plan.operation,
                ok = false,
                isDisabled = true,
                userMessage = "${def.name} connector is coming soon.",
                summary = "${def.name} coming soon",
            )
        }
        if (!connectorItem.enabled) {
            return ConnectorExecutionOutcome(
                connectorId = def.id,
                operation = plan.operation,
                ok = false,
                isDisabled = true,
                userMessage = "${def.name} connector is turned off. Enable it in Connectors to let VYOM access your ${def.name}.",
                summary = "${def.name} disabled",
            )
        }

        val userEmail = runCatching { Firebase.auth.currentUser?.email.orEmpty() }.getOrDefault("")
        if (!connectorItem.oauthAuthorized) {
            return ConnectorExecutionOutcome(
                connectorId = def.id,
                operation = plan.operation,
                ok = false,
                needsConsent = true,
                userMessage = "${def.name} isn't connected with Google yet. Open Connectors and tap Connect on ${def.name} to grant access.",
                summary = "${def.name} needs Google consent",
            )
        }

        return try {
            val token = GoogleWorkspaceOAuthManager.getAccessTokenOrThrowConsent(
                context = context,
                connectorId = def.id,
                accountEmail = userEmail,
            )
            val resultText = try {
                invokeApi(token, plan)
            } catch (httpErr: WorkspaceHttpException) {
                if (httpErr.statusCode == 401) {
                    GoogleWorkspaceOAuthManager.invalidateToken(context, token)
                    val refreshed = GoogleWorkspaceOAuthManager.getAccessTokenOrThrowConsent(
                        context = context,
                        connectorId = def.id,
                        accountEmail = userEmail,
                        forceRefresh = true,
                    )
                    invokeApi(refreshed, plan)
                } else {
                    throw httpErr
                }
            }
            prefsStore.recordUsage(def.id, resultText)
            ConnectorExecutionOutcome(
                connectorId = def.id,
                operation = plan.operation,
                ok = true,
                groundedContext = resultText,
                summary = "${def.name}: ${resultText.lineSequence().firstOrNull().orEmpty().take(90)}",
            )
        } catch (e: AuthorizationNeedsConsentException) {
            prefsStore.setAuthorized(def.id, false)
            ConnectorExecutionOutcome(
                connectorId = def.id,
                operation = plan.operation,
                ok = false,
                needsConsent = true,
                userMessage = "${def.name} requires Google authorization consent. Open Connectors and tap Connect on ${def.name}.",
                summary = "${def.name} needs consent",
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Connector ${def.id} failed: ${e.message}", e)
            ConnectorExecutionOutcome(
                connectorId = def.id,
                operation = plan.operation,
                ok = false,
                userMessage = "${def.name} connector error: ${e.localizedMessage ?: "Unable to reach Google Workspace."}",
                summary = "${def.name} error",
            )
        }
    }

    private suspend fun invokeApi(
        accessToken: String,
        plan: ConnectorPlanRequest,
    ): String {
        return when (plan.connectorId) {
            GoogleConnectorId.GMAIL -> when (plan.operation) {
                ConnectorOperation.SEND -> {
                    val to = plan.recipient.ifBlank { extractEmailAddress(plan.query) }
                    if (to.isBlank()) {
                        throw IllegalArgumentException("Recipient email address was not specified.")
                    }
                    val subj = plan.subject.ifBlank { "Message from VYOM" }
                    val body = plan.body.ifBlank { extractEmailBody(plan.query) }
                    GoogleWorkspaceApiClient.sendGmailMessage(
                        accessToken = accessToken,
                        to = to,
                        subject = subj,
                        body = body,
                    )
                }
                ConnectorOperation.WRITE -> {
                    val to = plan.recipient.ifBlank { extractEmailAddress(plan.query) }
                    val subj = plan.subject.ifBlank { "Draft from VYOM" }
                    val body = plan.body.ifBlank { extractEmailBody(plan.query) }
                    GoogleWorkspaceApiClient.createGmailDraft(
                        accessToken = accessToken,
                        to = to,
                        subject = subj,
                        body = body,
                    )
                }
                else -> GoogleWorkspaceApiClient.searchGmailMessages(accessToken, plan.query)
            }
            GoogleConnectorId.CALENDAR -> {
                if (plan.operation == ConnectorOperation.WRITE) {
                    val lowerQ = plan.query.lowercase(Locale.US)
                    if (lowerQ.contains("cancel") || lowerQ.contains("delete") || lowerQ.contains("remove")) {
                        return GoogleWorkspaceApiClient.cancelOrUpdateCalendarEvent(
                            accessToken = accessToken,
                            query = plan.query,
                            cancel = true,
                        )
                    }
                    if (lowerQ.contains("rename")) {
                        return GoogleWorkspaceApiClient.cancelOrUpdateCalendarEvent(
                            accessToken = accessToken,
                            query = plan.query,
                            cancel = false,
                            newSummary = plan.subject,
                        )
                    }
                    val cal = Calendar.getInstance(TimeZone.getDefault())
                    if (plan.query.contains("tomorrow", ignoreCase = true)) {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                    } else {
                        cal.add(Calendar.HOUR_OF_DAY, 1)
                    }
                    val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
                    val startIso = fmt.format(cal.time)
                    cal.add(Calendar.HOUR_OF_DAY, 1)
                    val endIso = fmt.format(cal.time)
                    val title = plan.subject.ifBlank {
                        plan.query
                            .replace(Regex("""(?i)\b(?:schedule|create|add|book)\s+(?:a|an|my)?\s*(?:calendar\s+)?(?:meeting|event)\b"""), "")
                            .trim()
                            .ifBlank { "VYOM Event" }
                    }
                    GoogleWorkspaceApiClient.createCalendarEvent(
                        accessToken = accessToken,
                        summary = title,
                        startIso = startIso,
                        endIso = endIso,
                        description = plan.query,
                    )
                } else {
                    GoogleWorkspaceApiClient.listUpcomingCalendarEvents(accessToken, plan.query)
                }
            }
            GoogleConnectorId.DRIVE ->
                GoogleWorkspaceApiClient.searchDriveFiles(accessToken, plan.query)
            GoogleConnectorId.DOCS -> {
                if (plan.operation == ConnectorOperation.WRITE) {
                    val createNew = plan.query.contains("create", ignoreCase = true) ||
                        plan.query.contains("new google doc", ignoreCase = true)
                    val content = plan.body.ifBlank { extractEmailBody(plan.query) }
                    GoogleWorkspaceApiClient.createOrAppendGoogleDoc(
                        accessToken = accessToken,
                        titleHint = plan.subject.ifBlank { GoogleWorkspaceApiClient.extractWorkspaceFilenameHint(plan.query) },
                        contentText = content,
                        createNew = createNew,
                    )
                } else {
                    GoogleWorkspaceApiClient.readTopGoogleDoc(accessToken, plan.query)
                }
            }
            GoogleConnectorId.SHEETS -> {
                if (plan.operation == ConnectorOperation.WRITE) {
                    val payload = plan.body.ifBlank { extractEmailBody(plan.query) }
                    val cells = payload.split("|", ",", ";")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .ifEmpty { listOf(payload) }
                    GoogleWorkspaceApiClient.appendGoogleSheetRow(
                        accessToken = accessToken,
                        query = plan.subject.ifBlank { plan.query },
                        cells = cells,
                    )
                } else {
                    GoogleWorkspaceApiClient.readTopGoogleSheet(accessToken, plan.query)
                }
            }
            GoogleConnectorId.SLIDES ->
                GoogleWorkspaceApiClient.readTopGoogleSlides(accessToken, plan.query)
            GoogleConnectorId.FORMS ->
                GoogleWorkspaceApiClient.readTopGoogleForm(accessToken, plan.query)
            GoogleConnectorId.CHAT -> {
                if (plan.operation == ConnectorOperation.SEND || plan.operation == ConnectorOperation.WRITE) {
                    val msg = plan.body.ifBlank { extractEmailBody(plan.query) }
                    GoogleWorkspaceApiClient.postGoogleChatMessage(
                        accessToken = accessToken,
                        spaceHint = plan.query,
                        messageText = msg,
                    )
                } else {
                    GoogleWorkspaceApiClient.listGoogleChatSpaces(accessToken)
                }
            }
            GoogleConnectorId.CONTACTS ->
                GoogleWorkspaceApiClient.searchGoogleContacts(accessToken, plan.query)
        }
    }

    internal fun extractEmailAddress(text: String): String {
        val match = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""").find(text)
        return match?.value.orEmpty()
    }

    internal fun extractEmailBody(text: String): String {
        val split = Regex("""(?i)\b(?:saying|that|body|message|:)\s+(.+)$""").find(text)
        return split?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { text }
    }
}
