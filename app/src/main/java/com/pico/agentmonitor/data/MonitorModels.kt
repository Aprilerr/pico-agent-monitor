package com.pico.agentmonitor.data

import org.json.JSONArray
import org.json.JSONObject

enum class AgentKind(val wireValue: String, val displayName: String) {
    ANTIGRAVITY("antigravity", "Antigravity"),
    DSH("dsh", "dsh"),
    UNKNOWN("unknown", "Agent");

    companion object {
        fun fromWire(value: String?): AgentKind = when (value?.lowercase()) {
            "antigravity" -> ANTIGRAVITY
            "dsh", "deepseek-harness" -> DSH
            else -> UNKNOWN
        }
    }
}

enum class MonitorStatus(val wireValue: String, val displayLabel: String) {
    RUNNING("RUNNING", "正在执行"),
    NEEDS_INPUT("NEEDS_INPUT", "等待回答"),
    COMPLETED_UNREAD("COMPLETED_UNREAD", "已完成 · 未查看");

    companion object {
        fun fromWire(value: String?): MonitorStatus = when (value?.uppercase()) {
            "RUNNING" -> RUNNING
            "NEEDS_INPUT" -> NEEDS_INPUT
            else -> COMPLETED_UNREAD
        }
    }
}

data class MonitoredConversation(
    val key: String,
    val agent: AgentKind,
    val conversationId: String,
    val title: String,
    val summary: String,
    val lastUserPrompt: String,
    val hostName: String,
    val hostAddress: String,
    val workspace: String,
    val model: String,
    val turnCount: Int,
    val status: MonitorStatus,
    val completionToken: String,
    val updatedAtMs: Long,
    val startedAtMs: Long?,
    val source: String,
    val endpointBaseUrl: String = "",
) {
    val compositeKey: String
        get() = if (endpointBaseUrl.isNotBlank()) "$endpointBaseUrl|$key" else key

    fun hostDisplay(): String = when {
        hostName.isNotBlank() && hostAddress.isNotBlank() -> "$hostName ($hostAddress)"
        hostName.isNotBlank() -> hostName
        hostAddress.isNotBlank() -> hostAddress
        endpointBaseUrl.isNotBlank() -> endpointBaseUrl.removePrefix("http://").removePrefix("https://")
        else -> "局域网宿主机"
    }
}

data class HostEndpointConfig(
    val baseUrl: String,
    val token: String = "",
)

data class HostRuntimeStatus(
    val config: HostEndpointConfig,
    val connectionState: ConnectionState = ConnectionState.IDLE,
    val health: HostHealth? = null,
    val errorMessage: String? = null,
) {
    val displayLabel: String
        get() = health?.hostname?.takeIf { it.isNotBlank() }
            ?: config.baseUrl.removePrefix("http://").removePrefix("https://")
}

data class MonitorSummary(
    val runningCount: Int = 0,
    val needsInputCount: Int = 0,
    val unreadCompletedCount: Int = 0,
    val totalMonitored: Int = 0,
)

data class MonitorSnapshot(
    val generatedAtMs: Long = 0L,
    val hostName: String = "",
    val hostAddress: String = "",
    val summary: MonitorSummary = MonitorSummary(),
    val items: List<MonitoredConversation> = emptyList(),
)

data class DiscoveredHost(
    val hostname: String,
    val baseUrl: String,
    val tokenRequired: Boolean,
    val runningCount: Int,
    val unreadCompletedCount: Int,
    val lastSeenAtMs: Long,
)

data class HostHealth(
    val ok: Boolean,
    val hostname: String,
    val port: Int,
    val tokenRequired: Boolean,
    val adapterSummary: String,
)

enum class ConnectionState {
    IDLE,
    CONNECTING,
    CONNECTED,
    ERROR,
}

