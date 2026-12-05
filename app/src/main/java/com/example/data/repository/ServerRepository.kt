package com.example.data.repository

import com.example.data.local.PreferencesRepository
import com.example.data.local.ServerDao
import com.example.data.local.ServerEntity
import com.example.data.model.ServerConfig
import com.example.data.parser.ServersJsonParser
import com.example.data.parser.V2RayLinkParser
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

class ServerRepository(
  private val serverDao: ServerDao,
  private val preferencesRepository: PreferencesRepository,
  private val httpClient: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(20, TimeUnit.SECONDS)
      .build(),
) {

  companion object {
    const val DEFAULT_SERVERS_URL =
      "https://raw.githubusercontent.com/PAOVPN/PAO-TM-VPN/main/servers.json"
  }

  val servers: Flow<List<ServerConfig>> =
    serverDao.observeAllServers().map { entities -> entities.map { it.toDomain() } }

  val selectedServerId: Flow<String?> = preferencesRepository.selectedServerId

  val lastSyncTimestamp: Flow<Long?> = preferencesRepository.lastSyncTimestamp

  suspend fun selectServer(serverId: String) {
    preferencesRepository.setSelectedServerId(serverId)
  }

  suspend fun fetchAndUpdateRemoteServers(url: String = DEFAULT_SERVERS_URL): Result<List<ServerConfig>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val request =
          Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/plain, */*")
            .header("Cache-Control", "no-cache")
            .build()

        val bodyString =
          httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
              throw IOException("HTTP ${response.code}: ${response.message}")
            }
            response.body?.string() ?: throw IOException("Empty server list response")
          }

        val parsed = ServersJsonParser.parse(bodyString)
        if (parsed.isEmpty()) {
          throw IllegalStateException("No valid VLESS or VMess servers found in servers.json")
        }

        val entities =
          parsed.mapIndexed { index, config ->
            ServerEntity.fromDomain(config, sortOrder = index)
          }
        serverDao.replaceRemoteServers(entities)
        preferencesRepository.setLastSyncTimestamp(System.currentTimeMillis())
        parsed
      }
    }

  suspend fun importCustomUri(rawUri: String, customName: String? = null): Result<ServerConfig> =
    withContext(Dispatchers.IO) {
      runCatching {
        val parsed =
          V2RayLinkParser.parseUri(
            rawUri = rawUri,
            overrideName = customName,
            isCustom = true,
          ) ?: throw IllegalArgumentException("Invalid VLESS or VMess link")

        serverDao.insertServer(ServerEntity.fromDomain(parsed, sortOrder = -1))
        preferencesRepository.setSelectedServerId(parsed.id)
        parsed
      }
    }

  suspend fun deleteServer(serverId: String) {
    serverDao.deleteServerById(serverId)
  }

  suspend fun measureTcpLatency(server: ServerConfig): Long? =
    withContext(Dispatchers.IO) {
      val start = System.currentTimeMillis()
      val latency =
        runCatching {
          Socket().use { socket ->
            socket.connect(InetSocketAddress(server.address, server.port), 3000)
          }
          (System.currentTimeMillis() - start).coerceAtLeast(1L)
        }.getOrNull()
      serverDao.updateLatency(server.id, latency)
      latency
    }
}
