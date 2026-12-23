package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.router.ConnectionStatus
import com.example.ui.NetControlUiState
import com.example.ui.components.KeyValueRow
import com.example.ui.components.NetControlCard
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.TelemetryMetricCard
import com.example.ui.components.TrafficAreaChart
import com.example.ui.strings.LocalStrings
import com.example.ui.theme.LocalNetControlColors

@Composable
fun NetworkMonitorScreen(
    uiState: NetControlUiState,
    onSyncNow: () -> Unit,
    onPollIntervalChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    val semantic = LocalNetControlColors.current
    val isConnected = uiState.session.status == ConnectionStatus.CONNECTED
    val latest = uiState.latestTrafficSample
    val caps = uiState.session.capabilities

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
            // Header + Status + Manual Sync
            item(key = "monitor_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = strings.monitorTitle,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${strings.lastSync}: ${strings.formatTimestamp(uiState.session.lastSyncTimeMillis)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPillBadge(status = uiState.session.status)
                }
            }

            // Live Download / Upload Speed Cards
            item(key = "live_speeds") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TelemetryMetricCard(
                        title = strings.downloadSpeed,
                        value = strings.formatSpeed(latest?.downloadMbps),
                        unit = strings.mbpsUnit,
                        icon = Icons.Rounded.ArrowDownward,
                        accentColor = semantic.downloadAccent,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryMetricCard(
                        title = strings.uploadSpeed,
                        value = strings.formatSpeed(latest?.uploadMbps),
                        unit = strings.mbpsUnit,
                        icon = Icons.Rounded.ArrowUpward,
                        accentColor = semantic.uploadAccent,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Connected Devices + Sync action
            item(key = "monitor_devices_and_sync") {
                NetControlCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Devices,
                                contentDescription = strings.connectedDevicesCount,
                                tint = semantic.connected
                            )
                            Column {
                                Text(
                                    text = strings.connectedDevicesCount,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${uiState.onlineDeviceCount} ${strings.onlineLabel} (${uiState.devices.size} ${strings.filterAll})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        FilledTonalButton(
                            onClick = onSyncNow,
                            enabled = isConnected && !uiState.session.isSyncing,
                            modifier = Modifier.testTag("monitor_sync_button")
                        ) {
                            if (uiState.session.isSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = strings.syncNow,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = strings.syncNow)
                        }
                    }
                }
            }

            // Network Activity History Chart
            item(key = "monitor_chart") {
                NetControlCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = strings.trafficHistoryChart,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TrafficAreaChart(
                            samples = uiState.trafficSamples,
                            chartHeight = 200.dp
                        )
                        if (caps != null && !caps.supportsTrafficCounters) {
                            Text(
                                text = strings.countersUnavailableNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.warning
                            )
                        }
                    }
                }
            }

            // Real Router WAN Counters & DSL Sync Rates
            item(key = "wan_and_dsl_stats") {
                NetControlCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = strings.dslLineRates,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        KeyValueRow(
                            label = strings.wanIpLabel,
                            value = uiState.session.firmwareInfo?.wanIpAddress ?: strings.unavailable,
                            monoValue = true,
                            valueColor = semantic.downloadAccent
                        )
                        HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.5f))
                        KeyValueRow(
                            label = strings.dslDownstream,
                            value = latest?.dslDownstreamKbps?.let { "$it ${strings.kbpsUnit}" }
                                ?: strings.unavailable,
                            monoValue = true
                        )
                        HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.5f))
                        KeyValueRow(
                            label = strings.dslUpstream,
                            value = latest?.dslUpstreamKbps?.let { "$it ${strings.kbpsUnit}" }
                                ?: strings.unavailable,
                            monoValue = true
                        )
                        HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.5f))
                        KeyValueRow(
                            label = strings.totalReceived,
                            value = strings.formatBytes(latest?.bytesReceived),
                            monoValue = true
                        )
                        HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.5f))
                        KeyValueRow(
                            label = strings.totalSent,
                            value = strings.formatBytes(latest?.bytesSent),
                            monoValue = true
                        )
                    }
                }
            }

            // Foreground Poll Interval Selector
            item(key = "poll_interval_card") {
                NetControlCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = strings.pollIntervalLabel,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(5, 10, 15, 30).forEach { seconds ->
                                FilterChip(
                                    selected = uiState.preferences.foregroundPollIntervalSeconds == seconds,
                                    onClick = { onPollIntervalChange(seconds) },
                                    label = { Text("$seconds ${strings.secondsUnit}") },
                                    modifier = Modifier.testTag("poll_interval_${seconds}s")
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}
