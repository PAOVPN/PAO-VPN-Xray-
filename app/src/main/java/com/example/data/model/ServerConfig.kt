package com.example.data.model

enum class VpnProtocol(val displayName: String) {
  VLESS("VLESS"),
  VMESS("VMESS");

  companion object {
    fun fromScheme(uri: String): VpnProtocol? {
      val lower = uri.trim().lowercase()
      return when {
        lower.startsWith("vless://") -> VLESS
        lower.startsWith("vmess://") -> VMESS
        else -> null
      }
    }
  }
}

enum class VpnConnectionState {
  DISCONNECTED,
  CONNECTING,
  CONNECTED,
  DISCONNECTING,
  ERROR,
}

data class ServerConfig(
  val id: String,
  val name: String,
  val protocol: VpnProtocol,
  val address: String,
  val port: Int,
  val rawUri: String,
  val countryCode: String = "",
  val transport: String = "tcp",
  val security: String = "none",
  val latencyMs: Long? = null,
  val isCustom: Boolean = false,
  val updatedAt: Long = System.currentTimeMillis(),
)

data class TrafficStats(
  val uplinkBytes: Long = 0L,
  val downlinkBytes: Long = 0L,
  val uplinkRateBps: Long = 0L,
  val downlinkRateBps: Long = 0L,
)
