package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.ServerConfig
import com.example.data.model.TrafficStats
import com.example.data.model.VpnConnectionState
import com.example.data.model.VpnProtocol
import com.example.ui.theme.AmberPulse
import com.example.ui.theme.CoralError
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceBright
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SlateTextMuted
import com.example.ui.theme.SlateTextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun VpnScreen(
  viewModel: VpnViewModel,
  modifier: Modifier = Modifier,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var showImportDialog by rememberSaveable { mutableStateOf(false) }

  val vpnConsentLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        viewModel.startVpn()
      }
    }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
    ) {
      // Proceed with VPN preparation regardless of notification grant
      val prepareIntent = VpnService.prepare(context)
      if (prepareIntent != null) {
        vpnConsentLauncher.launch(prepareIntent)
      } else {
        viewModel.startVpn()
      }
    }

  val launchConnectFlow: () -> Unit = {
    val needsNotificationPerm =
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(
          context,
          Manifest.permission.POST_NOTIFICATIONS,
        ) != PackageManager.PERMISSION_GRANTED

    if (needsNotificationPerm) {
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else {
      val prepareIntent = VpnService.prepare(context)
      if (prepareIntent != null) {
        vpnConsentLauncher.launch(prepareIntent)
      } else {
        viewModel.startVpn()
      }
    }
  }

  val onPowerToggle: () -> Unit = {
    when (uiState.connectionState) {
      VpnConnectionState.CONNECTED,
      VpnConnectionState.CONNECTING, -> viewModel.disconnectVpn()
      VpnConnectionState.DISCONNECTED,
      VpnConnectionState.ERROR, -> launchConnectFlow()
      VpnConnectionState.DISCONNECTING -> Unit
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = ObsidianBg,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
  ) { innerPadding ->
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .background(
            brush =
              Brush.verticalGradient(
                colors =
                  listOf(
                    Color(0xFF0A1224),
                    ObsidianBg,
                    Color(0xFF050810),
                  ),
              ),
          ),
    ) {
      // Ambient background radial aura matching VPN state
      AmbientStateGlow(state = uiState.connectionState)

      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
      ) {
        TopAppHeader(
          isUpdatingServers = uiState.isUpdatingServers,
          onUpdateServers = viewModel::updateServers,
          onOpenImportDialog = { showImportDialog = true },
        )

        AnimatedVisibility(
          visible = uiState.statusBannerMessage != null || uiState.errorMessage != null,
          enter = fadeIn(),
          exit = fadeOut(),
        ) {
          val message = uiState.errorMessage ?: uiState.statusBannerMessage.orEmpty()
          val isError = uiState.errorMessage != null || uiState.isStatusBannerError
          StatusBanner(
            message = message,
            isError = isError,
            onDismiss = viewModel::dismissBanner,
            modifier = Modifier.padding(top = 10.dp),
          )
        }

        Spacer(modifier = Modifier.height(14.dp))

        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
          val isWideLayout = maxWidth >= 620.dp

          if (isWideLayout) {
            Row(
              modifier = Modifier.fillMaxSize(),
              horizontalArrangement = Arrangement.spacedBy(24.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(
                modifier = Modifier.weight(1f).fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
              ) {
                ConnectionHeroSection(
                  connectionState = uiState.connectionState,
                  connectedSinceMillis = uiState.connectedSinceMillis,
                  activeServer = uiState.activeServer ?: uiState.selectedServer,
                  coreDelayMs = uiState.coreDelayMs,
                  onToggleConnect = onPowerToggle,
                )
              }

              Column(
                modifier =
                  Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
              ) {
                ServerDropdownSelector(
                  servers = uiState.servers,
                  selectedServer = uiState.selectedServer,
                  isTestingPing = uiState.isTestingPing,
                  lastSyncTimestamp = uiState.lastSyncTimestamp,
                  onSelectServer = viewModel::selectServer,
                  onDeleteServer = viewModel::deleteServer,
                  onTestPing = viewModel::testSelectedServerPing,
                  onOpenImportDialog = { showImportDialog = true },
                )

                Spacer(modifier = Modifier.height(16.dp))

                TelemetryFooterCards(
                  trafficStats = uiState.trafficStats,
                  selectedServer = uiState.activeServer ?: uiState.selectedServer,
                  coreDelayMs = uiState.coreDelayMs,
                  connectionState = uiState.connectionState,
                )
              }
            }
          } else {
            Column(
              modifier =
                Modifier
                  .fillMaxSize()
                  .widthIn(max = 520.dp)
                  .align(Alignment.Center)
                  .verticalScroll(rememberScrollState()),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.SpaceBetween,
            ) {
              ServerDropdownSelector(
                servers = uiState.servers,
                selectedServer = uiState.selectedServer,
                isTestingPing = uiState.isTestingPing,
                lastSyncTimestamp = uiState.lastSyncTimestamp,
                onSelectServer = viewModel::selectServer,
                onDeleteServer = viewModel::deleteServer,
                onTestPing = viewModel::testSelectedServerPing,
                onOpenImportDialog = { showImportDialog = true },
              )

              Spacer(modifier = Modifier.height(18.dp))

              ConnectionHeroSection(
                connectionState = uiState.connectionState,
                connectedSinceMillis = uiState.connectedSinceMillis,
                activeServer = uiState.activeServer ?: uiState.selectedServer,
                coreDelayMs = uiState.coreDelayMs,
                onToggleConnect = onPowerToggle,
              )

              Spacer(modifier = Modifier.height(18.dp))

              TelemetryFooterCards(
                trafficStats = uiState.trafficStats,
                selectedServer = uiState.activeServer ?: uiState.selectedServer,
                coreDelayMs = uiState.coreDelayMs,
                connectionState = uiState.connectionState,
              )
            }
          }
        }
      }
    }
  }

  if (showImportDialog) {
    ImportLinkDialog(
      onDismiss = { showImportDialog = false },
      onImport = { uri, name ->
        viewModel.importCustomLink(uri, name)
        showImportDialog = false
      },
    )
  }
}

