package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.ServerConfig
import com.example.data.model.VpnProtocol

@Entity(tableName = "servers")
data class ServerEntity(
  @PrimaryKey val id: String,
  val name: String,
  val protocol: String,
  val address: String,
  val port: Int,
  val rawUri: String,
  val countryCode: String,
  val transport: String,
  val security: String,
  val latencyMs: Long?,
  val isCustom: Boolean,
  val sortOrder: Int,
  val updatedAt: Long,
) {
  fun toDomain(): ServerConfig =
    ServerConfig(
      id = id,
      name = name,
      protocol = if (protocol.equals("VMESS", ignoreCase = true)) VpnProtocol.VMESS else VpnProtocol.VLESS,
      address = address,
      port = port,
      rawUri = rawUri,
      countryCode = countryCode,
      transport = transport,
      security = security,
      latencyMs = latencyMs,
      isCustom = isCustom,
      updatedAt = updatedAt,
    )

  companion object {
    fun fromDomain(config: ServerConfig, sortOrder: Int): ServerEntity =
      ServerEntity(
        id = config.id,
        name = config.name,
        protocol = config.protocol.name,
        address = config.address,
        port = config.port,
        rawUri = config.rawUri,
        countryCode = config.countryCode,
        transport = config.transport,
        security = config.security,
        latencyMs = config.latencyMs,
        isCustom = config.isCustom,
        sortOrder = sortOrder,
        updatedAt = config.updatedAt,
      )
  }
}
