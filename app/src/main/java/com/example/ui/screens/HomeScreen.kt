package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.router.ConnectionStatus
import com.example.ui.NetControlUiState
import com.example.ui.components.DeviceListCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.NetControlCard
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.TelemetryMetricCard
import com.example.ui.components.TrafficAreaChart
import com.example.ui.strings.LocalStrings
import com.example.ui.theme.LocalNetControlColors
import com.example.ui.theme.MonoTextStyle

@Composable
fun HomeScreen(
    uiState: NetControlUiState,
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDevices: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenDeviceDetail: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val semantic = LocalNetControlColors.current
    val isConnected = uiState.session.status == ConnectionStatus.CONNECTED
    val latestTraffic = uiState.latestTrafficSample
    val previewDevices = uiState.devices.take(5)
    val recentNewDevices = uiState.notifications.take(3)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 900.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Hero Router Status Banner
            item(key = "hero_router_card") {
                RouterHeroCard(
                    uiState = uiState,
                    isConnected = isConnected,
                    onSyncNow = onSyncNow,
                    onOpenSettings = onOpenSettings
                )
            }

            // 2. Telemetry Summary Cards (Responsive 3-col on wide screens, 2+1 on compact)
            item(key = "telemetry_metrics") {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val isWide = maxWidth >= 540.dp
                    if (isWide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TelemetryMetricCard(
                                title = strings.connectedDevicesCount,
                                value = uiState.onlineDeviceCount.toString(),
                                unit = "/ ${uiState.devices.size}",
                                icon = Icons.Rounded.Devices,
                                accentColor = semantic.connected,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryMetricCard(
                                title = strings.downloadSpeed,
                                value = strings.formatSpeed(latestTraffic?.downloadMbps),
                                unit = strings.mbpsUnit,
                                icon = Icons.Rounded.ArrowDownward,
                                accentColor = semantic.downloadAccent,
                                modifier = Modifier.weight(1f)
                            )
                            TelemetryMetricCard(
                                title = strings.uploadSpeed,
                                value = strings.formatSpeed(latestTraffic?.uploadMbps),
                                unit = strings.mbpsUnit,
                                icon = Icons.Rounded.ArrowUpward,
                                accentColor = semantic.uploadAccent,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            TelemetryMetricCard(
                                title = strings.connectedDevicesCount,
                                value = uiState.onlineDeviceCount.toString(),
                                unit = "/ ${uiState.devices.size}",
                                icon = Icons.Rounded.Devices,
                                accentColor = semantic.connected,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TelemetryMetricCard(
                                    title = strings.downloadSpeed,
                                    value = strings.formatSpeed(latestTraffic?.downloadMbps),
                                    unit = strings.mbpsUnit,
                                    icon = Icons.Rounded.ArrowDownward,
                                    accentColor = semantic.downloadAccent,
                                    modifier = Modifier.weight(1f)
                                )
                                TelemetryMetricCard(
                                    title = strings.uploadSpeed,
                                    value = strings.formatSpeed(latestTraffic?.uploadMbps),
                                    unit = strings.mbpsUnit,
                                    icon = Icons.Rounded.ArrowUpward,
                                    accentColor = semantic.uploadAccent,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Disconnected Call-to-Action when not yet connected
            if (!isConnected && uiState.devices.isEmpty()) {
                item(key = "disconnected_cta") {
                    EmptyStateCard(
                        icon = Icons.Rounded.Router,
                        title = strings.homeDisconnectedTitle,
                        description = strings.homeDisconnectedDesc
                    ) {
                        Button(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("home_configure_router_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = strings.configureRouterCta)
                        }
                    }
                }
            }

            // 4. Network Activity Chart
            item(key = "network_activity_card") {
                NetControlCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = strings.networkActivity,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TrafficAreaChart(
                            samples = uiState.trafficSamples,
                            chartHeight = 148.dp
                        )
                    }
                }
            }

            // 5. Newly Connected Devices Section
            item(key = "newly_connected_section") {
                NetControlCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = strings.newlyConnectedDevices,
                                    tint = semantic.connected,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = strings.newlyConnectedDevices,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            TextButton(
                                onClick = onOpenNotifications,
                                modifier = Modifier.testTag("home_view_alerts_button")
                            ) {
                                Text(text = strings.viewAll)
                            }
                        }

                        if (recentNewDevices.isEmpty()) {
                            Text(
                                text = strings.noNewDevicesRecently,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            recentNewDevices.forEach { alert ->
                                Surface(
                                    onClick = { onOpenDeviceDetail(alert.macAddress) },
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = MaterialTheme.shapes.medium,
                                    border = BorderStroke(1.dp, semantic.cardBorder.copy(alpha = 0.7f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = alert.deviceName.ifBlank { strings.unknownDevice },
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${alert.ipAddress.ifBlank { "-" }} • ${alert.macAddress}",
                                                style = MonoTextStyle,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = strings.formatTimestamp(alert.detectedAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = semantic.connected
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Connected Devices Preview List
            if (previewDevices.isNotEmpty()) {
                item(key = "preview_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.connectedDevicesPreview,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(
                            onClick = onOpenDevices,
                            modifier = Modifier.testTag("home_view_all_devices_button")
                        ) {
                            Text(text = strings.viewAll)
                        }
                    }
                }

                items(previewDevices, key = { it.macAddress }) { device ->
                    DeviceListCard(
                        device = device,
                        onClick = { onOpenDeviceDetail(device.macAddress) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun RouterHeroCard(
    uiState: NetControlUiState,
    isConnected: Boolean,
    onSyncNow: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val strings = LocalStrings.current
    val semantic = LocalNetControlColors.current
    val session = uiState.session

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            1.dp,
            if (isConnected) semantic.connected.copy(alpha = 0.45f) else semantic.cardBorder
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_router_hero_1798035576857),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                alpha = 0.34f
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                Color.Transparent
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = strings.appBrand,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = session.firmwareInfo?.modelName ?: strings.routerModelBadge,
                            style = MonoTextStyle,
                            color = semantic.downloadAccent
                        )
                    }
                    StatusPillBadge(status = session.status)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${strings.routerIpLabel}: ${session.routerHost}",
                            style = MonoTextStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${strings.lastSync}: ${strings.formatTimestamp(session.lastSyncTimeMillis)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (isConnected) {
                        FilledTonalButton(
                            onClick = onSyncNow,
                            enabled = !session.isSyncing,
                            modifier = Modifier.testTag("home_sync_button"),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = semantic.connectedContainer,
                                contentColor = semantic.connected
                            )
                        ) {
                            if (session.isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = semantic.connected
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = strings.syncNow,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = if (session.isSyncing) strings.syncing else strings.syncNow)
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.testTag("home_open_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = strings.navSettings,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = strings.connectButton)
                        }
                    }
                }

                val errorMsg = if (strings.language == com.example.data.AppLanguage.ARABIC) {
                    session.errorMessageAr
                } else {
                    session.errorMessageEn
                }
                if (!errorMsg.isNullOrBlank()) {
                    Surface(
                        color = semantic.disconnectedContainer,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, semantic.disconnected.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.disconnected,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}
