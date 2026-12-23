package com.example.router

/**
 * Configuration required to connect to a ZTE ZXHN H108N router on the local LAN.
 * Credentials are never hardcoded and must be entered by the user.
 */
data class RouterConnectionConfig(
    val host: String = DEFAULT_ROUTER_HOST,
    val port: Int = DEFAULT_ROUTER_PORT,
    val username: String = "",
    val password: String = "",
    val useHttps: Boolean = false
) {
    val baseUrl: String
        get() {
            val scheme = if (useHttps) "https" else "http"
            val defaultPort = if (useHttps) 443 else 80
            return if (port == defaultPort) "$scheme://$host" else "$scheme://$host:$port"
        }

    companion object {
        const val DEFAULT_ROUTER_HOST = "192.168.1.1"
        const val DEFAULT_ROUTER_PORT = 80
    }
}

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    AUTH_ERROR,
    UNREACHABLE,
    TIMEOUT,
    ERROR
}

enum class SpeedControlSupport {
    /**
     * Firmware exposes per-device traffic control / shaper supporting both
     * download and upload numeric rate limits (e.g. net_qos_traffictl_t.gch).
     */
    FULL_BIDIRECTIONAL_RATE_LIMIT,

    /**
     * Firmware exposes numeric rate limiting with constraints (e.g., IP-only matching
     * or single-direction shaping).
     */
    PARTIAL_RATE_LIMIT,

    /**
     * Firmware exposes QoS classification (priority queues such as High/Medium/Low)
     * without numeric per-device Mbps download/upload speed caps.
     * Common on ISP-customized ZTE ZXHN H108N builds.
     */
    PRIORITY_QOS_ONLY,

    /**
     * Router firmware does not expose any QoS or traffic-control endpoints,
     * or the current account lacks permission to access them.
     */
    UNSUPPORTED_BY_FIRMWARE,

    /** Router has not been inspected yet. */
    UNKNOWN
}

data class EndpointProbeResult(
    val path: String,
    val featureKey: String,
    val httpCode: Int,
    val available: Boolean,
    val detail: String
)

data class RouterFirmwareInfo(
    val modelName: String? = null,
    val hardwareVersion: String? = null,
    val softwareVersion: String? = null,
    val serialNumber: String? = null,
    val uptimeSeconds: Long? = null,
    val wanIpAddress: String? = null,
    val authMethodDetected: String? = null
)

data class RouterCapabilities(
    val inspectedAtMillis: Long = 0L,
    val supportsDeviceList: Boolean = false,
    val deviceListEndpoint: String? = null,
    val supportsWlanClientList: Boolean = false,
    val wlanEndpoint: String? = null,
    val supportsTrafficCounters: Boolean = false,
    val trafficEndpoint: String? = null,
    val supportsDslLineInfo: Boolean = false,
    val dslEndpoint: String? = null,
    val speedControlSupport: SpeedControlSupport = SpeedControlSupport.UNKNOWN,
    val speedControlEndpoint: String? = null,
    val speedControlSupportsMacMatch: Boolean = false,
    val speedControlSupportsIpMatch: Boolean = false,
    val speedControlUsesKbps: Boolean = true,
    val speedControlSummaryEn: String = "",
    val speedControlSummaryAr: String = "",
    val probeResults: List<EndpointProbeResult> = emptyList()
)

enum class DeviceConnectionType {
    WIFI,
    ETHERNET,
    UNKNOWN
}

data class RouterDiscoveredDevice(
    val macAddress: String,
    val ipAddress: String,
    val hostname: String,
    val manufacturer: String?,
    val isRandomizedMac: Boolean,
    val isOnline: Boolean,
    val connectionType: DeviceConnectionType,
    val connectionDurationSeconds: Long?,
    val appliedDownloadLimitMbps: Double? = null,
    val appliedUploadLimitMbps: Double? = null,
    val qosRuleId: String? = null
)

data class RouterQoSRule(
    val ruleId: String,
    val macAddress: String?,
    val ipAddress: String?,
    val downloadLimitMbps: Double?,
    val uploadLimitMbps: Double?,
    val enabled: Boolean
)

data class RouterTrafficSnapshot(
    val timestampMillis: Long,
    val bytesReceived: Long?,
    val bytesSent: Long?,
    val downloadMbps: Double?,
    val uploadMbps: Double?,
    val dslDownstreamKbps: Long? = null,
    val dslUpstreamKbps: Long? = null,
    val wanIpAddress: String? = null
)

sealed class RouterAuthResult {
    data class Success(
        val firmwareInfo: RouterFirmwareInfo,
        val capabilities: RouterCapabilities
    ) : RouterAuthResult()

    data class InvalidCredentials(val routerMessage: String?) : RouterAuthResult()
    data class LockedOut(val routerMessage: String?) : RouterAuthResult()
    data class Unreachable(val reason: String) : RouterAuthResult()
    data class Timeout(val reason: String) : RouterAuthResult()
    data class InvalidHost(val reason: String) : RouterAuthResult()
    data class Error(val reason: String) : RouterAuthResult()
}

sealed class SpeedControlResult {
    data class VerifiedApplied(
        val macAddress: String,
        val downloadMbps: Double?,
        val uploadMbps: Double?,
        val ruleId: String?
    ) : SpeedControlResult()

    data class VerifiedRemoved(
        val macAddress: String
    ) : SpeedControlResult()

    data class UnsupportedByFirmware(
        val supportLevel: SpeedControlSupport,
        val reasonEn: String,
        val reasonAr: String
    ) : SpeedControlResult()

    data class VerificationFailed(
        val reasonEn: String,
        val reasonAr: String
    ) : SpeedControlResult()

    data class RejectedByRouter(
        val routerMessage: String
    ) : SpeedControlResult()

    data class NetworkError(
        val message: String
    ) : SpeedControlResult()
}

data class ConnectionTestReport(
    val hostReachable: Boolean,
    val authSucceeded: Boolean,
    val latencyMs: Long?,
    val status: ConnectionStatus,
    val firmwareInfo: RouterFirmwareInfo?,
    val capabilities: RouterCapabilities?,
    val messageEn: String,
    val messageAr: String
)
