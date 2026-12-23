package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.AppLanguage
import com.example.data.DeviceEntity
import com.example.router.ConnectionStatus
import com.example.router.DeviceConnectionType
import com.example.router.RouterCapabilities
import com.example.router.SpeedControlSupport
import com.example.ui.NetControlUiState
import com.example.ui.components.KeyValueRow
import com.example.ui.components.NetControlCard
import com.example.ui.strings.LocalStrings
import com.example.ui.theme.LocalNetControlColors
import com.example.ui.theme.MonoTextStyle
import java.util.Locale

@Composable
fun DeviceDetailScreen(
    macAddress: String,
    uiState: NetControlUiState,
    onBack: () -> Unit,
    onApplySpeedLimit: (mac: String, ip: String, downloadMbps: Double?, uploadMbps: Double?) -> Unit,
    onRemoveSpeedLimit: (mac: String, ip: String, ruleId: String?) -> Unit,
    onClearFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    DisposableEffect(macAddress) {
        onDispose { onClearFeedback() }
    }

    val strings = LocalStrings.current
    val semantic = LocalNetControlColors.current

    val device: DeviceEntity? = uiState.devices.firstOrNull {
        it.macAddress.equals(macAddress, ignoreCase = true)
    }
    val capabilities = uiState.session.capabilities
    val isConnected = uiState.session.status == ConnectionStatus.CONNECTED

    val speedSupport = capabilities?.speedControlSupport ?: SpeedControlSupport.UNKNOWN
    val isRateControlSupported = speedSupport == SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT ||
        speedSupport == SpeedControlSupport.PARTIAL_RATE_LIMIT

    var downloadText by rememberSaveable(macAddress, device?.appliedDownloadLimitMbps) {
        mutableStateOf(
            device?.appliedDownloadLimitMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "5.0"
        )
    }
    var uploadText by rememberSaveable(macAddress, device?.appliedUploadLimitMbps) {
        mutableStateOf(
            device?.appliedUploadLimitMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "2.0"
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }
    var showProbeReport by rememberSaveable { mutableStateOf(false) }

    val downloadSliderVal = downloadText.toFloatOrNull()?.coerceIn(0.5f, 100f) ?: 5f
    val uploadSliderVal = uploadText.toFloatOrNull()?.coerceIn(0.5f, 50f) ?: 2f

    val activeFeedback = uiState.speedControlFeedback?.takeIf {
        it.macAddress.equals(macAddress, ignoreCase = true)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 900.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("device_detail_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = strings.backLabel,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = device?.name?.ifBlank { strings.unknownDevice } ?: strings.deviceDetailsTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }

            if (device == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = strings.unavailable,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                return@Column
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Device Technical Identity Card
                item(key = "device_identity") {
                    NetControlCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = strings.deviceIdentitySection,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val statusColor = if (device.isOnline) semantic.connected else semantic.disconnected
                                Surface(
                                    color = statusColor.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(statusColor)
                                        )
                                        Text(
                                            text = if (device.isOnline) strings.onlineLabel else strings.offlineLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = statusColor
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            KeyValueRow(
                                label = strings.ipAddressLabel,
                                value = device.ipAddress.ifBlank { strings.unavailable },
                                monoValue = true,
                                valueColor = semantic.downloadAccent
                            )
                            HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.5f))
                            KeyValueRow(
                                label = strings.macAddressLabel,
                                value = device.macAddress,
                                monoValue = true
                            )
                            HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.5f))
                            KeyValueRow(
                                label = strings.manufacturerLabel,
                                value = when {
                                    !device.manufacturer.isNullOrBlank() -> device.manufacturer
                                    device.isRandomizedMac -> strings.randomizedMacLabel
                                    else -> strings.unknownManufacturer
                                }
                            )
                            HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.5f))
                            KeyValueRow(
                                label = strings.connectionTypeLabel,
                                value = when (device.connectionType) {
                                    DeviceConnectionType.WIFI.name -> strings.wifiLabel
                                    DeviceConnectionType.ETHERNET.name -> strings.ethernetLabel
                                    else -> strings.unavailable
                                }
                            )
                            HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.5f))
                            KeyValueRow(
                                label = strings.connectionDurationLabel,
                                value = strings.formatDuration(device.connectionDurationSeconds)
                            )
                            HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.5f))
                            KeyValueRow(
                                label = strings.firstDetectedLabel,
                                value = strings.formatTimestamp(device.firstDetectedAt)
                            )
                            HorizontalDivider(color = semantic.cardBorder.copy(alpha = 0.5f))
                            KeyValueRow(
                                label = strings.lastSeenLabel,
                                value = strings.formatTimestamp(device.lastSeenAt)
                            )
                        }
                    }
                }

                // 2. Honest Firmware Capability Inspection Card
                item(key = "firmware_capability_card") {
                    FirmwareCapabilityBanner(
                        capabilities = capabilities,
                        supportLevel = speedSupport,
                        expanded = showProbeReport,
                        onToggleExpand = { showProbeReport = !showProbeReport }
                    )
                }

                // 3. Individual Device Speed Control Card (Manual Download/Upload Mbps Only — NO Data Quotas)
                item(key = "speed_control_panel") {
                    NetControlCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(semantic.downloadAccent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Speed,
                                        contentDescription = strings.speedControlSection,
                                        tint = semantic.downloadAccent,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = strings.speedControlSection,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = strings.speedControlSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // Current Applied Verified Limit Status
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = MaterialTheme.shapes.medium,
                                border = BorderStroke(1.dp, semantic.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = strings.currentAppliedLimit,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val limitSummary = if (device.appliedDownloadLimitMbps == null &&
                                        device.appliedUploadLimitMbps == null
                                    ) {
                                        strings.unlimitedLabel
                                    } else {
                                        val dl = device.appliedDownloadLimitMbps?.let {
                                            "↓ ${String.format(Locale.US, "%.1f", it)}"
                                        } ?: "↓ ∞"
                                        val ul = device.appliedUploadLimitMbps?.let {
                                            "↑ ${String.format(Locale.US, "%.1f", it)}"
                                        } ?: "↑ ∞"
                                        "$dl / $ul Mbps"
                                    }
                                    Text(
                                        text = limitSummary,
                                        style = MonoTextStyle.copy(fontWeight = FontWeight.Bold),
                                        color = if (device.appliedDownloadLimitMbps != null || device.appliedUploadLimitMbps != null) {
                                            semantic.warning
                                        } else {
                                            semantic.connected
                                        },
                                        modifier = Modifier.testTag("current_applied_limit_value")
                                    )
                                }
                            }

                            // Download Limit Control (Editable Field + Slider)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = downloadText,
                                    onValueChange = {
                                        downloadText = it.filter { ch -> ch.isDigit() || ch == '.' }
                                        validationError = null
                                    },
                                    label = { Text(strings.downloadLimitLabel) },
                                    suffix = { Text(strings.mbpsUnit) },
                                    singleLine = true,
                                    enabled = !uiState.isApplyingSpeedLimit,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("download_limit_input")
                                )
                                Slider(
                                    value = downloadSliderVal,
                                    onValueChange = { value ->
                                        val rounded = (value * 2f).toInt() / 2f
                                        downloadText = String.format(Locale.US, "%.1f", rounded)
                                        validationError = null
                                    },
                                    valueRange = 0.5f..100f,
                                    enabled = !uiState.isApplyingSpeedLimit,
                                    colors = SliderDefaults.colors(
                                        thumbColor = semantic.downloadAccent,
                                        activeTrackColor = semantic.downloadAccent
                                    ),
                                    modifier = Modifier.testTag("download_limit_slider")
                                )
                            }

                            // Upload Limit Control (Editable Field + Slider)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = uploadText,
                                    onValueChange = {
                                        uploadText = it.filter { ch -> ch.isDigit() || ch == '.' }
                                        validationError = null
                                    },
                                    label = { Text(strings.uploadLimitLabel) },
                                    suffix = { Text(strings.mbpsUnit) },
                                    singleLine = true,
                                    enabled = !uiState.isApplyingSpeedLimit,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("upload_limit_input")
                                )
                                Slider(
                                    value = uploadSliderVal,
                                    onValueChange = { value ->
                                        val rounded = (value * 2f).toInt() / 2f
                                        uploadText = String.format(Locale.US, "%.1f", rounded)
                                        validationError = null
                                    },
                                    valueRange = 0.5f..50f,
                                    enabled = !uiState.isApplyingSpeedLimit,
                                    colors = SliderDefaults.colors(
                                        thumbColor = semantic.uploadAccent,
                                        activeTrackColor = semantic.uploadAccent
                                    ),
                                    modifier = Modifier.testTag("upload_limit_slider")
                                )
                            }

                            if (!isConnected) {
                                StatusInfoStrip(
                                    icon = Icons.Rounded.Info,
                                    text = strings.speedControlRequiresConnection,
                                    color = semantic.warning,
                                    containerColor = semantic.warningContainer
                                )
                            } else if (!isRateControlSupported) {
                                StatusInfoStrip(
                                    icon = Icons.Rounded.WarningAmber,
                                    text = strings.speedControlUnsupportedHint,
                                    color = semantic.warning,
                                    containerColor = semantic.warningContainer
                                )
                            }

                            validationError?.let { err ->
                                StatusInfoStrip(
                                    icon = Icons.Rounded.ErrorOutline,
                                    text = err,
                                    color = semantic.disconnected,
                                    containerColor = semantic.disconnectedContainer
                                )
                            }

                            // Honest Router Execution Feedback
                            activeFeedback?.let { fb ->
                                val msg = if (strings.language == AppLanguage.ARABIC) fb.messageAr else fb.messageEn
                                StatusInfoStrip(
                                    icon = if (fb.isSuccess) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                    text = msg,
                                    color = if (fb.isSuccess) semantic.connected else semantic.disconnected,
                                    containerColor = if (fb.isSuccess) semantic.connectedContainer else semantic.disconnectedContainer
                                )
                            }

                            // Apply Changes & Remove Limit Buttons
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val dl = downloadText.toDoubleOrNull()
                                        val ul = uploadText.toDoubleOrNull()
                                        if ((dl == null || dl <= 0.0) && (ul == null || ul <= 0.0)) {
                                            validationError = strings.invalidSpeedValue
                                        } else {
                                            validationError = null
                                            onApplySpeedLimit(
                                                device.macAddress,
                                                device.ipAddress,
                                                dl?.takeIf { it > 0.0 },
                                                ul?.takeIf { it > 0.0 }
                                            )
                                        }
                                    },
                                    enabled = isConnected && isRateControlSupported && !uiState.isApplyingSpeedLimit,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("apply_speed_limit_button")
                                ) {
                                    if (uiState.isApplyingSpeedLimit) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(text = strings.applyingToRouter)
                                    } else {
                                        Text(text = strings.applyChanges)
                                    }
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    validationError = null
                                    onRemoveSpeedLimit(
                                        device.macAddress,
                                        device.ipAddress,
                                        device.qosRuleId
                                    )
                                },
                                enabled = isConnected && isRateControlSupported && !uiState.isApplyingSpeedLimit,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = semantic.connected
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (isConnected && isRateControlSupported) {
                                        semantic.connected.copy(alpha = 0.6f)
                                    } else {
                                        semantic.cardBorder
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("remove_speed_limit_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.RemoveCircleOutline,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = strings.removeLimitUnlimited)
                            }

                            Text(
                                text = strings.noDataQuotaPolicyNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = semantic.mutedText
                            )
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun FirmwareCapabilityBanner(
    capabilities: RouterCapabilities?,
    supportLevel: SpeedControlSupport,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val strings = LocalStrings.current
    val semantic = LocalNetControlColors.current

    val (badgeText, accent, container, icon) = when (supportLevel) {
        SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT -> Quad(
            strings.capabilityFullBadge,
            semantic.connected,
            semantic.connectedContainer,
            Icons.Rounded.Verified
        )
        SpeedControlSupport.PARTIAL_RATE_LIMIT -> Quad(
            strings.capabilityPartialBadge,
            semantic.downloadAccent,
            MaterialTheme.colorScheme.primaryContainer,
            Icons.Rounded.Info
        )
        SpeedControlSupport.PRIORITY_QOS_ONLY -> Quad(
            strings.capabilityPriorityOnlyBadge,
            semantic.warning,
            semantic.warningContainer,
            Icons.Rounded.WarningAmber
        )
        SpeedControlSupport.UNSUPPORTED_BY_FIRMWARE -> Quad(
            strings.capabilityUnsupportedBadge,
            semantic.disconnected,
            semantic.disconnectedContainer,
            Icons.Rounded.ErrorOutline
        )
        SpeedControlSupport.UNKNOWN -> Quad(
            strings.capabilityUnknownBadge,
            semantic.mutedText,
            MaterialTheme.colorScheme.surfaceContainerHigh,
            Icons.Rounded.Info
        )
    }

    NetControlCard(
        containerColor = container.copy(alpha = 0.55f),
        borderColor = accent.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = badgeText,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.firmwareCapabilityTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = accent
                    )
                }
            }

            val summary = if (capabilities != null) {
                if (strings.language == AppLanguage.ARABIC) {
                    capabilities.speedControlSummaryAr
                } else {
                    capabilities.speedControlSummaryEn
                }
            } else {
                strings.speedControlRequiresConnection
            }

            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (capabilities != null && capabilities.probeResults.isNotEmpty()) {
                TextButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.testTag("toggle_endpoint_report_button")
                ) {
                    Text(text = if (expanded) strings.hideEndpointReport else strings.viewEndpointReport)
                }

                AnimatedVisibility(visible = expanded) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(10.dp)
                    ) {
                        capabilities.probeResults.forEach { probe ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = probe.path.substringAfter("nextpage="),
                                    style = MonoTextStyle,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (probe.available) "OK (${probe.httpCode})" else "N/A (${probe.httpCode})",
                                    style = MonoTextStyle,
                                    color = if (probe.available) semantic.connected else semantic.disconnected
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusInfoStrip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    color: androidx.compose.ui.graphics.Color,
    containerColor: androidx.compose.ui.graphics.Color
) {
    Surface(
        color = containerColor,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
