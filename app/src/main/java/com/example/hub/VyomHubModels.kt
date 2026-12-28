package com.example.hub

import org.json.JSONObject

object VyomHubDefaults {
    const val PLACEHOLDER_URL = "https://your-hub.example.com"
    const val BASE_URL = ""
    const val DEVICE_ID = "mobile"
    const val CONTEXT_LIMIT = 20
    const val COMMAND_TIMEOUT_MS = 15_000L
    const val WS_PING_INTERVAL_MS = 25_000L
    const val MAX_RECONNECT_DELAY_MS = 30_000L
    const val NOTIF_CHANNEL_ID = "vyom_hub_remote_commands"
    const val MAX_PENDING_QUEUE_SIZE = 100
    const val PRE_REPLY_CONTEXT_TIMEOUT_MS = 4_500L
}

enum class VyomHubTab {
    CHAT,
    MEMORIES,
    CONTROL,
    SETTINGS,
}

enum class VyomSocketState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    UNAUTHORIZED,
}

enum class VyomHealthErrorKind {
    NONE,
    MISSING_URL,
    UNAUTHORIZED,
    TIMEOUT,
    UNREACHABLE_HOST,
    HTTP_ERROR,
    NETWORK_ERROR,
}

data class VyomHealthStatus(
    val ok: Boolean = false,
    val service: String = "",
    val pcOnline: Boolean = false,
    val mobileOnline: Boolean = false,
    val timestamp: Long = 0L,
    val checkedAtMillis: Long = 0L,
    val error: String? = null,
    val errorKind: VyomHealthErrorKind = VyomHealthErrorKind.NONE,
)

data class VyomDeviceStatus(
    val pcOnline: Boolean = false,
    val mobileOnline: Boolean = false,
    val pcLastSeen: String = "",
    val mobileLastSeen: String = "",
)

data class VyomMemory(
    val id: String,
    val key: String = "",
    val content: String,
    val source: String = "mobile",
    val createdAt: String = "",
    val updatedAt: String = "",
) {
    val deleteIdentifier: String
        get() = id.ifBlank { key }
}

enum class VyomCommandPhase {
    RUNNING,
    SUCCESS,
    OFFLINE,
    TIMEOUT,
    UNAUTHORIZED,
    FAILED,
}

data class VyomCommandExecution(
    val id: String,
    val direction: String, // "outgoing" (mobile -> pc) or "incoming" (pc -> mobile)
    val action: String,
    val paramsSummary: String = "",
    val phase: VyomCommandPhase = VyomCommandPhase.RUNNING,
    val statusCode: Int? = null,
    val resultSummary: String = "",
    val timestamp: Long = System.currentTimeMillis(),
)

data class VyomMessage(
    val id: String,
    val role: String, // "user", "assistant", "system"
    val content: String,
    val device: String = VyomHubDefaults.DEVICE_ID,
    val timestamp: Long = System.currentTimeMillis(),
    val timestampRaw: String = "",
    val commandCard: VyomCommandExecution? = null,
)

sealed interface VyomHttpResult<out T> {
    data class Success<T>(val data: T) : VyomHttpResult<T>
    data class Error(
        val code: Int,
        val message: String,
        val isUnauthorized: Boolean = code == 401,
        val isOffline: Boolean = code == 503,
        val isTimeout: Boolean = code == 504,
    ) : VyomHttpResult<Nothing>
}

data class VyomCommandResponse(
    val ok: Boolean,
    val httpCode: Int,
    val errorCode: String? = null,
    val resultJson: String = "",
    val summary: String = "",
)

data class VyomContextPayload(
    val messages: List<VyomMessage>,
    val memories: List<VyomMemory>,
    val status: VyomDeviceStatus,
)

sealed interface VyomSocketEvent {
    data class StateChanged(val state: VyomSocketState, val detail: String = "") : VyomSocketEvent
    data class PongReceived(val timestampMillis: Long) : VyomSocketEvent
    data class DeviceStatusUpdated(val status: VyomDeviceStatus) : VyomSocketEvent
    data class NewMessageReceived(val message: VyomMessage) : VyomSocketEvent
    data class IncomingCommand(
        val commandId: String,
        val from: String,
        val to: String,
        val action: String,
        val params: JSONObject,
    ) : VyomSocketEvent
}

data class QueuedVyomMessage(
    val id: String,
    val role: String,
    val content: String,
    val device: String = VyomHubDefaults.DEVICE_ID,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
)

data class VyomToastBanner(
    val id: Long,
    val title: String,
    val message: String,
    val isError: Boolean = false,
)

data class VyomHubUiState(
    val activeTab: VyomHubTab = VyomHubTab.CHAT,
    val baseUrl: String = VyomHubDefaults.BASE_URL,
    val hasSecret: Boolean = false,
    val maskedSecretPreview: String = "",
    val isUnauthorized: Boolean = false,
    val authErrorMessage: String = "",
    val health: VyomHealthStatus = VyomHealthStatus(),
    val deviceStatus: VyomDeviceStatus = VyomDeviceStatus(),
    val socketState: VyomSocketState = VyomSocketState.DISCONNECTED,
    val socketDetail: String = "",
    val lastPongMillis: Long = 0L,
    val lastSyncMillis: Long = 0L,
    val isSyncing: Boolean = false,
    val isSendingMessage: Boolean = false,
    val isListeningVoice: Boolean = false,
    val activeAiToolBanner: String = "",
    val messages: List<VyomMessage> = emptyList(),
    val memories: List<VyomMemory> = emptyList(),
    val commandLog: List<VyomCommandExecution> = emptyList(),
    val memoriesLoading: Boolean = false,
    val memoryError: String? = null,
    val chatError: String? = null,
    val statusBanner: String = "",
    val toastBanner: VyomToastBanner? = null,
    val speakRepliesAloud: Boolean = false,
    val vibrateOnIncomingCommand: Boolean = true,
    val testConnectionInProgress: Boolean = false,
    val testConnectionResult: String = "",
    val pendingSyncCount: Int = 0,
    val isFlushingQueue: Boolean = false,
    val lastQueueFlushSummary: String = "",
)
