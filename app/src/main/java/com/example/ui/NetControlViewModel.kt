package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AppLanguage
import com.example.data.AppPreferences
import com.example.data.DeviceEntity
import com.example.data.NotificationEventEntity
import com.example.data.RouterRepository
import com.example.data.RouterSessionState
import com.example.data.TrafficSampleEntity
import com.example.monitoring.BackgroundMonitorScheduler
import com.example.router.ConnectionStatus
import com.example.router.ConnectionTestReport
import com.example.router.RouterConnectionConfig
import com.example.router.SpeedControlResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class DeviceFilter {
    ALL,
    ONLINE,
    OFFLINE,
    LIMITED
}

data class SpeedControlFeedback(
    val macAddress: String,
    val isSuccess: Boolean,
    val messageEn: String,
    val messageAr: String
)

data class NetControlUiState(
    val session: RouterSessionState = RouterSessionState(),
    val devices: List<DeviceEntity> = emptyList(),
    val notifications: List<NotificationEventEntity> = emptyList(),
    val unreadCount: Int = 0,
    val trafficSamples: List<TrafficSampleEntity> = emptyList(),
    val savedConfig: RouterConnectionConfig = RouterConnectionConfig(),
    val preferences: AppPreferences = AppPreferences(),
    val searchQuery: String = "",
    val deviceFilter: DeviceFilter = DeviceFilter.ALL,
    val isTestingConnection: Boolean = false,
    val connectionTestReport: ConnectionTestReport? = null,
    val isApplyingSpeedLimit: Boolean = false,
    val speedControlFeedback: SpeedControlFeedback? = null
) {
    val onlineDeviceCount: Int
        get() = devices.count { it.isOnline }

    val latestTrafficSample: TrafficSampleEntity?
        get() = trafficSamples.firstOrNull()

    val filteredDevices: List<DeviceEntity>
        get() {
            val q = searchQuery.trim().lowercase()
            return devices.filter { dev ->
                val matchesFilter = when (deviceFilter) {
                    DeviceFilter.ALL -> true
                    DeviceFilter.ONLINE -> dev.isOnline
                    DeviceFilter.OFFLINE -> !dev.isOnline
                    DeviceFilter.LIMITED ->
                        dev.appliedDownloadLimitMbps != null || dev.appliedUploadLimitMbps != null
                }
                val matchesQuery = q.isEmpty() ||
                    dev.name.lowercase().contains(q) ||
                    dev.ipAddress.lowercase().contains(q) ||
                    dev.macAddress.lowercase().contains(q) ||
                    (dev.manufacturer?.lowercase()?.contains(q) == true)
                matchesFilter && matchesQuery
            }
        }
}

