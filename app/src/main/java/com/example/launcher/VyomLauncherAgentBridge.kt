package com.example.launcher

import android.content.Context
import com.example.hub.VyomCommandRegistry
import com.example.hub.VyomCommandResponse
import com.example.hub.VyomHubClient
import com.example.hub.VyomSecretStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Lightweight launcher & Private Space bridge to PC VYOM (`vyom-hub`).
 * Reads the user's encrypted `VyomSecretStore` configuration and dispatches
 * direct PC actions, clipboard handoffs, app launches, notes, or full PC Agent tasks.
 */
object VyomLauncherAgentBridge {

    private val bridgeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isPcHubConfigured(context: Context): Boolean {
        val store = VyomSecretStore(context)
        return store.loadBaseUrl().isNotBlank() && store.hasSecret()
    }

    suspend fun sendClipboardToPc(context: Context, text: String, title: String = "From Mobile VYOM"): VyomCommandResponse {
        val clean = text.trim()
        if (clean.isEmpty()) {
            return VyomCommandResponse(ok = false, httpCode = 400, summary = "Nothing to send to PC.")
        }
        val params = JSONObject().apply {
            put("text", clean)
            put("title", title)
        }
        return sendRawPcCommand(context, "copy_clipboard", params)
    }

    suspend fun openAppOnPc(context: Context, appLabel: String): VyomCommandResponse {
        val clean = appLabel.trim()
        val params = JSONObject().put("name", clean)
        return sendRawPcCommand(context, "open_app", params)
    }

    suspend fun openUrlOnPc(context: Context, url: String): VyomCommandResponse {
        val params = JSONObject().put("url", url.trim())
        return sendRawPcCommand(context, "open_url", params)
    }

    suspend fun runPcQueryOrAgent(context: Context, rawQuery: String): VyomCommandResponse {
        val clean = rawQuery.trim()
        val direct = VyomCommandRegistry.parseDirectPcAction(clean, assumePcTarget = true)
        return if (direct != null) {
            sendRawPcCommand(context, direct.action, direct.params)
        } else {
            val isAgentTask = clean.startsWith("agent ", ignoreCase = true) ||
                clean.contains("workflow", ignoreCase = true) ||
                clean.contains("automate", ignoreCase = true) ||
                clean.contains(" and ", ignoreCase = true)
            val action = if (isAgentTask) "agent_task" else "ask_vyom"
            sendRawPcCommand(context, action, JSONObject().put("prompt", clean))
        }
    }

    suspend fun sendRawPcCommand(
        context: Context,
        action: String,
        params: JSONObject = JSONObject(),
    ): VyomCommandResponse = withContext(Dispatchers.IO) {
        val store = VyomSecretStore(context)
        val baseUrl = store.loadBaseUrl()
        val secret = store.loadSecret()
        if (baseUrl.isBlank() || secret.isNullOrBlank()) {
            return@withContext VyomCommandResponse(
                ok = false,
                httpCode = 401,
                errorCode = "not_configured",
                summary = "Connect PC Hub in VYOM Settings -> VYOM Cloud Hub first.",
            )
        }
        val client = VyomHubClient(
            scope = bridgeScope,
            baseUrlProvider = { baseUrl },
            secretProvider = { secret },
        )
        client.sendPcCommand(action, params)
    }
}
