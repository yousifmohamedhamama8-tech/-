package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.DeviceDetailScreen
import com.example.ui.screens.DevicesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NetworkMonitorScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.strings.LocalStrings
import com.example.ui.theme.LocalNetControlColors
import com.example.ui.theme.NetControlTheme

enum class MainDestination(
    val routeId: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", Icons.Rounded.Home, Icons.Outlined.Home),
    DEVICES("devices", Icons.Rounded.Devices, Icons.Outlined.Devices),
    NOTIFICATIONS("notifications", Icons.Rounded.Notifications, Icons.Outlined.Notifications),
    MONITOR("network_monitor", Icons.Rounded.MonitorHeart, Icons.Outlined.MonitorHeart),
    SETTINGS("settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

@Composable
fun NetControlApp(
    viewModel: NetControlViewModel,
    initialDeviceMac: String? = null
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(MainDestination.HOME) }
    var selectedDeviceMac by rememberSaveable { mutableStateOf<String?>(initialDeviceMac) }

    LaunchedEffect(initialDeviceMac) {
        if (!initialDeviceMac.isNullOrBlank()) {
            selectedDeviceMac = initialDeviceMac
        }
    }

    NetControlTheme(language = uiState.preferences.language) {
        val strings = LocalStrings.current
        val semantic = LocalNetControlColors.current

        fun tabLabel(dest: MainDestination): String = when (dest) {
            MainDestination.HOME -> strings.navHome
            MainDestination.DEVICES -> strings.navDevices
            MainDestination.NOTIFICATIONS -> strings.navNotifications
            MainDestination.MONITOR -> strings.navMonitor
            MainDestination.SETTINGS -> strings.navSettings
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            val contentSlot: @Composable (Modifier) -> Unit = { contentModifier ->
                val detailMac = selectedDeviceMac
                if (detailMac != null) {
                    DeviceDetailScreen(
                        macAddress = detailMac,
                        uiState = uiState,
                        onBack = { selectedDeviceMac = null },
                        onApplySpeedLimit = { mac, ip, dl, ul ->
                            viewModel.applySpeedLimit(mac, ip, dl, ul)
                        },
                        onRemoveSpeedLimit = { mac, ip, ruleId ->
                            viewModel.removeSpeedLimit(mac, ip, ruleId)
                        },
                        onClearFeedback = { viewModel.clearSpeedControlFeedback() },
                        modifier = contentModifier
                    )
                } else {
                    when (currentTab) {
                        MainDestination.HOME -> HomeScreen(
                            uiState = uiState,
                            onSyncNow = viewModel::syncNow,
                            onOpenSettings = { currentTab = MainDestination.SETTINGS },
                            onOpenDevices = { currentTab = MainDestination.DEVICES },
                            onOpenNotifications = { currentTab = MainDestination.NOTIFICATIONS },
                            onOpenDeviceDetail = { mac -> selectedDeviceMac = mac },
                            modifier = contentModifier
                        )

                        MainDestination.DEVICES -> DevicesScreen(
                            uiState = uiState,
                            onSearchChange = viewModel::updateSearchQuery,
                            onFilterChange = viewModel::updateDeviceFilter,
                            onSyncNow = viewModel::syncNow,
                            onOpenSettings = { currentTab = MainDestination.SETTINGS },
                            onOpenDeviceDetail = { mac -> selectedDeviceMac = mac },
                            modifier = contentModifier
                        )

                        MainDestination.NOTIFICATIONS -> NotificationsScreen(
                            uiState = uiState,
                            onMarkRead = viewModel::markNotificationRead,
                            onMarkAllRead = viewModel::markAllNotificationsRead,
                            onClearAll = viewModel::clearNotifications,
                            onOpenDeviceDetail = { mac -> selectedDeviceMac = mac },
                            modifier = contentModifier
                        )

                        MainDestination.MONITOR -> NetworkMonitorScreen(
                            uiState = uiState,
                            onSyncNow = viewModel::syncNow,
                            onPollIntervalChange = viewModel::setPollIntervalSeconds,
                            modifier = contentModifier
                        )

                        MainDestination.SETTINGS -> SettingsScreen(
                            uiState = uiState,
                            onConnect = viewModel::connect,
                            onDisconnect = viewModel::disconnect,
                            onTestConnection = viewModel::testConnection,
                            onLanguageChange = viewModel::setLanguage,
                            onNotificationsToggle = viewModel::setNotificationsEnabled,
                            onBackgroundMonitorToggle = viewModel::setBackgroundMonitoringEnabled,
                            onClearData = viewModel::clearSavedCredentialsAndCache,
                            modifier = contentModifier
                        )
                    }
                }
            }

            if (useNavigationRail) {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            MainDestination.entries.forEach { dest ->
                                val selected = selectedDeviceMac == null && currentTab == dest
                                val label = tabLabel(dest)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        selectedDeviceMac = null
                                        currentTab = dest
                                    },
                                    icon = {
                                        NavDestinationIcon(
                                            dest = dest,
                                            selected = selected,
                                            label = label,
                                            unreadCount = uiState.unreadCount,
                                            badgeColor = semantic.connected
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                    ),
                                    modifier = Modifier.testTag("nav_${dest.routeId}")
                                )
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            contentSlot(Modifier.fillMaxSize())
                        }
                    }
                }
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (selectedDeviceMac == null) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface
                            ) {
                                MainDestination.entries.forEach { dest ->
                                    val selected = currentTab == dest
                                    val label = tabLabel(dest)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = dest },
                                        icon = {
                                            NavDestinationIcon(
                                                dest = dest,
                                                selected = selected,
                                                label = label,
                                                unreadCount = uiState.unreadCount,
                                                badgeColor = semantic.connected
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
                                        modifier = Modifier.testTag("nav_${dest.routeId}")
                                    )
                                }
                            }
                        }
                    }
                ) { innerPadding ->
                    contentSlot(
                        Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .let { mod ->
                                if (selectedDeviceMac != null) mod.statusBarsPadding() else mod
                            }
                    )
                }
            }
        }
    }
}

@Composable
private fun NavDestinationIcon(
    dest: MainDestination,
    selected: Boolean,
    label: String,
    unreadCount: Int,
    badgeColor: androidx.compose.ui.graphics.Color
) {
    val iconVector = if (selected) dest.selectedIcon else dest.unselectedIcon
    if (dest == MainDestination.NOTIFICATIONS && unreadCount > 0) {
        BadgedBox(
            badge = {
                Badge(containerColor = badgeColor) {
                    Text(text = if (unreadCount > 99) "99+" else unreadCount.toString())
                }
            }
        ) {
            Icon(imageVector = iconVector, contentDescription = label)
        }
    } else {
        Icon(imageVector = iconVector, contentDescription = label)
    }
}