class NetControlViewModel(
    private val repository: RouterRepository,
    private val backgroundScheduler: BackgroundMonitorScheduler
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val deviceFilter = MutableStateFlow(DeviceFilter.ALL)
    private val isTestingConnection = MutableStateFlow(false)
    private val connectionTestReport = MutableStateFlow<ConnectionTestReport?>(null)
    private val isApplyingSpeedLimit = MutableStateFlow(false)
    private val speedControlFeedback = MutableStateFlow<SpeedControlFeedback?>(null)

    private var foregroundPollingJob: Job? = null

    private data class CoreDataBundle(
        val session: RouterSessionState,
        val devices: List<DeviceEntity>,
        val notifications: List<NotificationEventEntity>,
        val unreadCount: Int,
        val trafficSamples: List<TrafficSampleEntity>
    )

    private data class SettingsBundle(
        val savedConfig: RouterConnectionConfig,
        val preferences: AppPreferences,
        val searchQuery: String,
        val deviceFilter: DeviceFilter
    )

    private data class ActionBundle(
        val isTesting: Boolean,
        val testReport: ConnectionTestReport?,
        val isApplyingSpeed: Boolean,
        val speedFeedback: SpeedControlFeedback?
    )

    private val coreFlow = combine(
        repository.sessionState,
        repository.devicesFlow,
        repository.notificationsFlow,
        repository.unreadNotificationsCountFlow,
        repository.trafficSamplesFlow
    ) { session, devices, notifications, unread, samples ->
        CoreDataBundle(session, devices, notifications, unread, samples)
    }

    private val settingsFlow = combine(
        repository.savedConfigFlow,
        repository.appPreferencesFlow,
        searchQuery,
        deviceFilter
    ) { config, prefs, query, filter ->
        SettingsBundle(config, prefs, query, filter)
    }

    private val actionFlow = combine(
        isTestingConnection,
        connectionTestReport,
        isApplyingSpeedLimit,
        speedControlFeedback
    ) { testing, report, applying, feedback ->
        ActionBundle(testing, report, applying, feedback)
    }

    val uiState: StateFlow<NetControlUiState> = combine(
        coreFlow,
        settingsFlow,
        actionFlow
    ) { core, settings, actions ->
        NetControlUiState(
            session = core.session,
            devices = core.devices,
            notifications = core.notifications,
            unreadCount = core.unreadCount,
            trafficSamples = core.trafficSamples,
            savedConfig = settings.savedConfig,
            preferences = settings.preferences,
            searchQuery = settings.searchQuery,
            deviceFilter = settings.deviceFilter,
            isTestingConnection = actions.isTesting,
            connectionTestReport = actions.testReport,
            isApplyingSpeedLimit = actions.isApplyingSpeed,
            speedControlFeedback = actions.speedFeedback
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = NetControlUiState()
    )

    fun setForegroundActive(active: Boolean) {
        if (active) {
            startForegroundPollingIfConnected()
        } else {
            foregroundPollingJob?.cancel()
            foregroundPollingJob = null
        }
    }

    fun connect(config: RouterConnectionConfig) {
        viewModelScope.launch {
            connectionTestReport.value = null
            repository.connect(config, saveCredentials = true)
            startForegroundPollingIfConnected()
        }
    }

    fun disconnect() {
        foregroundPollingJob?.cancel()
        foregroundPollingJob = null
        viewModelScope.launch {
            repository.disconnect()
        }
    }

    fun testConnection(config: RouterConnectionConfig) {
        viewModelScope.launch {
            isTestingConnection.value = true
            connectionTestReport.value = null
            val report = repository.testConnection(config)
            connectionTestReport.value = report
            isTestingConnection.value = false
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            repository.syncNow()
        }
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun updateDeviceFilter(filter: DeviceFilter) {
        deviceFilter.value = filter
    }

    fun clearSpeedControlFeedback() {
        speedControlFeedback.value = null
    }

    fun applySpeedLimit(
        macAddress: String,
        ipAddress: String,
        downloadMbps: Double?,
        uploadMbps: Double?
    ) {
        viewModelScope.launch {
            isApplyingSpeedLimit.value = true
            speedControlFeedback.value = null
            val result = repository.applySpeedLimit(
                macAddress = macAddress,
                ipAddress = ipAddress,
                downloadMbps = downloadMbps,
                uploadMbps = uploadMbps
            )
            speedControlFeedback.value = mapSpeedResultToFeedback(macAddress, result)
            isApplyingSpeedLimit.value = false
        }
    }

    fun removeSpeedLimit(macAddress: String, ipAddress: String, knownRuleId: String?) {
        viewModelScope.launch {
            isApplyingSpeedLimit.value = true
            speedControlFeedback.value = null
            val result = repository.removeSpeedLimit(
                macAddress = macAddress,
                ipAddress = ipAddress,
                knownRuleId = knownRuleId
            )
            speedControlFeedback.value = mapSpeedResultToFeedback(macAddress, result)
            isApplyingSpeedLimit.value = false
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { repository.setLanguage(language) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setNotificationsEnabled(enabled) }
    }

    fun setBackgroundMonitoringEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setBackgroundMonitoringEnabled(enabled)
            backgroundScheduler.setEnabled(enabled)
        }
    }

    fun setPollIntervalSeconds(seconds: Int) {
        viewModelScope.launch {
            repository.setForegroundPollIntervalSeconds(seconds)
            startForegroundPollingIfConnected()
        }
    }

    fun markNotificationRead(id: Long) {
        viewModelScope.launch { repository.markNotificationRead(id) }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch { repository.markAllNotificationsRead() }
    }

    fun clearNotifications() {
        viewModelScope.launch { repository.clearNotifications() }
    }

    fun clearSavedCredentialsAndCache() {
        foregroundPollingJob?.cancel()
        foregroundPollingJob = null
        viewModelScope.launch {
            backgroundScheduler.setEnabled(false)
            repository.setBackgroundMonitoringEnabled(false)
            repository.clearSavedCredentialsAndCache()
            connectionTestReport.value = null
        }
    }

    private fun startForegroundPollingIfConnected() {
        foregroundPollingJob?.cancel()
        foregroundPollingJob = viewModelScope.launch {
            while (isActive) {
                val intervalSec = uiState.value.preferences.foregroundPollIntervalSeconds.coerceIn(5, 60)
                delay(intervalSec * 1000L)
                if (repository.sessionState.value.status == ConnectionStatus.CONNECTED) {
                    repository.syncNow()
                }
            }
        }
    }

    private fun mapSpeedResultToFeedback(
        macAddress: String,
        result: SpeedControlResult
    ): SpeedControlFeedback = when (result) {
        is SpeedControlResult.VerifiedApplied -> SpeedControlFeedback(
            macAddress = macAddress,
            isSuccess = true,
            messageEn = "Verified on router: Download ${result.downloadMbps?.let { "%.1f Mbps".format(it) } ?: "Unlimited"}, Upload ${result.uploadMbps?.let { "%.1f Mbps".format(it) } ?: "Unlimited"}.",
            messageAr = "تم التطبيق والتحقق من الراوتر: التحميل ${result.downloadMbps?.let { "%.1f Mbps".format(it) } ?: "غير محدود"}، الرفع ${result.uploadMbps?.let { "%.1f Mbps".format(it) } ?: "غير محدود"}."
        )

        is SpeedControlResult.VerifiedRemoved -> SpeedControlFeedback(
            macAddress = macAddress,
            isSuccess = true,
            messageEn = "Verified on router: Speed limit removed (Unlimited).",
            messageAr = "تم التحقق من الراوتر: تمت إزالة حد السرعة (غير محدود)."
        )

        is SpeedControlResult.UnsupportedByFirmware -> SpeedControlFeedback(
            macAddress = macAddress,
            isSuccess = false,
            messageEn = result.reasonEn,
            messageAr = result.reasonAr
        )

        is SpeedControlResult.VerificationFailed -> SpeedControlFeedback(
            macAddress = macAddress,
            isSuccess = false,
            messageEn = result.reasonEn,
            messageAr = result.reasonAr
        )

        is SpeedControlResult.RejectedByRouter -> SpeedControlFeedback(
            macAddress = macAddress,
            isSuccess = false,
            messageEn = "Router rejected speed configuration: ${result.routerMessage}",
            messageAr = "رفض الراوتر تطبيق الإعدادات: ${result.routerMessage}"
        )

        is SpeedControlResult.NetworkError -> SpeedControlFeedback(
            macAddress = macAddress,
            isSuccess = false,
            messageEn = "Communication error: ${result.message}",
            messageAr = "تعذر الاتصال بالراوتر: ${result.message}"
        )
    }

    class Factory(
        private val repository: RouterRepository,
        private val backgroundScheduler: BackgroundMonitorScheduler
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return NetControlViewModel(repository, backgroundScheduler) as T
        }
    }
}