@Composable
private fun AmbientStateGlow(state: VpnConnectionState) {
  val glowColor by
    animateColorAsState(
      targetValue =
        when (state) {
          VpnConnectionState.CONNECTED -> NeonEmerald.copy(alpha = 0.16f)
          VpnConnectionState.CONNECTING,
          VpnConnectionState.DISCONNECTING, -> AmberPulse.copy(alpha = 0.14f)
          VpnConnectionState.ERROR -> CoralError.copy(alpha = 0.14f)
          VpnConnectionState.DISCONNECTED -> ElectricCyan.copy(alpha = 0.10f)
        },
      animationSpec = tween(500),
      label = "ambientGlowColor",
    )

  Canvas(modifier = Modifier.fillMaxSize()) {
    drawCircle(
      brush =
        Brush.radialGradient(
          colors = listOf(glowColor, Color.Transparent),
          center = Offset(size.width * 0.5f, size.height * 0.52f),
          radius = size.minDimension * 0.72f,
        ),
      center = Offset(size.width * 0.5f, size.height * 0.52f),
      radius = size.minDimension * 0.72f,
    )
  }
}

@Composable
private fun TopAppHeader(
  isUpdatingServers: Boolean,
  onUpdateServers: () -> Unit,
  onOpenImportDialog: () -> Unit,
) {
  val infiniteTransition = rememberInfiniteTransition(label = "syncSpin")
  val spinAngle by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 900, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "syncRotation",
    )

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier =
          Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
              Brush.linearGradient(
                listOf(ElectricCyan.copy(alpha = 0.22f), NeonEmerald.copy(alpha = 0.15f)),
              ),
            )
            .border(1.dp, ElectricCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Rounded.Shield,
          contentDescription = stringResource(R.string.app_name),
          tint = ElectricCyan,
          modifier = Modifier.size(22.dp),
        )
      }

      Column {
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
          text = "XRAY CORE • VLESS / VMESS",
          style = MaterialTheme.typography.labelSmall,
          color = ElectricCyan.copy(alpha = 0.85f),
        )
      }
    }

    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Surface(
        modifier =
          Modifier
            .size(48.dp)
            .testTag("import_link_button"),
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurfaceElevated,
        border = BorderStroke(1.dp, ObsidianBorder),
        onClick = onOpenImportDialog,
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Outlined.AddLink,
            contentDescription = stringResource(R.string.import_link),
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp),
          )
        }
      }

      Button(
        onClick = onUpdateServers,
        enabled = !isUpdatingServers,
        shape = RoundedCornerShape(14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = ObsidianSurfaceBright,
            contentColor = ElectricCyan,
            disabledContainerColor = ObsidianSurfaceElevated,
            disabledContentColor = ElectricCyan.copy(alpha = 0.65f),
          ),
        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier =
          Modifier
            .heightIn(min = 48.dp)
            .testTag("update_servers_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Sync,
          contentDescription = stringResource(R.string.update_servers),
          modifier =
            Modifier
              .size(18.dp)
              .rotate(if (isUpdatingServers) spinAngle else 0f),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text =
            if (isUpdatingServers) {
              stringResource(R.string.updating_servers)
            } else {
              stringResource(R.string.update_servers)
            },
          style = MaterialTheme.typography.labelLarge,
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
private fun StatusBanner(
  message: String,
  isError: Boolean,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val accent = if (isError) CoralError else NeonEmerald
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(14.dp),
    color = accent.copy(alpha = 0.12f),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = message,
        style = MaterialTheme.typography.bodyMedium,
        color = accent,
        modifier = Modifier.weight(1f),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      IconButton(
        onClick = onDismiss,
        modifier = Modifier.size(32.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.Close,
          contentDescription = "Dismiss",
          tint = accent,
          modifier = Modifier.size(16.dp),
        )
      }
    }
  }
}

