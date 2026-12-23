package com.pico.agentmonitor.data

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

class MonitorController(
    context: Context,
    private val scope: CoroutineScope,
    private val client: LanMonitorClient = LanMonitorClient(),
    private val discovery: LanDiscoveryListener = LanDiscoveryListener(),
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val defaultBaseUrl = detectDefaultBaseUrl()

    var hostStatuses by mutableStateOf<List<HostRuntimeStatus>>(emptyList())
        private set

    var snapshot by mutableStateOf(MonitorSnapshot())
        private set
    var discoveredHosts by mutableStateOf<List<DiscoveredHost>>(emptyList())
        private set

    var showSettings by mutableStateOf(false)
    var hoveredKey by mutableStateOf<String?>(null)
    var pinnedKey by mutableStateOf<String?>(null)
    var dismissingKeys by mutableStateOf<Set<String>>(emptySet())
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    // "light" | "dark"
    var themePreference by mutableStateOf(prefs.getString(KEY_THEME_PREF, "dark") ?: "dark")
        private set

    var christmasEnabled by mutableStateOf(prefs.getBoolean(KEY_CHRISTMAS_ENABLED, true))
        private set

    private val hostJobs = mutableMapOf<String, Job>()
    private val hostSnapshots = mutableMapOf<String, List<MonitoredConversation>>()
    private var discoveryJob: Job? = null

    val hasAnyConnectedHost: Boolean
        get() = hostStatuses.any { it.connectionState == ConnectionState.CONNECTED }

    val primaryHostName: String?
        get() = when {
            hostStatuses.count { it.connectionState == ConnectionState.CONNECTED } > 1 ->
                "${hostStatuses.count { it.connectionState == ConnectionState.CONNECTED }} 台电脑"
            else -> hostStatuses.firstOrNull { it.connectionState == ConnectionState.CONNECTED }?.displayLabel
        }

    val overallConnectionState: ConnectionState
        get() = when {
            hostStatuses.any { it.connectionState == ConnectionState.CONNECTED } -> ConnectionState.CONNECTED
            hostStatuses.any { it.connectionState == ConnectionState.CONNECTING } -> ConnectionState.CONNECTING
            hostStatuses.any { it.connectionState == ConnectionState.ERROR } -> ConnectionState.ERROR
            else -> ConnectionState.IDLE
        }

    fun setThemeMode(mode: String) {
        themePreference = mode
        prefs.edit().putString(KEY_THEME_PREF, mode).apply()
    }

    fun toggleChristmasMode() {
        christmasEnabled = !christmasEnabled
        prefs.edit().putBoolean(KEY_CHRISTMAS_ENABLED, christmasEnabled).apply()
    }

    fun start() {
        startDiscovery()
        val saved = loadSavedEndpoints()
        val initial = if (saved.isNotEmpty()) saved else listOf(HostEndpointConfig(defaultBaseUrl, ""))
        initial.forEach { addOrUpdateHost(it.baseUrl, it.token, persist = false) }
    }

    fun stop() {
        hostJobs.values.forEach { it.cancel() }
        hostJobs.clear()
        discoveryJob?.cancel()
    }

    fun activeInspectionItem(): MonitoredConversation? {
        val targetKey = hoveredKey ?: pinnedKey ?: return null
        return snapshot.items.firstOrNull { it.compositeKey == targetKey }
    }

    fun onLogoHoverChanged(compositeKey: String, hovered: Boolean) {
        if (hovered) {
            showSettings = false
            hoveredKey = compositeKey
        } else if (hoveredKey == compositeKey) {
            hoveredKey = null
        }
    }

    fun onLogoClick(item: MonitoredConversation) {
        showSettings = false
        val cKey = item.compositeKey
        if (pinnedKey == cKey && item.status != MonitorStatus.RUNNING) {
            acknowledgeConversation(item)
            return
        }
        pinnedKey = if (pinnedKey == cKey) null else cKey
    }

    fun addOrUpdateHost(rawUrl: String, rawToken: String, persist: Boolean = true) {
        val normalized = LanMonitorClient.normalizeBaseUrl(rawUrl)
        if (normalized.isBlank()) {
            errorMessage = "请输入局域网宿主机地址，例如 http://192.168.1.30:7890"
            return
        }

        val config = HostEndpointConfig(baseUrl = normalized, token = rawToken.trim())
        errorMessage = null

        val existingIndex = hostStatuses.indexOfFirst { it.config.baseUrl == normalized }
        hostStatuses = if (existingIndex >= 0) {
            hostStatuses.toMutableList().apply {
                this[existingIndex] = this[existingIndex].copy(
                    config = config,
                    connectionState = ConnectionState.CONNECTING,
                    errorMessage = null,
                )
            }
        } else {
            hostStatuses + HostRuntimeStatus(
                config = config,
                connectionState = ConnectionState.CONNECTING,
            )
        }

        if (persist) {
            saveEndpoints(hostStatuses.map { it.config })
        }

        startHostMonitor(config)
    }

    fun removeHost(baseUrl: String) {
        hostJobs.remove(baseUrl)?.cancel()
        hostSnapshots.remove(baseUrl)
        hostStatuses = hostStatuses.filterNot { it.config.baseUrl == baseUrl }
        saveEndpoints(hostStatuses.map { it.config })
        rebuildMergedSnapshot()
    }

    fun selectDiscoveredHost(host: DiscoveredHost) {
        addOrUpdateHost(host.baseUrl, "")
    }

    fun acknowledgeConversation(item: MonitoredConversation) {
        val cKey = item.compositeKey
        if (cKey in dismissingKeys) return
        if (pinnedKey == cKey) pinnedKey = null
        if (hoveredKey == cKey) hoveredKey = null

        val endpoint = hostStatuses.firstOrNull { it.config.baseUrl == item.endpointBaseUrl }?.config
            ?: hostStatuses.firstOrNull()?.config
            ?: return

        dismissingKeys = dismissingKeys + cKey
        scope.launch {
            delay(320)
            runCatching { client.acknowledge(endpoint.baseUrl, endpoint.token, item.key) }
                .onSuccess { updated ->
                    dismissingKeys = dismissingKeys - cKey
                    if (updated != null) {
                        applyHostSnapshot(endpoint.baseUrl, updated)
                    } else {
                        refreshHostOnce(endpoint)
                    }
                }
                .onFailure { err ->
                    dismissingKeys = dismissingKeys - cKey
                    errorMessage = "标记已查看失败：${err.message}"
                }
        }
    }

    fun acknowledgeAllCompleted() {
        pinnedKey = null
        scope.launch {
            hostStatuses.filter { it.connectionState == ConnectionState.CONNECTED }.forEach { status ->
                runCatching { client.acknowledgeAll(status.config.baseUrl, status.config.token) }
                    .onSuccess { updated ->
                        if (updated != null) {
                            applyHostSnapshot(status.config.baseUrl, updated)
                        } else {
                            refreshHostOnce(status.config)
                        }
                    }
            }
        }
    }

    fun triggerDemo(agent: AgentKind, targetState: String = "COMPLETED") {
        val target = hostStatuses.firstOrNull { it.connectionState == ConnectionState.CONNECTED }?.config
            ?: hostStatuses.firstOrNull()?.config
            ?: return
        scope.launch {
            runCatching { client.triggerDemo(target.baseUrl, target.token, agent, targetState) }
                .onSuccess { updated ->
                    if (updated != null) {
                        applyHostSnapshot(target.baseUrl, updated)
                    }
                }
                .onFailure { err ->
                    errorMessage = "触发模拟任务失败：${err.message}"
                }
        }
    }

    private fun startHostMonitor(config: HostEndpointConfig) {
        hostJobs.remove(config.baseUrl)?.cancel()
        hostJobs[config.baseUrl] = scope.launch {
            refreshHostOnce(config)

            val sseJob = launch {
                while (isActive) {
                    try {
                        client.streamEvents(config.baseUrl, config.token) { incoming ->
                            applyHostSnapshot(config.baseUrl, incoming)
                        }
                    } catch (_: Exception) {
                        // Fall back to polling and retry SSE
                    }
                    delay(4000)
                }
            }

            while (isActive) {
                delay(3000)
                refreshHostOnce(config)
            }
            sseJob.cancel()
        }
    }

    private suspend fun refreshHostOnce(config: HostEndpointConfig): Boolean {
        return try {
            val health = client.fetchHealth(config.baseUrl, config.token)
            val snap = client.fetchSnapshot(config.baseUrl, config.token)
            updateHostRuntime(config.baseUrl) {
                it.copy(
                    connectionState = ConnectionState.CONNECTED,
                    health = health,
                    errorMessage = null,
                )
            }
            applyHostSnapshot(config.baseUrl, snap)
            true
        } catch (err: Exception) {
            updateHostRuntime(config.baseUrl) {
                it.copy(
                    connectionState = ConnectionState.ERROR,
                    errorMessage = err.message ?: "无法连接",
                )
            }
            false
        }
    }

    private fun updateHostRuntime(
        baseUrl: String,
        transform: (HostRuntimeStatus) -> HostRuntimeStatus,
    ) {
        hostStatuses = hostStatuses.map { status ->
            if (status.config.baseUrl == baseUrl) transform(status) else status
        }
    }

    private fun applyHostSnapshot(baseUrl: String, incoming: MonitorSnapshot) {
        hostSnapshots[baseUrl] = incoming.items.map { item ->
            item.copy(endpointBaseUrl = baseUrl)
        }
        updateHostRuntime(baseUrl) {
            if (it.connectionState != ConnectionState.CONNECTED) {
                it.copy(connectionState = ConnectionState.CONNECTED, errorMessage = null)
            } else {
                it
            }
        }
        rebuildMergedSnapshot()
    }

    private fun rebuildMergedSnapshot() {
        val rank = mapOf(
            MonitorStatus.NEEDS_INPUT to 0,
            MonitorStatus.COMPLETED_UNREAD to 1,
            MonitorStatus.RUNNING to 2,
        )
        val merged = hostSnapshots.values
            .flatten()
            .sortedWith(
                compareBy<MonitoredConversation> { rank[it.status] ?: 3 }
                    .thenByDescending { it.updatedAtMs },
            )

        val validKeys = merged.map { it.compositeKey }.toSet()
        if (pinnedKey != null && pinnedKey !in validKeys) pinnedKey = null
        if (hoveredKey != null && hoveredKey !in validKeys) hoveredKey = null

        val running = merged.count { it.status == MonitorStatus.RUNNING }
        val needsInput = merged.count { it.status == MonitorStatus.NEEDS_INPUT }
        val unreadCompleted = merged.count { it.status == MonitorStatus.COMPLETED_UNREAD }

        snapshot = MonitorSnapshot(
            generatedAtMs = System.currentTimeMillis(),
            summary = MonitorSummary(
                runningCount = running,
                needsInputCount = needsInput,
                unreadCompletedCount = unreadCompleted,
                totalMonitored = merged.size,
            ),
            items = merged,
        )
    }

    private fun startDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = scope.launch {
            discovery.listen { host ->
                val now = System.currentTimeMillis()
                val merged = discoveredHosts
                    .filter { it.baseUrl != host.baseUrl && now - it.lastSeenAtMs < 15_000 }
                    .plus(host)
                    .sortedBy { it.hostname }
                discoveredHosts = merged
            }
        }
    }

    private fun loadSavedEndpoints(): List<HostEndpointConfig> {
        val rawJson = prefs.getString(KEY_ENDPOINTS_JSON, null)
        if (!rawJson.isNullOrBlank()) {
            return runCatching {
                val arr = JSONArray(rawJson)
                buildList(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val url = obj.optString("baseUrl", "").trim()
                        if (url.isNotBlank()) {
                            add(HostEndpointConfig(url, obj.optString("token", "")))
                        }
                    }
                }
            }.getOrDefault(emptyList())
        }
        val legacyUrl = prefs.getString(KEY_BASE_URL, null)?.trim().orEmpty()
        val legacyToken = prefs.getString(KEY_TOKEN, "") ?: ""
        return if (legacyUrl.isNotBlank()) listOf(HostEndpointConfig(legacyUrl, legacyToken)) else emptyList()
    }

    private fun saveEndpoints(endpoints: List<HostEndpointConfig>) {
        val arr = JSONArray()
        endpoints.forEach { ep ->
            arr.put(
                JSONObject().apply {
                    put("baseUrl", ep.baseUrl)
                    put("token", ep.token)
                },
            )
        }
        prefs.edit().putString(KEY_ENDPOINTS_JSON, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "pico_agent_monitor_prefs"
        private const val KEY_BASE_URL = "bridge_base_url"
        private const val KEY_TOKEN = "bridge_token"
        private const val KEY_ENDPOINTS_JSON = "bridge_endpoints_json"
        private const val KEY_THEME_PREF = "glass_theme_pref"
        private const val KEY_CHRISTMAS_ENABLED = "christmas_snow_enabled"

        private fun detectDefaultBaseUrl(): String {
            val model = Build.MODEL.orEmpty().lowercase()
            val fingerprint = Build.FINGERPRINT.orEmpty().lowercase()
            val product = Build.PRODUCT.orEmpty().lowercase()
            val isEmulator = model.contains("emulator") ||
                model.contains("x86") ||
                fingerprint.contains("generic") ||
                product.contains("emulator")
            return if (isEmulator) "http://10.0.2.2:7890" else "http://192.168.1.30:7890"
        }
    }
}