object MonitorJsonParser {
    fun parseSnapshot(rawJson: String): MonitorSnapshot {
        val root = JSONObject(rawJson)
        val rootHostName = root.optString("hostName", "")
        val rootHostAddress = root.optString("hostAddress", "")
        val summaryObj = root.optJSONObject("summary")
        val summary = MonitorSummary(
            runningCount = summaryObj?.optInt("runningCount", 0) ?: 0,
            needsInputCount = summaryObj?.optInt("needsInputCount", 0) ?: 0,
            unreadCompletedCount = summaryObj?.optInt("unreadCompletedCount", 0) ?: 0,
            totalMonitored = summaryObj?.optInt("totalMonitored", 0) ?: 0,
        )

        val itemsArray = root.optJSONArray("items") ?: JSONArray()
        val items = buildList(itemsArray.length()) {
            for (i in 0 until itemsArray.length()) {
                val obj = itemsArray.optJSONObject(i) ?: continue
                val title = obj.optString("title", "未命名对话")
                val summaryText = obj.optString("summary", "")
                val lastPrompt = obj.optString("lastUserPrompt", "").ifBlank { summaryText.ifBlank { title } }
                add(
                    MonitoredConversation(
                        key = obj.optString("key"),
                        agent = AgentKind.fromWire(obj.optString("agent")),
                        conversationId = obj.optString("conversationId"),
                        title = title,
                        summary = summaryText,
                        lastUserPrompt = lastPrompt,
                        hostName = obj.optString("hostName", rootHostName),
                        hostAddress = obj.optString("hostAddress", rootHostAddress),
                        workspace = obj.optString("workspace", ""),
                        model = obj.optString("model", ""),
                        turnCount = obj.optInt("turnCount", 0),
                        status = MonitorStatus.fromWire(obj.optString("status")),
                        completionToken = obj.optString("completionToken", ""),
                        updatedAtMs = obj.optLong("updatedAtMs", 0L),
                        startedAtMs = if (obj.isNull("startedAtMs")) null else obj.optLong("startedAtMs"),
                        source = obj.optString("source", ""),
                    )
                )
            }
        }

        return MonitorSnapshot(
            generatedAtMs = root.optLong("generatedAtMs", System.currentTimeMillis()),
            hostName = rootHostName,
            hostAddress = rootHostAddress,
            summary = summary,
            items = items,
        )
    }

    fun parseHealth(rawJson: String): HostHealth {
        val root = JSONObject(rawJson)
        val adapters = root.optJSONArray("adapters") ?: JSONArray()
        val parts = mutableListOf<String>()
        for (i in 0 until adapters.length()) {
            val adapter = adapters.optJSONObject(i) ?: continue
            val name = adapter.optString("agent", "agent")
            val mode = adapter.optString("mode", "")
            val healthy = adapter.optBoolean("healthy", false)
            parts += if (healthy) "$name($mode)" else "$name(异常)"
        }
        return HostHealth(
            ok = root.optBoolean("ok", false),
            hostname = root.optString("hostname", "LAN Host"),
            port = root.optInt("port", 7890),
            tokenRequired = root.optBoolean("tokenRequired", false),
            adapterSummary = parts.joinToString(" · "),
        )
    }

    fun parseDiscoveryBeacon(
        rawJson: String,
        senderIp: String,
        nowMs: Long = System.currentTimeMillis(),
    ): DiscoveredHost? {
        val root = JSONObject(rawJson)
        if (root.optString("service") != "pico-agent-monitor") return null
        val port = root.optInt("port", 7890)
        val hostname = root.optString("hostname", senderIp)
        val addresses = root.optJSONArray("addresses")
        val chosenIp = if (senderIp.isNotBlank() && senderIp != "0.0.0.0") {
            senderIp
        } else if (addresses != null && addresses.length() > 0) {
            addresses.optString(0, senderIp)
        } else {
            senderIp
        }
        if (chosenIp.isBlank()) return null

        return DiscoveredHost(
            hostname = hostname,
            baseUrl = "http://$chosenIp:$port",
            tokenRequired = root.optBoolean("tokenRequired", false),
            runningCount = root.optInt("runningCount", 0),
            unreadCompletedCount = root.optInt("unreadCompletedCount", 0),
            lastSeenAtMs = nowMs,
        )
    }
}