@Composable
private fun ServerDropdownSelector(
  servers: List<ServerConfig>,
  selectedServer: ServerConfig?,
  isTestingPing: Boolean,
  lastSyncTimestamp: Long?,
  onSelectServer: (ServerConfig) -> Unit,
  onDeleteServer: (ServerConfig) -> Unit,
  onTestPing: () -> Unit,
  onOpenImportDialog: () -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }

  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "SERVER NODE (${servers.size})",
        style = MaterialTheme.typography.labelSmall,
        color = SlateTextSecondary,
      )
      if (lastSyncTimestamp != null) {
        val formattedTime =
          remember(lastSyncTimestamp) {
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(lastSyncTimestamp))
          }
        Text(
          text = "Synced $formattedTime",
          style = MaterialTheme.typography.labelSmall,
          color = SlateTextMuted,
        )
      }
    }

    Box(modifier = Modifier.fillMaxWidth()) {
      Surface(
        modifier =
          Modifier
            .fillMaxWidth()
            .testTag("server_dropdown")
            .clip(RoundedCornerShape(18.dp))
            .clickable { expanded = true },
        shape = RoundedCornerShape(18.dp),
        color = ObsidianSurfaceElevated,
        border =
          BorderStroke(
            width = 1.dp,
            color = if (expanded) ElectricCyan.copy(alpha = 0.7f) else ObsidianBorder,
          ),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            ServerNodeAvatar(server = selectedServer)

            Column(modifier = Modifier.weight(1f)) {
              if (selectedServer != null) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = selectedServer.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                  )
                  ProtocolChip(protocol = selectedServer.protocol)
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                  text =
                    buildString {
                      append("${selectedServer.address}:${selectedServer.port}")
                      append(" • ")
                      append(selectedServer.transport.uppercase())
                      if (selectedServer.security != "none") {
                        append(" / ${selectedServer.security.uppercase()}")
                      }
                    },
                  style = MaterialTheme.typography.labelSmall,
                  color = SlateTextSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              } else {
                Text(
                  text = stringResource(R.string.select_server),
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = stringResource(R.string.no_servers_available),
                  style = MaterialTheme.typography.bodyMedium,
                  color = SlateTextSecondary,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }

          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (selectedServer != null) {
              LatencyBadge(
                latencyMs = selectedServer.latencyMs,
                isTesting = isTestingPing,
                onClick = onTestPing,
              )
            }
            Icon(
              imageVector =
                if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
              contentDescription = stringResource(R.string.select_server),
              tint = SlateTextSecondary,
              modifier = Modifier.size(24.dp),
            )
          }
        }
      }

      DropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        offset = DpOffset(0.dp, 6.dp),
        modifier =
          Modifier
            .widthIn(min = 280.dp, max = 420.dp)
            .heightIn(max = 340.dp)
            .background(ObsidianSurface)
            .border(1.dp, ObsidianBorder, RoundedCornerShape(14.dp)),
      ) {
        if (servers.isEmpty()) {
          DropdownMenuItem(
            text = {
              Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Text(
                  text = "No servers loaded yet",
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = "Tap 'Update Servers' or import a VLESS/VMess link",
                  style = MaterialTheme.typography.bodyMedium,
                  color = SlateTextSecondary,
                )
              }
            },
            onClick = {
              expanded = false
              onOpenImportDialog()
            },
          )
        } else {
          servers.forEachIndexed { index, server ->
            val isSelected = server.id == selectedServer?.id
            DropdownMenuItem(
              modifier = Modifier.testTag("server_item_${index}"),
              text = {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    Icon(
                      imageVector =
                        if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Public,
                      contentDescription = null,
                      tint = if (isSelected) ElectricCyan else SlateTextSecondary,
                      modifier = Modifier.size(20.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                      ) {
                        Text(
                          text = server.name,
                          style = MaterialTheme.typography.bodyLarge,
                          fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                          color = if (isSelected) ElectricCyan else MaterialTheme.colorScheme.onSurface,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.weight(1f, fill = false),
                        )
                        ProtocolChip(protocol = server.protocol)
                      }
                      Text(
                        text = "${server.address}:${server.port} • ${server.transport.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }

                  Row(verticalAlignment = Alignment.CenterVertically) {
                    if (server.latencyMs != null) {
                      Text(
                        text = "${server.latencyMs}ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (server.latencyMs < 180) NeonEmerald else AmberPulse,
                        modifier = Modifier.padding(end = 4.dp),
                      )
                    }
                    if (server.isCustom) {
                      IconButton(
                        onClick = { onDeleteServer(server) },
                        modifier = Modifier.size(36.dp),
                      ) {
                        Icon(
                          imageVector = Icons.Outlined.DeleteOutline,
                          contentDescription = "Delete custom server",
                          tint = SlateTextMuted,
                          modifier = Modifier.size(18.dp),
                        )
                      }
                    }
                  }
                }
              },
              onClick = {
                expanded = false
                onSelectServer(server)
              },
            )
            if (index < servers.lastIndex) {
              HorizontalDivider(color = ObsidianBorder.copy(alpha = 0.5f))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ServerNodeAvatar(server: ServerConfig?) {
  val code = server?.countryCode?.takeIf { it.isNotBlank() }?.uppercase()?.take(4)
  Box(
    modifier =
      Modifier
        .size(42.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(ObsidianSurfaceBright)
        .border(1.dp, ObsidianBorder, RoundedCornerShape(12.dp)),
    contentAlignment = Alignment.Center,
  ) {
    if (code != null) {
      Text(
        text = code,
        style = MaterialTheme.typography.labelMedium,
        color = ElectricCyan,
        fontWeight = FontWeight.Bold,
      )
    } else {
      Icon(
        imageVector = Icons.Outlined.Dns,
        contentDescription = null,
        tint = ElectricCyan,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
private fun ProtocolChip(protocol: VpnProtocol) {
  val chipColor = if (protocol == VpnProtocol.VLESS) ElectricCyan else AmberPulse
  Surface(
    shape = RoundedCornerShape(6.dp),
    color = chipColor.copy(alpha = 0.14f),
    border = BorderStroke(0.5.dp, chipColor.copy(alpha = 0.45f)),
  ) {
    Text(
      text = protocol.displayName,
      style = MaterialTheme.typography.labelSmall,
      color = chipColor,
      fontSize = 10.sp,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}

@Composable
private fun LatencyBadge(
  latencyMs: Long?,
  isTesting: Boolean,
  onClick: () -> Unit,
) {
  val color =
    when {
      isTesting -> ElectricCyan
      latencyMs == null -> SlateTextSecondary
      latencyMs < 180 -> NeonEmerald
      latencyMs < 400 -> AmberPulse
      else -> CoralError
    }

  Surface(
    modifier =
      Modifier
        .heightIn(min = 34.dp)
        .testTag("ping_test_button"),
    shape = RoundedCornerShape(10.dp),
    color = color.copy(alpha = 0.12f),
    border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    onClick = onClick,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = Icons.Outlined.NetworkCheck,
        contentDescription = stringResource(R.string.ping_test),
        tint = color,
        modifier = Modifier.size(14.dp),
      )
      Text(
        text =
          when {
            isTesting -> "…"
            latencyMs != null -> "${latencyMs}ms"
            else -> "Ping"
          },
        style = MaterialTheme.typography.labelSmall,
        color = color,
      )
    }
  }
}

@Composable
private fun ConnectionHeroSection(
  connectionState: VpnConnectionState,
  connectedSinceMillis: Long?,
  activeServer: ServerConfig?,
  coreDelayMs: Long?,
  onToggleConnect: () -> Unit,
) {
  var elapsedSeconds by remember { mutableLongStateOf(0L) }

  LaunchedEffect(connectionState, connectedSinceMillis) {
    if (connectionState == VpnConnectionState.CONNECTED && connectedSinceMillis != null) {
      while (true) {
        elapsedSeconds = ((System.currentTimeMillis() - connectedSinceMillis) / 1000L).coerceAtLeast(0L)
        delay(1000L)
      }
    } else {
      elapsedSeconds = 0L
    }
  }

  val accentColor by
    animateColorAsState(
      targetValue =
        when (connectionState) {
          VpnConnectionState.CONNECTED -> NeonEmerald
          VpnConnectionState.CONNECTING,
          VpnConnectionState.DISCONNECTING, -> AmberPulse
          VpnConnectionState.ERROR -> CoralError
          VpnConnectionState.DISCONNECTED -> ElectricCyan
        },
      animationSpec = tween(400),
      label = "heroAccentColor",
    )

  val buttonScale by
    animateFloatAsState(
      targetValue =
        when (connectionState) {
          VpnConnectionState.CONNECTED -> 1.03f
          VpnConnectionState.CONNECTING -> 0.97f
          else -> 1f
        },
      animationSpec = spring(dampingRatio = 0.65f, stiffness = 350f),
      label = "buttonScale",
    )

  val infiniteTransition = rememberInfiniteTransition(label = "orbitTransition")
  val pulseFraction by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "pulseFraction",
    )

  val sweepAngle by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1500, easing = LinearEasing),
          repeatMode = RepeatMode.Restart,
        ),
      label = "sweepAngle",
    )

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    // Status pill above button
    Surface(
      shape = RoundedCornerShape(50),
      color = accentColor.copy(alpha = 0.12f),
      border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f)),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(8.dp)
              .clip(CircleShape)
              .background(accentColor),
        )
        Text(
          text =
            when (connectionState) {
              VpnConnectionState.CONNECTED -> stringResource(R.string.status_connected)
              VpnConnectionState.CONNECTING -> stringResource(R.string.status_connecting)
              VpnConnectionState.DISCONNECTING -> "Disconnecting…"
              VpnConnectionState.ERROR -> stringResource(R.string.status_error)
              VpnConnectionState.DISCONNECTED -> stringResource(R.string.status_disconnected)
            },
          style = MaterialTheme.typography.labelLarge,
          color = accentColor,
        )
      }
    }

    Spacer(modifier = Modifier.height(22.dp))

    // Centerpiece Large Circular Connect / Disconnect Button
    Box(
      modifier = Modifier.size(252.dp),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = size.minDimension * 0.39f

        // Static outer technical rings
        drawCircle(
          color = ObsidianBorder.copy(alpha = 0.55f),
          radius = size.minDimension * 0.48f,
          center = center,
          style = Stroke(width = 1.5.dp.toPx()),
        )
        drawCircle(
          color = accentColor.copy(alpha = 0.18f),
          radius = size.minDimension * 0.43f,
          center = center,
          style = Stroke(width = 1.5.dp.toPx()),
        )

        // Pulsing radar wave when Connected or Connecting
        if (connectionState == VpnConnectionState.CONNECTED ||
          connectionState == VpnConnectionState.CONNECTING
        ) {
          val waveRadius = baseRadius + (size.minDimension * 0.11f * pulseFraction)
          val waveAlpha = (1f - pulseFraction) * 0.45f
          drawCircle(
            color = accentColor.copy(alpha = waveAlpha),
            radius = waveRadius,
            center = center,
            style = Stroke(width = 2.5.dp.toPx()),
          )
        }

        // Animated orbital arc when Connecting
        if (connectionState == VpnConnectionState.CONNECTING ||
          connectionState == VpnConnectionState.DISCONNECTING
        ) {
          val arcRadius = size.minDimension * 0.43f
          drawArc(
            color = accentColor,
            startAngle = sweepAngle,
            sweepAngle = 105f,
            useCenter = false,
            topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
            size = Size(arcRadius * 2f, arcRadius * 2f),
            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
          )
        }
      }

      val innerGradient =
        when (connectionState) {
          VpnConnectionState.CONNECTED ->
            Brush.radialGradient(
              listOf(Color(0xFF0E4731), Color(0xFF09231B), Color(0xFF0A1416)),
            )
          VpnConnectionState.CONNECTING,
          VpnConnectionState.DISCONNECTING, ->
            Brush.radialGradient(
              listOf(Color(0xFF3E2D08), Color(0xFF1F180A), ObsidianSurface),
            )
          VpnConnectionState.ERROR ->
            Brush.radialGradient(
              listOf(Color(0xFF421419), ObsidianSurface),
            )
          VpnConnectionState.DISCONNECTED ->
            Brush.radialGradient(
              listOf(Color(0xFF112A3E), ObsidianSurfaceElevated, ObsidianSurface),
            )
        }

      Box(
        modifier =
          Modifier
            .size(188.dp)
            .scale(buttonScale)
            .clip(CircleShape)
            .background(innerGradient)
            .border(
              width = 2.5.dp,
              brush =
                Brush.linearGradient(
                  listOf(
                    accentColor,
                    accentColor.copy(alpha = 0.45f),
                    accentColor.copy(alpha = 0.9f),
                  ),
                ),
              shape = CircleShape,
            )
            .clickable(onClick = onToggleConnect)
            .testTag("connect_button"),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          Icon(
            imageVector = Icons.Rounded.PowerSettingsNew,
            contentDescription =
              if (connectionState == VpnConnectionState.CONNECTED) {
                stringResource(R.string.disconnect)
              } else {
                stringResource(R.string.connect)
              },
            tint = accentColor,
            modifier = Modifier.size(56.dp),
          )
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text =
              when (connectionState) {
                VpnConnectionState.CONNECTED -> stringResource(R.string.disconnect)
                VpnConnectionState.CONNECTING -> stringResource(R.string.connecting)
                VpnConnectionState.DISCONNECTING -> "STOPPING"
                VpnConnectionState.DISCONNECTED,
                VpnConnectionState.ERROR, -> stringResource(R.string.connect)
              },
            style = MaterialTheme.typography.titleMedium,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.6.sp,
            color = MaterialTheme.colorScheme.onBackground,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(16.dp))

    // Live Timer + Active Endpoint
    Text(
      text =
        if (connectionState == VpnConnectionState.CONNECTED) {
          formatDuration(elapsedSeconds)
        } else {
          "00:00:00"
        },
      style = MaterialTheme.typography.displaySmall,
      fontFamily = JetBrainsMonoFontFamily,
      color =
        if (connectionState == VpnConnectionState.CONNECTED) {
          MaterialTheme.colorScheme.onBackground
        } else {
          SlateTextMuted
        },
    )

    Spacer(modifier = Modifier.height(4.dp))

    Text(
      text =
        when {
          connectionState == VpnConnectionState.CONNECTED && activeServer != null ->
            "Tunneling via ${activeServer.name}" +
              (coreDelayMs?.let { " • ${it}ms" } ?: "")
          activeServer != null ->
            "Ready: ${activeServer.name} (${activeServer.protocol.displayName})"
          else -> "Tap Update Servers to load nodes"
        },
      style = MaterialTheme.typography.bodyMedium,
      color = SlateTextSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun TelemetryFooterCards(
  trafficStats: TrafficStats,
  selectedServer: ServerConfig?,
  coreDelayMs: Long?,
  connectionState: VpnConnectionState,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    TelemetryCard(
      label = "UPLOAD",
      primaryValue = formatRate(trafficStats.uplinkRateBps),
      secondaryValue = "Total ${formatBytes(trafficStats.uplinkBytes)}",
      icon = Icons.Outlined.ArrowUpward,
      accent = ElectricCyan,
      modifier = Modifier.weight(1f),
    )

    TelemetryCard(
      label = "DOWNLOAD",
      primaryValue = formatRate(trafficStats.downlinkRateBps),
      secondaryValue = "Total ${formatBytes(trafficStats.downlinkBytes)}",
      icon = Icons.Outlined.ArrowDownward,
      accent = NeonEmerald,
      modifier = Modifier.weight(1f),
    )
  }

  Spacer(modifier = Modifier.height(10.dp))

  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    color = ObsidianSurface,
    border = BorderStroke(1.dp, ObsidianBorder),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.Shield,
          contentDescription = null,
          tint =
            if (connectionState == VpnConnectionState.CONNECTED) {
              NeonEmerald
            } else {
              SlateTextSecondary
            },
          modifier = Modifier.size(18.dp),
        )
        Text(
          text =
            selectedServer?.let {
              "${it.protocol.displayName} • ${it.transport.uppercase()} • ${it.security.uppercase()}"
            } ?: "No active profile",
          style = MaterialTheme.typography.labelMedium,
          color = SlateTextSecondary,
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(
          imageVector = Icons.Outlined.Speed,
          contentDescription = null,
          tint = ElectricCyan,
          modifier = Modifier.size(16.dp),
        )
        Text(
          text =
            coreDelayMs?.let { "${it}ms" }
              ?: selectedServer?.latencyMs?.let { "${it}ms" }
              ?: "-- ms",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }
  }
}

@Composable
private fun TelemetryCard(
  label: String,
  primaryValue: String,
  secondaryValue: String,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(16.dp),
    color = ObsidianSurfaceElevated,
    border = BorderStroke(1.dp, ObsidianBorder),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Box(
          modifier =
            Modifier
              .size(24.dp)
              .clip(RoundedCornerShape(7.dp))
              .background(accent.copy(alpha = 0.14f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(14.dp),
          )
        }
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          color = SlateTextSecondary,
        )
      }
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = primaryValue,
        style = MaterialTheme.typography.titleMedium,
        fontFamily = JetBrainsMonoFontFamily,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = secondaryValue,
        style = MaterialTheme.typography.labelSmall,
        color = SlateTextMuted,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun ImportLinkDialog(
  onDismiss: () -> Unit,
  onImport: (uri: String, name: String?) -> Unit,
) {
  var uriInput by rememberSaveable { mutableStateOf("") }
  var nameInput by rememberSaveable { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = ObsidianSurfaceElevated,
    titleContentColor = MaterialTheme.colorScheme.onSurface,
    textContentColor = SlateTextSecondary,
    title = {
      Text(
        text = "Import VLESS / VMess Link",
        style = MaterialTheme.typography.titleLarge,
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = "Paste a vless:// or vmess:// configuration link to add it to your server dropdown.",
          style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedTextField(
          value = uriInput,
          onValueChange = { uriInput = it },
          label = { Text("VLESS or VMess URI") },
          placeholder = { Text("vless://... or vmess://...") },
          singleLine = false,
          maxLines = 4,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = ElectricCyan,
              unfocusedBorderColor = ObsidianBorder,
              focusedLabelColor = ElectricCyan,
              cursorColor = ElectricCyan,
            ),
          modifier = Modifier.fillMaxWidth().testTag("import_uri_input"),
        )
        OutlinedTextField(
          value = nameInput,
          onValueChange = { nameInput = it },
          label = { Text("Custom Name (Optional)") },
          singleLine = true,
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = ElectricCyan,
              unfocusedBorderColor = ObsidianBorder,
              focusedLabelColor = ElectricCyan,
              cursorColor = ElectricCyan,
            ),
          modifier = Modifier.fillMaxWidth().testTag("import_name_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onImport(uriInput.trim(), nameInput.trim().ifBlank { null }) },
        enabled = uriInput.trim().isNotEmpty(),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = ElectricCyan,
            contentColor = ObsidianBg,
          ),
        modifier = Modifier.testTag("confirm_import_button"),
      ) {
        Text("Import")
      }
    },
    dismissButton = {
      OutlinedButton(
        onClick = onDismiss,
        border = BorderStroke(1.dp, ObsidianBorder),
      ) {
        Text("Cancel", color = SlateTextSecondary)
      }
    },
  )
}

private fun formatDuration(totalSeconds: Long): String {
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
}

private fun formatRate(bytesPerSec: Long): String {
  return when {
    bytesPerSec < 1024L -> "$bytesPerSec B/s"
    bytesPerSec < 1024L * 1024L -> String.format(Locale.US, "%.1f KB/s", bytesPerSec / 1024.0)
    else -> String.format(Locale.US, "%.2f MB/s", bytesPerSec / (1024.0 * 1024.0))
  }
}

private fun formatBytes(bytes: Long): String {
  return when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
  }
}
