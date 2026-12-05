package com.example.vpn

import com.example.data.model.ServerConfig
import com.example.data.model.TrafficStats
import com.example.data.model.VpnConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object VpnStateManager {
  private val _connectionState = MutableStateFlow(VpnConnectionState.DISCONNECTED)
  val connectionState: StateFlow<VpnConnectionState> = _connectionState.asStateFlow()

  private val _activeServer = MutableStateFlow<ServerConfig?>(null)
  val activeServer: StateFlow<ServerConfig?> = _activeServer.asStateFlow()

  private val _trafficStats = MutableStateFlow(TrafficStats())
  val trafficStats: StateFlow<TrafficStats> = _trafficStats.asStateFlow()

  private val _connectedSinceMillis = MutableStateFlow<Long?>(null)
  val connectedSinceMillis: StateFlow<Long?> = _connectedSinceMillis.asStateFlow()

  private val _errorMessage = MutableStateFlow<String?>(null)
  val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

  private val _coreDelayMs = MutableStateFlow<Long?>(null)
  val coreDelayMs: StateFlow<Long?> = _coreDelayMs.asStateFlow()

  fun setConnecting(server: ServerConfig) {
    _errorMessage.value = null
    _activeServer.value = server
    _connectedSinceMillis.value = null
    _trafficStats.value = TrafficStats()
    _coreDelayMs.value = null
    _connectionState.value = VpnConnectionState.CONNECTING
  }

  fun setConnected(server: ServerConfig) {
    _errorMessage.value = null
    _activeServer.value = server
    _connectedSinceMillis.value = System.currentTimeMillis()
    _connectionState.value = VpnConnectionState.CONNECTED
  }

  fun setDisconnecting() {
    _connectionState.value = VpnConnectionState.DISCONNECTING
  }

  fun setDisconnected(error: String? = null) {
    _connectedSinceMillis.value = null
    _trafficStats.value = TrafficStats()
    _coreDelayMs.value = null
    _errorMessage.value = error
    _connectionState.value =
      if (error != null) VpnConnectionState.ERROR else VpnConnectionState.DISCONNECTED
  }

  fun updateTrafficStats(stats: TrafficStats) {
    _trafficStats.value = stats
  }

  fun updateCoreDelay(delayMs: Long?) {
    _coreDelayMs.value = delayMs
  }

  fun clearError() {
    _errorMessage.value = null
    if (_connectionState.value == VpnConnectionState.ERROR) {
      _connectionState.value = VpnConnectionState.DISCONNECTED
    }
  }
}
