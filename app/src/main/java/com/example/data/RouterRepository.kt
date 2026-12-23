package com.example.data

import com.example.monitoring.NewDeviceNotifier
import com.example.router.ConnectionStatus
import com.example.router.ConnectionTestReport
import com.example.router.RouterAuthResult
import com.example.router.RouterCapabilities
import com.example.router.RouterConnectionConfig
import com.example.router.RouterDiscoveredDevice
import com.example.router.RouterFirmwareInfo
import com.example.router.SpeedControlResult
import com.example.router.ZteRouterClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class RouterSessionState(
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val routerHost: String = RouterConnectionConfig.DEFAULT_ROUTER_HOST,
    val firmwareInfo: RouterFirmwareInfo? = null,
    val capabilities: RouterCapabilities? = null,
    val lastSyncTimeMillis: Long? = null,
    val isSyncing: Boolean = false,
    val errorMessageEn: String? = null,
    val errorMessageAr: String? = null
)

/**
 * Single source of truth coordinating live ZTE ZXHN H108N router communication,
 * Room local persistence, encrypted credential storage, and deduplicated new-device alerts.
 */
class RouterRepository(
    private val routerClient: ZteRouterClient,
    private val database: NetControlDatabase,
    private val credentialStore: SecureCredentialStore,
    private val preferencesStore: AppPreferencesStore,
    private val notifier: NewDeviceNotifier
) {
    private val syncMutex = Mutex()

    private val _sessionState = MutableStateFlow(RouterSessionState())
    val sessionState: StateFlow<RouterSessionState> = _sessionState.asStateFlow()

    val savedConfigFlow: Flow<RouterConnectionConfig> = credentialStore.configFlow
    val hasSavedCredentialsFlow: Flow<Boolean> = credentialStore.hasSavedCredentialsFlow
    val appPreferencesFlow: Flow<AppPreferences> = preferencesStore.preferencesFlow

    val devicesFlow: Flow<List<DeviceEntity>> = database.deviceDao().observeAllDevices()
    val notificationsFlow: Flow<List<NotificationEventEntity>> =
        database.notificationEventDao().observeAllEvents()
    val unreadNotificationsCountFlow: Flow<Int> =
        database.notificationEventDao().observeUnreadCount()
    val trafficSamplesFlow: Flow<List<TrafficSampleEntity>> =
        database.trafficSampleDao().observeRecentSamples(60)

    fun observeDevice(macAddress: String): Flow<DeviceEntity?> =
        database.deviceDao().observeDeviceByMac(macAddress)

    suspend fun connect(
        config: RouterConnectionConfig,
        saveCredentials: Boolean = true
    ): RouterAuthResult {
        _sessionState.value = _sessionState.value.copy(
            status = ConnectionStatus.CONNECTING,
            routerHost = config.host,
            errorMessageEn = null,
            errorMessageAr = null
        )

        val result = routerClient.connectAndInspect(config)
        when (result) {
            is RouterAuthResult.Success -> {
                if (saveCredentials) {
                    credentialStore.saveConfig(config)
                }
                _sessionState.value = RouterSessionState(
                    status = ConnectionStatus.CONNECTED,
                    routerHost = config.host,
                    firmwareInfo = result.firmwareInfo,
                    capabilities = result.capabilities,
                    lastSyncTimeMillis = _sessionState.value.lastSyncTimeMillis,
                    isSyncing = false
                )
                // Immediately fetch real devices & traffic stats after login
                syncNow()
            }

            is RouterAuthResult.InvalidCredentials -> {
                _sessionState.value = _sessionState.value.copy(
                    status = ConnectionStatus.AUTH_ERROR,
                    errorMessageEn = result.routerMessage ?: "Invalid router username or password.",
                    errorMessageAr = result.routerMessage ?: "اسم المستخدم أو كلمة المرور الخاصة بالراوتر غير صحيحة."
                )
            }

            is RouterAuthResult.LockedOut -> {
                _sessionState.value = _sessionState.value.copy(
                    status = ConnectionStatus.AUTH_ERROR,
                    errorMessageEn = result.routerMessage ?: "Router login temporarily locked. Wait and retry.",
                    errorMessageAr = result.routerMessage ?: "تم قفل تسجيل الدخول مؤقتاً في الراوتر. يرجى الانتظار ثم المحاولة."
                )
            }

            is RouterAuthResult.Timeout -> {
                _sessionState.value = _sessionState.value.copy(
                    status = ConnectionStatus.TIMEOUT,
                    errorMessageEn = "Connection timed out while contacting ${config.host}.",
                    errorMessageAr = "انتهت مهلة الاتصال بالراوتر ${config.host}."
                )
            }

            is RouterAuthResult.InvalidHost -> {
                _sessionState.value = _sessionState.value.copy(
                    status = ConnectionStatus.ERROR,
                    errorMessageEn = result.reason,
                    errorMessageAr = "عنوان IP غير صالح. استخدم عنوان الشبكة المحلية مثل 192.168.1.1."
                )
            }

            is RouterAuthResult.Unreachable -> {
                _sessionState.value = _sessionState.value.copy(
                    status = ConnectionStatus.UNREACHABLE,
                    errorMessageEn = "Cannot reach router at ${config.host}: ${result.reason}",
                    errorMessageAr = "تعذر الوصول إلى الراوتر على العنوان ${config.host}."
                )
            }

            is RouterAuthResult.Error -> {
                _sessionState.value = _sessionState.value.copy(
                    status = ConnectionStatus.ERROR,
                    errorMessageEn = result.reason,
                    errorMessageAr = "خطأ في الاتصال بالراوتر: ${result.reason}"
                )
            }
        }
        return result
    }

    suspend fun testConnection(config: RouterConnectionConfig): ConnectionTestReport {
        val report = routerClient.testConnection(config)
        if (report.authSucceeded && report.capabilities != null) {
            _sessionState.value = _sessionState.value.copy(
                status = ConnectionStatus.CONNECTED,
                routerHost = config.host,
                firmwareInfo = report.firmwareInfo,
                capabilities = report.capabilities,
                errorMessageEn = null,
                errorMessageAr = null
            )
        }
        return report
    }

    suspend fun disconnect() {
        routerClient.disconnect()
        _sessionState.value = _sessionState.value.copy(
            status = ConnectionStatus.DISCONNECTED,
            isSyncing = false,
            errorMessageEn = null,
            errorMessageAr = null
        )
    }

    /**
     * Synchronizes real connected devices and WAN traffic counters from the router,
     * detects newly connected devices without duplicating alerts, and updates Room.
     */
    suspend fun syncNow(): Boolean = syncMutex.withLock {
        if (!routerClient.isSessionActive()) return false

        _sessionState.value = _sessionState.value.copy(isSyncing = true)
        val now = System.currentTimeMillis()
        val prefs = preferencesStore.preferencesFlow.first()

        val devicesResult = routerClient.fetchDevices()
        if (devicesResult.isFailure) {
            val err = devicesResult.exceptionOrNull()?.message ?: "Sync failed"
            _sessionState.value = _sessionState.value.copy(
                status = ConnectionStatus.UNREACHABLE,
                isSyncing = false,
                errorMessageEn = "Router sync failed: $err",
                errorMessageAr = "فشل تحديث البيانات من الراوتر: $err"
            )
            return false
        }

        val discovered = devicesResult.getOrDefault(emptyList())
        val onlineCount = reconcileDevicesAndNotify(discovered, now, prefs)

        // Fetch real WAN traffic counters & DSL rates if supported
        val trafficResult = routerClient.fetchTrafficStats()
        trafficResult.getOrNull()?.let { snapshot ->
            val hasAnyMetric = snapshot.downloadMbps != null ||
                snapshot.uploadMbps != null ||
                snapshot.bytesReceived != null ||
                snapshot.bytesSent != null ||
                snapshot.dslDownstreamKbps != null

            if (hasAnyMetric) {
                database.trafficSampleDao().insertSample(
                    TrafficSampleEntity(
                        timestampMillis = snapshot.timestampMillis,
                        downloadMbps = snapshot.downloadMbps,
                        uploadMbps = snapshot.uploadMbps,
                        bytesReceived = snapshot.bytesReceived,
                        bytesSent = snapshot.bytesSent,
                        connectedDeviceCount = onlineCount,
                        dslDownstreamKbps = snapshot.dslDownstreamKbps,
                        dslUpstreamKbps = snapshot.dslUpstreamKbps
                    )
                )
                database.trafficSampleDao().trimOldSamples()
            }

            if (snapshot.wanIpAddress != null && _sessionState.value.firmwareInfo?.wanIpAddress == null) {
                _sessionState.value = _sessionState.value.copy(
                    firmwareInfo = _sessionState.value.firmwareInfo?.copy(wanIpAddress = snapshot.wanIpAddress)
                )
            }
        }

        _sessionState.value = _sessionState.value.copy(
            status = ConnectionStatus.CONNECTED,
            lastSyncTimeMillis = now,
            isSyncing = false,
            errorMessageEn = null,
            errorMessageAr = null
        )
        return true
    }

    /**
     * Used by WorkManager [com.example.monitoring.RouterMonitorWorker] to check for new devices
     * using saved encrypted credentials without waking the UI.
     */
    suspend fun runBackgroundCheckOnce() {
        val config = credentialStore.getConfig()
        if (config.username.isBlank() || config.password.isBlank()) return

        if (!routerClient.isSessionActive()) {
            val auth = routerClient.connectAndInspect(config)
            if (auth !is RouterAuthResult.Success) return
        }
        syncNow()
    }

    /**
     * Reconciles discovered devices against Room and emits deduplicated new-device alerts.
     * - First baseline sync on an empty DB records existing devices without alert flooding.
     * - Any brand-new MAC address OR previously-offline device returning online triggers one alert.
     */
    internal suspend fun reconcileDevicesAndNotify(
        discovered: List<RouterDiscoveredDevice>,
        nowMillis: Long,
        prefs: AppPreferences
    ): Int {
        val deviceDao = database.deviceDao()
        val notifDao = database.notificationEventDao()

        val existingList = deviceDao.getAllDevicesSnapshot()
        val existingByMac = existingList.associateBy { it.macAddress }
        val isFirstBaseline = existingList.isEmpty()

        val discoveredByMac = discovered.associateBy { it.macAddress }
        val updatedEntities = mutableListOf<DeviceEntity>()
        val newlyConnectedEvents = mutableListOf<NotificationEventEntity>()

        // Process currently discovered devices
        for (raw in discovered) {
            val prev = existingByMac[raw.macAddress]
            val isNewBrandDevice = prev == null
            val isReconnected = prev != null && !prev.isOnline && raw.isOnline

            val sessionId = when {
                prev == null -> nowMillis
                isReconnected -> nowMillis
                else -> prev.lastConnectionSessionId
            }

            val resolvedName = raw.hostname.ifBlank {
                prev?.name?.takeIf { it.isNotBlank() } ?: ""
            }

            val entity = DeviceEntity(
                macAddress = raw.macAddress,
                name = resolvedName,
                ipAddress = raw.ipAddress.ifBlank { prev?.ipAddress.orEmpty() },
                manufacturer = raw.manufacturer ?: prev?.manufacturer,
                isRandomizedMac = raw.isRandomizedMac,
                isOnline = raw.isOnline,
                connectionType = raw.connectionType.name,
                connectionDurationSeconds = raw.connectionDurationSeconds,
                firstDetectedAt = prev?.firstDetectedAt ?: nowMillis,
                lastSeenAt = if (raw.isOnline) nowMillis else (prev?.lastSeenAt ?: nowMillis),
                appliedDownloadLimitMbps = raw.appliedDownloadLimitMbps ?: prev?.appliedDownloadLimitMbps,
                appliedUploadLimitMbps = raw.appliedUploadLimitMbps ?: prev?.appliedUploadLimitMbps,
                qosRuleId = raw.qosRuleId ?: prev?.qosRuleId,
                speedLimitVerifiedAt = if (raw.appliedDownloadLimitMbps != null || raw.appliedUploadLimitMbps != null) {
                    nowMillis
                } else {
                    prev?.speedLimitVerifiedAt
                },
                lastConnectionSessionId = sessionId
            )
            updatedEntities += entity

            if (!isFirstBaseline && raw.isOnline && (isNewBrandDevice || isReconnected)) {
                val sessionKey = "${entity.macAddress}_$sessionId"
                newlyConnectedEvents += NotificationEventEntity(
                    macAddress = entity.macAddress,
                    ipAddress = entity.ipAddress,
                    deviceName = entity.name,
                    manufacturer = entity.manufacturer,
                    detectedAt = nowMillis,
                    isRead = false,
                    connectionSessionKey = sessionKey
                )
            }
        }

        // Mark previously online devices that are no longer reported by router as Offline
        for (prev in existingList) {
            if (!discoveredByMac.containsKey(prev.macAddress) && prev.isOnline) {
                updatedEntities += prev.copy(
                    isOnline = false,
                    connectionDurationSeconds = null
                )
            }
        }

        if (updatedEntities.isNotEmpty()) {
            deviceDao.upsertAll(updatedEntities)
        }

        // Persist & notify only if not already recorded (DB unique index enforces deduplication)
        for (event in newlyConnectedEvents) {
            val insertedId = notifDao.insertIfNew(event)
            if (insertedId != -1L && prefs.notificationsEnabled) {
                notifier.notifyNewDevice(event, prefs.language)
            }
        }

        return discovered.count { it.isOnline }
    }

    /**
     * Applies a real download/upload speed limit on the router and updates local Room state
     * ONLY after the router confirms and verifies the new rule.
     */
    suspend fun applySpeedLimit(
        macAddress: String,
        ipAddress: String,
        downloadMbps: Double?,
        uploadMbps: Double?
    ): SpeedControlResult {
        val result = routerClient.applyDeviceSpeedLimit(
            macAddress = macAddress,
            ipAddress = ipAddress,
            downloadMbps = downloadMbps,
            uploadMbps = uploadMbps
        )
        if (result is SpeedControlResult.VerifiedApplied) {
            database.deviceDao().updateVerifiedSpeedLimit(
                mac = result.macAddress,
                downloadMbps = result.downloadMbps,
                uploadMbps = result.uploadMbps,
                ruleId = result.ruleId,
                verifiedAt = System.currentTimeMillis()
            )
        } else if (result is SpeedControlResult.VerifiedRemoved) {
            database.deviceDao().updateVerifiedSpeedLimit(
                mac = result.macAddress,
                downloadMbps = null,
                uploadMbps = null,
                ruleId = null,
                verifiedAt = System.currentTimeMillis()
            )
        }
        return result
    }

    suspend fun removeSpeedLimit(
        macAddress: String,
        ipAddress: String,
        knownRuleId: String?
    ): SpeedControlResult {
        val result = routerClient.removeDeviceSpeedLimit(
            macAddress = macAddress,
            ipAddress = ipAddress,
            knownRuleId = knownRuleId
        )
        if (result is SpeedControlResult.VerifiedRemoved) {
            database.deviceDao().updateVerifiedSpeedLimit(
                mac = result.macAddress,
                downloadMbps = null,
                uploadMbps = null,
                ruleId = null,
                verifiedAt = System.currentTimeMillis()
            )
        }
        return result
    }

    suspend fun setLanguage(language: AppLanguage) = preferencesStore.setLanguage(language)
    suspend fun setNotificationsEnabled(enabled: Boolean) = preferencesStore.setNotificationsEnabled(enabled)
    suspend fun setBackgroundMonitoringEnabled(enabled: Boolean) =
        preferencesStore.setBackgroundMonitoringEnabled(enabled)
    suspend fun setForegroundPollIntervalSeconds(seconds: Int) =
        preferencesStore.setForegroundPollIntervalSeconds(seconds)

    suspend fun markNotificationRead(id: Long) = database.notificationEventDao().markRead(id)
    suspend fun markAllNotificationsRead() = database.notificationEventDao().markAllRead()
    suspend fun clearNotifications() = database.notificationEventDao().clearAll()

    suspend fun clearSavedCredentialsAndCache() {
        disconnect()
        credentialStore.clearCredentials()
        database.deviceDao().clearAll()
        database.notificationEventDao().clearAll()
        database.trafficSampleDao().clearAll()
    }
}
