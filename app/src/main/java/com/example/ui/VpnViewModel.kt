package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.model.ServerConfig
import com.example.data.model.TrafficStats
import com.example.data.model.VpnConnectionState
import com.example.data.repository.ServerRepository
import com.example.vpn.PaoVpnService
import com.example.vpn.VpnStateManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class VpnUiState(
  val servers: List<ServerConfig> = emptyList(),
  val selectedServer: ServerConfig? = null,
  val connectionState: VpnConnectionState = VpnConnectionState.DISCONNECTED,
  val activeServer: ServerConfig? = null,
  val trafficStats: TrafficStats = TrafficStats(),
  val connectedSinceMillis: Long? = null,
  val coreDelayMs: Long? = null,
  val isUpdatingServers: Boolean = false,
  val isTestingPing: Boolean = false,
  val lastSyncTimestamp: Long? = null,
  val statusBannerMessage: String? = null,
  val isStatusBannerError: Boolean = false,
  val errorMessage: String? = null,
)

class VpnViewModel(application: Application) : AndroidViewModel(application) {

  private val repository: ServerRepository by lazy {
    val db = AppDatabase.getInstance(application)
    val prefs = PreferencesRepository(application)
    ServerRepository(db.serverDao(), prefs)
  }

  private val _isUpdatingServers = MutableStateFlow(false)
  private val _isTestingPing = MutableStateFlow(false)
  private val _statusBanner = MutableStateFlow<Pair<String, Boolean>?>(null)

  private val serverDataFlow =
    combine(
      repository.servers,
      repository.selectedServerId,
      repository.lastSyncTimestamp,
    ) { servers, selectedId, lastSync ->
      Triple(servers, selectedId, lastSync)
    }

  private val vpnRuntimeFlow =
    combine(
      VpnStateManager.connectionState,
      VpnStateManager.activeServer,
      VpnStateManager.trafficStats,
      VpnStateManager.connectedSinceMillis,
      VpnStateManager.coreDelayMs,
    ) { state, active, stats, since, delay ->
      VpnRuntimeSnapshot(state, active, stats, since, delay)
    }

  val uiState: StateFlow<VpnUiState> =
    combine(
      serverDataFlow,
      vpnRuntimeFlow,
      VpnStateManager.errorMessage,
      _isUpdatingServers,
      _isTestingPing,
      _statusBanner,
    ) { values ->
      @Suppress("UNCHECKED_CAST")
      val serverData = values[0] as Triple<List<ServerConfig>, String?, Long?>
      val runtime = values[1] as VpnRuntimeSnapshot
      val vpnError = values[2] as String?
      val updating = values[3] as Boolean
      val testingPing = values[4] as Boolean
      @Suppress("UNCHECKED_CAST")
      val banner = values[5] as Pair<String, Boolean>?

      val servers = serverData.first
      val selectedId = serverData.second
      val selected =
        servers.firstOrNull { it.id == selectedId }
          ?: runtime.activeServer?.let { active -> servers.firstOrNull { it.id == active.id } }
          ?: servers.firstOrNull()

      VpnUiState(
        servers = servers,
        selectedServer = selected,
        connectionState = runtime.state,
        activeServer = runtime.activeServer,
        trafficStats = runtime.stats,
        connectedSinceMillis = runtime.connectedSince,
        coreDelayMs = runtime.coreDelayMs,
        isUpdatingServers = updating,
        isTestingPing = testingPing,
        lastSyncTimestamp = serverData.third,
        statusBannerMessage = banner?.first,
        isStatusBannerError = banner?.second ?: false,
        errorMessage = vpnError,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5_000),
      initialValue = VpnUiState(),
    )

  fun updateServers() {
    if (_isUpdatingServers.value) return
    viewModelScope.launch {
      _isUpdatingServers.value = true
      _statusBanner.value = null
      val result = repository.fetchAndUpdateRemoteServers()
      result
        .onSuccess { list ->
          val currentSelected = uiState.value.selectedServer
          if (currentSelected == null && list.isNotEmpty()) {
            repository.selectServer(list.first().id)
          }
          _statusBanner.value = "Updated ${list.size} server${if (list.size == 1) "" else "s"} from remote list" to false
        }
        .onFailure { err ->
          _statusBanner.value = (err.localizedMessage ?: "Failed to fetch servers.json") to true
        }
      _isUpdatingServers.value = false
    }
  }

  fun selectServer(server: ServerConfig) {
    viewModelScope.launch {
      repository.selectServer(server.id)
      val state = uiState.value.connectionState
      if (state == VpnConnectionState.CONNECTED || state == VpnConnectionState.CONNECTING) {
        startVpn(server)
      }
    }
  }

  fun importCustomLink(rawUri: String, customName: String?) {
    viewModelScope.launch {
      val result = repository.importCustomUri(rawUri, customName)
      result
        .onSuccess { server ->
          _statusBanner.value = "Imported ${server.protocol.displayName} server: ${server.name}" to false
        }
        .onFailure { err ->
          _statusBanner.value = (err.localizedMessage ?: "Invalid VLESS or VMess link") to true
        }
    }
  }

  fun deleteServer(server: ServerConfig) {
    viewModelScope.launch {
      if (uiState.value.activeServer?.id == server.id &&
        uiState.value.connectionState != VpnConnectionState.DISCONNECTED
      ) {
        disconnectVpn()
      }
      repository.deleteServer(server.id)
    }
  }

  fun testSelectedServerPing() {
    val server = uiState.value.selectedServer ?: return
    if (_isTestingPing.value) return
    viewModelScope.launch {
      _isTestingPing.value = true
      val latency = repository.measureTcpLatency(server)
      if (latency == null) {
        _statusBanner.value = "Ping timeout for ${server.name}" to true
      }
      _isTestingPing.value = false
    }
  }

  fun startVpn(serverOverride: ServerConfig? = null) {
    val target = serverOverride ?: uiState.value.selectedServer
    if (target == null) {
      _statusBanner.value = "Select a server or tap Update Servers first" to true
      return
    }
    VpnStateManager.clearError()
    val app = getApplication<Application>()
    val intent =
      Intent(app, PaoVpnService::class.java).apply {
        action = PaoVpnService.ACTION_CONNECT
        putExtra(PaoVpnService.EXTRA_SERVER_ID, target.id)
        putExtra(PaoVpnService.EXTRA_SERVER_NAME, target.name)
        putExtra(PaoVpnService.EXTRA_SERVER_URI, target.rawUri)
        putExtra(PaoVpnService.EXTRA_SERVER_ADDRESS, target.address)
        putExtra(PaoVpnService.EXTRA_SERVER_PORT, target.port)
        putExtra(PaoVpnService.EXTRA_SERVER_PROTOCOL, target.protocol.name)
      }
    ContextCompat.startForegroundService(app, intent)
  }

  fun disconnectVpn() {
    val app = getApplication<Application>()
    val intent =
      Intent(app, PaoVpnService::class.java).apply {
        action = PaoVpnService.ACTION_DISCONNECT
      }
    app.startService(intent)
  }

  fun dismissBanner() {
    _statusBanner.value = null
    VpnStateManager.clearError()
  }

  private data class VpnRuntimeSnapshot(
    val state: VpnConnectionState,
    val activeServer: ServerConfig?,
    val stats: TrafficStats,
    val connectedSince: Long?,
    val coreDelayMs: Long?,
  )
}
