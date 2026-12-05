package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.ServerConfig
import com.example.data.model.TrafficStats
import com.example.data.model.VpnProtocol
import com.example.data.parser.V2RayLinkParser
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray

class PaoVpnService : VpnService() {

  companion object {
    const val ACTION_CONNECT = "com.example.vpn.ACTION_CONNECT"
    const val ACTION_DISCONNECT = "com.example.vpn.ACTION_DISCONNECT"

    const val EXTRA_SERVER_ID = "extra_server_id"
    const val EXTRA_SERVER_NAME = "extra_server_name"
    const val EXTRA_SERVER_URI = "extra_server_uri"
    const val EXTRA_SERVER_ADDRESS = "extra_server_address"
    const val EXTRA_SERVER_PORT = "extra_server_port"
    const val EXTRA_SERVER_PROTOCOL = "extra_server_protocol"

    private const val NOTIFICATION_CHANNEL_ID = "pao_tm_vpn_tunnel"
    private const val NOTIFICATION_ID = 1001
    private const val TUN_MTU = 1500
    private const val DELAY_TEST_URL = "https://www.gstatic.com/generate_204"
  }

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var vpnInterface: ParcelFileDescriptor? = null
  private var coreController: CoreController? = null
  private var statsJob: Job? = null
  private var connectJob: Job? = null

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_DISCONNECT -> {
        stopTunnel(errorMessage = null)
        return START_NOT_STICKY
      }
      ACTION_CONNECT -> {
        val server = extractServerFromIntent(intent)
        if (server == null) {
          stopTunnel(errorMessage = "Invalid server configuration")
          return START_NOT_STICKY
        }
        startForegroundNotification(getString(R.string.vpn_notification_connecting, server.name))
        startTunnel(server)
        return START_STICKY
      }
      else -> return START_NOT_STICKY
    }
  }

  override fun onRevoke() {
    stopTunnel(errorMessage = null)
    super.onRevoke()
  }

  override fun onDestroy() {
    stopTunnel(errorMessage = null, stopService = false)
    serviceScope.cancel()
    super.onDestroy()
  }

  private fun startTunnel(server: ServerConfig) {
    connectJob?.cancel()
    connectJob =
      serviceScope.launch {
        teardownCoreAndTun()
        VpnStateManager.setConnecting(server)

        runCatching {
          prepareXrayAssets()
          Libv2ray.initCoreEnv(filesDir.absolutePath, "")

          val configJson =
            V2RayLinkParser.buildXrayConfigJson(
              server = server,
              includeTunInbound = true,
              tunMtu = TUN_MTU,
            )

          val tunPfd = establishTunInterface(server.name)
          vpnInterface = tunPfd

          val controller =
            Libv2ray.newCoreController(
              object : CoreCallbackHandler {
                override fun startup(): Long = 0L

                override fun shutdown(): Long = 0L

                override fun onEmitStatus(status: Long, message: String?): Long = 0L
              },
            )
          coreController = controller
          controller.startLoop(configJson, tunPfd.fd)

          VpnStateManager.setConnected(server)
          updateNotification(getString(R.string.vpn_notification_connected, server.name))
          startStatsAndDelayLoop(controller)
        }.onFailure { throwable ->
          teardownCoreAndTun()
          VpnStateManager.setDisconnected(
            error = throwable.localizedMessage ?: "Failed to start Xray core",
          )
          stopForegroundCompat()
          stopSelf()
        }
      }
  }

  private fun stopTunnel(errorMessage: String?, stopService: Boolean = true) {
    connectJob?.cancel()
    VpnStateManager.setDisconnecting()
    serviceScope.launch {
      teardownCoreAndTun()
      VpnStateManager.setDisconnected(error = errorMessage)
      if (stopService) {
        stopForegroundCompat()
        stopSelf()
      }
    }
  }

  private fun teardownCoreAndTun() {
    statsJob?.cancel()
    statsJob = null

    runCatching {
      val controller = coreController
      coreController = null
      if (controller != null && controller.isRunning) {
        controller.stopLoop()
      }
    }

    runCatching {
      vpnInterface?.close()
      vpnInterface = null
    }
  }

  private fun startStatsAndDelayLoop(controller: CoreController) {
    statsJob?.cancel()
    statsJob =
      serviceScope.launch {
        // Initial real proxy delay check
        val initialDelay =
          runCatching { controller.measureDelay(DELAY_TEST_URL) }
            .getOrNull()
            ?.takeIf { it > 0 }
        VpnStateManager.updateCoreDelay(initialDelay)

        var prevUp = 0L
        var prevDown = 0L
        var tick = 0

        while (isActive && controller.isRunning) {
          delay(1_000L)
          val rawStats = runCatching { controller.queryAllOutboundTrafficStats() }.getOrNull().orEmpty()
          val (up, down) = parseTrafficStats(rawStats)
          val upRate = if (up >= prevUp) up - prevUp else 0L
          val downRate = if (down >= prevDown) down - prevDown else 0L
          prevUp = up
          prevDown = down

          VpnStateManager.updateTrafficStats(
            TrafficStats(
              uplinkBytes = up,
              downlinkBytes = down,
              uplinkRateBps = upRate,
              downlinkRateBps = downRate,
            ),
          )

          tick++
          if (tick % 15 == 0) {
            val delayMs =
              runCatching { controller.measureDelay(DELAY_TEST_URL) }
                .getOrNull()
                ?.takeIf { it > 0 }
            if (delayMs != null) {
              VpnStateManager.updateCoreDelay(delayMs)
            }
          }
        }
      }
  }

  private fun parseTrafficStats(rawStats: String): Pair<Long, Long> {
    if (rawStats.isBlank()) return 0L to 0L
    var uplink = 0L
    var downlink = 0L
    rawStats.lineSequence().forEach { line ->
      val trimmed = line.trim()
      if (trimmed.contains("outbound>>>proxy>>>traffic>>>uplink") ||
        trimmed.contains("uplink")
      ) {
        val value = trimmed.substringAfterLast(':', "").trim().toLongOrNull()
          ?: trimmed.substringAfterLast('=', "").trim().toLongOrNull()
        if (value != null && trimmed.contains("proxy")) {
          uplink = value
        }
      } else if (trimmed.contains("outbound>>>proxy>>>traffic>>>downlink") ||
        trimmed.contains("downlink")
      ) {
        val value = trimmed.substringAfterLast(':', "").trim().toLongOrNull()
          ?: trimmed.substringAfterLast('=', "").trim().toLongOrNull()
        if (value != null && trimmed.contains("proxy")) {
          downlink = value
        }
      }
    }
    return uplink to downlink
  }

  private fun establishTunInterface(serverName: String): ParcelFileDescriptor {
    val builder =
      Builder()
        .setSession("PAO TM VPN - $serverName")
        .setMtu(TUN_MTU)
        .addAddress("10.0.0.2", 30)
        .addRoute("0.0.0.0", 0)
        .addDnsServer("1.1.1.1")
        .addDnsServer("8.8.8.8")

    runCatching { builder.addDisallowedApplication(packageName) }

    return builder.establish()
      ?: throw IllegalStateException("Unable to establish VPN TUN interface")
  }

  private fun prepareXrayAssets() {
    val assetNames = listOf("geoip.dat", "geosite.dat", "geoip-only-cn-private.dat")
    for (assetName in assetNames) {
      val destFile = File(filesDir, assetName)
      if (destFile.exists() && destFile.length() > 0L) continue
      runCatching {
        assets.open(assetName).use { input ->
          destFile.outputStream().use { output -> input.copyTo(output) }
        }
      }
    }
  }

  private fun extractServerFromIntent(intent: Intent): ServerConfig? {
    val id = intent.getStringExtra(EXTRA_SERVER_ID) ?: return null
    val name = intent.getStringExtra(EXTRA_SERVER_NAME) ?: "VPN Server"
    val rawUri = intent.getStringExtra(EXTRA_SERVER_URI) ?: return null
    val address = intent.getStringExtra(EXTRA_SERVER_ADDRESS) ?: ""
    val port = intent.getIntExtra(EXTRA_SERVER_PORT, 443)
    val protocolName = intent.getStringExtra(EXTRA_SERVER_PROTOCOL) ?: VpnProtocol.VLESS.name
    val protocol =
      if (protocolName.equals("VMESS", ignoreCase = true)) VpnProtocol.VMESS else VpnProtocol.VLESS

    return ServerConfig(
      id = id,
      name = name,
      protocol = protocol,
      address = address,
      port = port,
      rawUri = rawUri,
    )
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      val channel =
        NotificationChannel(
          NOTIFICATION_CHANNEL_ID,
          getString(R.string.vpn_notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }
  }

  private fun startForegroundNotification(contentText: String) {
    val notification = buildNotification(contentText)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun updateNotification(contentText: String) {
    val manager = getSystemService(NotificationManager::class.java)
    manager.notify(NOTIFICATION_ID, buildNotification(contentText))
  }

  private fun buildNotification(contentText: String): Notification {
    val openAppIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val disconnectIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, PaoVpnService::class.java).apply { action = ACTION_DISCONNECT },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(getString(R.string.vpn_notification_title))
      .setContentText(contentText)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setContentIntent(openAppIntent)
      .addAction(0, getString(R.string.action_disconnect), disconnectIntent)
      .build()
  }

  private fun stopForegroundCompat() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION")
      stopForeground(true)
    }
  }
}
