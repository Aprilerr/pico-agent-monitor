package com.pico.agentmonitor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * HTTP + SSE client communicating with the LAN host Agent Monitor Bridge.
 */
class LanMonitorClient {
    suspend fun fetchHealth(baseUrl: String, token: String): HostHealth = withContext(Dispatchers.IO) {
        val response = request(
            urlString = "${normalizeBaseUrl(baseUrl)}/api/health",
            method = "GET",
            token = token,
            body = null,
        )
        MonitorJsonParser.parseHealth(response)
    }

    suspend fun fetchSnapshot(baseUrl: String, token: String): MonitorSnapshot = withContext(Dispatchers.IO) {
        val response = request(
            urlString = "${normalizeBaseUrl(baseUrl)}/api/conversations",
            method = "GET",
            token = token,
            body = null,
        )
        MonitorJsonParser.parseSnapshot(response)
    }

    suspend fun acknowledge(baseUrl: String, token: String, key: String): MonitorSnapshot? =
        withContext(Dispatchers.IO) {
            val encodedKey = URLEncoder.encode(key, "UTF-8")
            val response = request(
                urlString = "${normalizeBaseUrl(baseUrl)}/api/conversations/$encodedKey/ack",
                method = "POST",
                token = token,
                body = "{}",
            )
            val root = JSONObject(response)
            root.optJSONObject("snapshot")?.let { MonitorJsonParser.parseSnapshot(it.toString()) }
        }

    suspend fun acknowledgeAll(baseUrl: String, token: String): MonitorSnapshot? =
        withContext(Dispatchers.IO) {
            val response = request(
                urlString = "${normalizeBaseUrl(baseUrl)}/api/conversations/ack-all",
                method = "POST",
                token = token,
                body = "{}",
            )
            val root = JSONObject(response)
            root.optJSONObject("snapshot")?.let { MonitorJsonParser.parseSnapshot(it.toString()) }
        }

    suspend fun triggerDemo(
        baseUrl: String,
        token: String,
        agent: AgentKind,
        targetState: String = "COMPLETED",
    ): MonitorSnapshot? =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put("agent", agent.wireValue)
                put("targetState", targetState)
                put("completeAfterMs", 3000)
            }
            val response = request(
                urlString = "${normalizeBaseUrl(baseUrl)}/api/demo/trigger",
                method = "POST",
                token = token,
                body = payload.toString(),
            )
            val root = JSONObject(response)
            root.optJSONObject("snapshot")?.let { MonitorJsonParser.parseSnapshot(it.toString()) }
        }

    suspend fun streamEvents(
        baseUrl: String,
        token: String,
        onSnapshot: (MonitorSnapshot) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val url = URL("${normalizeBaseUrl(baseUrl)}/api/events")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 4000
            readTimeout = 30_000
            setRequestProperty("Accept", "text/event-stream")
            if (token.isNotBlank()) {
                setRequestProperty("X-Bridge-Token", token)
            }
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("SSE HTTP $code")
            }
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                val dataBuffer = StringBuilder()
                while (currentCoroutineContext().isActive) {
                    val line = reader.readLine() ?: break
                    when {
                        line.startsWith("data:") -> {
                            dataBuffer.append(line.removePrefix("data:").trim())
                        }
                        line.isBlank() && dataBuffer.isNotEmpty() -> {
                            val json = dataBuffer.toString()
                            dataBuffer.setLength(0)
                            runCatching { MonitorJsonParser.parseSnapshot(json) }
                                .onSuccess(onSnapshot)
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun request(
        urlString: String,
        method: String,
        token: String,
        body: String?,
    ): String {
        val url = URL(urlString)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 4000
            readTimeout = 6000
            setRequestProperty("Accept", "application/json")
            if (token.isNotBlank()) {
                setRequestProperty("X-Bridge-Token", token)
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (body != null) {
                conn.outputStream.use { out ->
                    out.write(body.toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code ${text.take(120)}")
            }
            text
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return ""
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
        }
    }
}
