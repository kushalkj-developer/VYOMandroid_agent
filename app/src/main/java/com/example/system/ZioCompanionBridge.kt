package com.example.system

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class CompanionCommandType {
    TRIGGER_VOICE,
    TOGGLE_WHISPER,
    RUN_ROUTINE,
    STOP_LIVE
}

data class CompanionCommandPacket(
    val type: CompanionCommandType,
    val argument: String = ""
)

data class ZioHudSnapshotPacket(
    val statusLabel: String,
    val isListening: Boolean,
    val isWhisperMode: Boolean,
    val shortReply: String,
    val a2uiTitle: String? = null,
    val a2uiBlockCount: Int = 0,
    val activeTimerLabel: String? = null,
    val timestampMillis: Long = System.currentTimeMillis()
) {
    fun toJson(): String = JSONObject().apply {
        put("statusLabel", statusLabel)
        put("isListening", isListening)
        put("isWhisperMode", isWhisperMode)
        put("shortReply", shortReply.take(180))
        if (!a2uiTitle.isNullOrBlank()) put("a2uiTitle", a2uiTitle)
        put("a2uiBlockCount", a2uiBlockCount)
        if (!activeTimerLabel.isNullOrBlank()) put("activeTimerLabel", activeTimerLabel)
        put("timestampMillis", timestampMillis)
    }.toString()

    companion object {
        fun fromJson(raw: String?): ZioHudSnapshotPacket? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                ZioHudSnapshotPacket(
                    statusLabel = obj.optString("statusLabel", "STANDBY"),
                    isListening = obj.optBoolean("isListening", false),
                    isWhisperMode = obj.optBoolean("isWhisperMode", false),
                    shortReply = obj.optString("shortReply", ""),
                    a2uiTitle = obj.optString("a2uiTitle", "").takeIf { it.isNotBlank() },
                    a2uiBlockCount = obj.optInt("a2uiBlockCount", 0),
                    activeTimerLabel = obj.optString("activeTimerLabel", "").takeIf { it.isNotBlank() },
                    timestampMillis = obj.optLong("timestampMillis", 0L)
                )
            }.getOrNull()
        }
    }
}

interface CompanionTransport {
    val name: String
    fun isConnected(): Boolean
    fun sendPacket(json: String): Boolean
}

class LoopbackCompanionTransport(
    override val name: String = "Local XR / Watch Loopback"
) : CompanionTransport {
    var enabled: Boolean = true
    var lastSentPacket: String? = null
        private set

    override fun isConnected(): Boolean = enabled

    override fun sendPacket(json: String): Boolean {
        if (!enabled) return false
        lastSentPacket = json
        return true
    }
}

data class CompanionBridgeState(
    val transportName: String = "Local XR / Watch Loopback",
    val isConnected: Boolean = true,
    val loopbackEnabled: Boolean = true,
    val lastOutboundPacketJson: String = "",
    val lastInboundCommandLabel: String = "None",
    val packetCount: Int = 0
)

object ZioCompanionBridge {

    private val loopbackTransport = LoopbackCompanionTransport()
    private var activeTransport: CompanionTransport = loopbackTransport

    private val _state = MutableStateFlow(CompanionBridgeState())
    val state: StateFlow<CompanionBridgeState> = _state.asStateFlow()

    private var commandHandler: ((CompanionCommandPacket) -> Unit)? = null

    fun setCommandHandler(handler: (CompanionCommandPacket) -> Unit) {
        commandHandler = handler
    }

    fun setLoopbackEnabled(enabled: Boolean) {
        loopbackTransport.enabled = enabled
        _state.value = _state.value.copy(
            loopbackEnabled = enabled,
            isConnected = activeTransport.isConnected()
        )
    }

    fun setCustomTransport(transport: CompanionTransport) {
        activeTransport = transport
        _state.value = _state.value.copy(
            transportName = transport.name,
            isConnected = transport.isConnected()
        )
    }

    fun publishSnapshot(snapshot: ZioHudSnapshotPacket): Boolean {
        val json = snapshot.toJson()
        val sent = activeTransport.sendPacket(json)
        if (sent) {
            _state.value = _state.value.copy(
                transportName = activeTransport.name,
                isConnected = activeTransport.isConnected(),
                lastOutboundPacketJson = json,
                packetCount = _state.value.packetCount + 1
            )
        }
        return sent
    }

    fun dispatchInboundJson(rawJson: String): CompanionCommandPacket? {
        val packet = parseCommandJson(rawJson) ?: return null
        dispatchCommand(packet)
        return packet
    }

    fun simulateInboundCommand(type: CompanionCommandType, argument: String = ""): CompanionCommandPacket {
        val packet = CompanionCommandPacket(type = type, argument = argument)
        dispatchCommand(packet)
        return packet
    }

    private fun dispatchCommand(packet: CompanionCommandPacket) {
        val label = if (packet.argument.isBlank()) {
            packet.type.name
        } else {
            "${packet.type.name}(${packet.argument})"
        }
        _state.value = _state.value.copy(lastInboundCommandLabel = label)
        commandHandler?.invoke(packet)
    }

    fun parseCommandJson(rawJson: String?): CompanionCommandPacket? {
        if (rawJson.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(rawJson)
            val cmdStr = obj.optString("command", "").ifBlank { obj.optString("type", "") }.trim().uppercase()
            val cmd = CompanionCommandType.valueOf(cmdStr)
            val arg = obj.optString("argument", "").trim()
            CompanionCommandPacket(type = cmd, argument = arg)
        }.getOrNull()
    }
}
