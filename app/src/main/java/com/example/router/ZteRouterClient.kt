package com.example.router

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Real HTTP/GCH protocol client for ZTE ZXHN H108N routers.
 *
 * - Authenticates against the router's actual web management interface (supporting both
 *   SHA-256 challenge-nonce and standard token-based ZTE `.gch` login forms).
 * - Probes the connected router's actual management endpoints after login to determine
 *   which capabilities (device list, WLAN list, WAN traffic counters, DSL sync rates,
 *   and per-device numeric rate limits) are supported by its firmware build.
 * - Verifies every speed-limit write by re-fetching active QoS rules from the router.
 * - Never fabricates device records, speeds, or success responses.
 */
class ZteRouterClient(
    private val allowLoopbackForTesting: Boolean = false,
    connectTimeoutSeconds: Long = 8L,
    readTimeoutSeconds: Long = 10L
) {

    private class InMemorySessionCookieJar : CookieJar {
        private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val hostCookies = store.getOrPut(url.host) { mutableListOf() }
            synchronized(hostCookies) {
                for (cookie in cookies) {
                    hostCookies.removeAll { it.name == cookie.name }
                    if (cookie.value.isNotEmpty()) {
                        hostCookies.add(cookie)
                    }
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val hostCookies = store[url.host] ?: return emptyList()
            val now = System.currentTimeMillis()
            synchronized(hostCookies) {
                hostCookies.removeAll { it.expiresAt < now }
                return hostCookies.toList()
            }
        }

        fun clear() = store.clear()
    }

    private val cookieJar = InMemorySessionCookieJar()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
        .writeTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()

    @Volatile
    private var activeConfig: RouterConnectionConfig? = null

    @Volatile
    private var activeCapabilities: RouterCapabilities? = null

    @Volatile
    private var activeQoSInspection: ZteHtmlParser.QoSPageInspection? = null

    @Volatile
    private var lastTrafficSnapshot: RouterTrafficSnapshot? = null

    fun currentCapabilities(): RouterCapabilities? = activeCapabilities

    fun isSessionActive(): Boolean = activeConfig != null && activeCapabilities != null

    /**
     * Authenticates with the ZTE ZXHN H108N router and probes its actual management
     * endpoints to build an honest firmware & capability report.
     */
    suspend fun connectAndInspect(config: RouterConnectionConfig): RouterAuthResult =
        withContext(Dispatchers.IO) {
            val hostCheck = RouterHostValidator.validate(
                rawInput = if (config.port != 80 && config.port != 443) "${config.host}:${config.port}" else config.host,
                useHttps = config.useHttps,
                allowLoopbackForTesting = allowLoopbackForTesting
            )
            val validHost = when (hostCheck) {
                is RouterHostValidator.ValidationResult.Valid -> hostCheck
                is RouterHostValidator.ValidationResult.Invalid ->
                    return@withContext RouterAuthResult.InvalidHost(hostCheck.reasonEn)
            }

            val normalizedConfig = config.copy(host = validHost.normalizedHost, port = validHost.port)
            cookieJar.clear()
            lastTrafficSnapshot = null

            try {
                // Step 1: Fetch login page to inspect form tokens & hash algorithm
                val loginPageResp = getRaw(normalizedConfig, "/")
                if (loginPageResp.code !in 200..399) {
                    return@withContext RouterAuthResult.Unreachable("HTTP ${loginPageResp.code}")
                }

                var inspection = ZteHtmlParser.inspectLoginPage(loginPageResp.body)
                if (!inspection.isAlreadyAuthenticated && inspection.loginToken == null) {
                    val altLogin = runCatching { getRaw(normalizedConfig, "/login.gch") }.getOrNull()
                    if (altLogin != null && altLogin.code in 200..299 && altLogin.body.isNotBlank()) {
                        inspection = ZteHtmlParser.inspectLoginPage(altLogin.body)
                    }
                }

                val authMethod: String
                if (!inspection.isAlreadyAuthenticated) {
                    val nonce = inspection.randomNonce
                    val passwordPayload = if (inspection.usesSha256) {
                        authMethod = if (nonce != null) "SHA-256 + Nonce" else "SHA-256"
                        ZteHtmlParser.sha256Hex(normalizedConfig.password + (nonce ?: ""))
                    } else {
                        authMethod = "ZTE Form Token"
                        normalizedConfig.password
                    }

                    val formBuilder = FormBody.Builder()
                        .add("Username", normalizedConfig.username)
                        .add("Password", passwordPayload)
                        .add("action", "login")
                        .add("frashnum", "")

                    inspection.loginToken?.let { formBuilder.add("Frm_Logintoken", it) }
                    inspection.loginCheckToken?.let { formBuilder.add("Frm_Loginchecktoken", it) }
                    nonce?.let { formBuilder.add("LoginRandomNum", it) }

                    val postTarget = inspection.formAction
                        ?.takeIf { it.isNotBlank() && !it.startsWith("http", true) }
                        ?.let { if (it.startsWith("/")) it else "/$it" }
                        ?: "/"

                    val postResp = postForm(normalizedConfig, postTarget, formBuilder.build())
                    val postInspection = ZteHtmlParser.inspectLoginPage(postResp.body)

                    if (postInspection.isLockedOut) {
                        return@withContext RouterAuthResult.LockedOut(postInspection.errorMessage)
                    }

                    // Verify authentication against a protected ZTE page (do not trust HTTP 200 alone)
                    val verifyPage = getRaw(
                        normalizedConfig,
                        "/getpage.gch?pid=1002&nextpage=status_dev_info_t.gch"
                    )
                    val authVerified = ZteHtmlParser.isValidZteContentPage(verifyPage.code, verifyPage.body)

                    if (!authVerified) {
                        val altVerify = runCatching { getRaw(normalizedConfig, "/template.gch") }.getOrNull()
                        val altVerified = altVerify != null &&
                            ZteHtmlParser.isValidZteContentPage(altVerify.code, altVerify.body)
                        if (!altVerified) {
                            return@withContext RouterAuthResult.InvalidCredentials(
                                postInspection.errorMessage
                            )
                        }
                    }
                } else {
                    authMethod = "Active Session"
                }

                // Step 2: Inspect actual firmware info & supported capabilities
                val (firmwareInfo, capabilities, qosInspection) = inspectRouterCapabilities(
                    normalizedConfig,
                    authMethod
                )

                activeConfig = normalizedConfig
                activeCapabilities = capabilities
                activeQoSInspection = qosInspection

                RouterAuthResult.Success(
                    firmwareInfo = firmwareInfo,
                    capabilities = capabilities
                )
            } catch (e: SocketTimeoutException) {
                RouterAuthResult.Timeout(e.message ?: "Connection timed out")
            } catch (e: ConnectException) {
                RouterAuthResult.Unreachable(e.message ?: "Router refused connection")
            } catch (e: UnknownHostException) {
                RouterAuthResult.Unreachable(e.message ?: "Router host unreachable")
            } catch (e: IOException) {
                RouterAuthResult.Unreachable(e.message ?: "Network I/O error")
            } catch (e: Exception) {
                RouterAuthResult.Error(e.message ?: "Unexpected router error")
            }
        }

    /**
     * Runs a live reachability, authentication, and firmware capability diagnostic test
     * without leaving fake data behind.
     */
    suspend fun testConnection(config: RouterConnectionConfig): ConnectionTestReport =
        withContext(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            val result = connectAndInspect(config)
            val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(1L)

            when (result) {
                is RouterAuthResult.Success -> ConnectionTestReport(
                    hostReachable = true,
                    authSucceeded = true,
                    latencyMs = elapsed,
                    status = ConnectionStatus.CONNECTED,
                    firmwareInfo = result.firmwareInfo,
                    capabilities = result.capabilities,
                    messageEn = "Connected to ${result.firmwareInfo.modelName ?: "ZTE Router"} (${elapsed} ms). ${result.capabilities.speedControlSummaryEn}",
                    messageAr = "تم الاتصال بالراوتر ${result.firmwareInfo.modelName ?: "ZTE"} خلال $elapsed مللي ثانية. ${result.capabilities.speedControlSummaryAr}"
                )

                is RouterAuthResult.InvalidCredentials -> ConnectionTestReport(
                    hostReachable = true,
                    authSucceeded = false,
                    latencyMs = elapsed,
                    status = ConnectionStatus.AUTH_ERROR,
                    firmwareInfo = null,
                    capabilities = null,
                    messageEn = result.routerMessage ?: "Router reached, but username or password was rejected.",
                    messageAr = result.routerMessage ?: "تم الوصول إلى الراوتر، لكن اسم المستخدم أو كلمة المرور غير صحيحة."
                )

                is RouterAuthResult.LockedOut -> ConnectionTestReport(
                    hostReachable = true,
                    authSucceeded = false,
                    latencyMs = elapsed,
                    status = ConnectionStatus.AUTH_ERROR,
                    firmwareInfo = null,
                    capabilities = null,
                    messageEn = result.routerMessage ?: "Router login is temporarily locked after repeated failed attempts.",
                    messageAr = result.routerMessage ?: "تم قفل تسجيل الدخول مؤقتاً بسبب محاولات فاشلة متكررة."
                )

                is RouterAuthResult.Timeout -> ConnectionTestReport(
                    hostReachable = false,
                    authSucceeded = false,
                    latencyMs = elapsed,
                    status = ConnectionStatus.TIMEOUT,
                    firmwareInfo = null,
                    capabilities = null,
                    messageEn = "Connection timed out. Confirm your phone is on the router's Wi-Fi and IP ${config.host} is correct.",
                    messageAr = "انتهت مهلة الاتصال. تأكد من اتصالك بشبكة Wi-Fi الخاصة بالراوتر وصحة العنوان ${config.host}."
                )

                is RouterAuthResult.InvalidHost -> ConnectionTestReport(
                    hostReachable = false,
                    authSucceeded = false,
                    latencyMs = null,
                    status = ConnectionStatus.ERROR,
                    firmwareInfo = null,
                    capabilities = null,
                    messageEn = result.reason,
                    messageAr = "عنوان الراوتر غير صالح. يُسمح فقط بعناوين الشبكة المحلية الخاصة."
                )

                is RouterAuthResult.Unreachable -> ConnectionTestReport(
                    hostReachable = false,
                    authSucceeded = false,
                    latencyMs = elapsed,
                    status = ConnectionStatus.UNREACHABLE,
                    firmwareInfo = null,
                    capabilities = null,
                    messageEn = "Router unreachable at ${config.host}: ${result.reason}",
                    messageAr = "تعذر الوصول إلى الراوتر على العنوان ${config.host}: ${result.reason}"
                )

                is RouterAuthResult.Error -> ConnectionTestReport(
                    hostReachable = false,
                    authSucceeded = false,
                    latencyMs = elapsed,
                    status = ConnectionStatus.ERROR,
                    firmwareInfo = null,
                    capabilities = null,
                    messageEn = result.reason,
                    messageAr = "حدث خطأ أثناء الاتصال: ${result.reason}"
                )
            }
        }

    /**
     * Fetches real connected devices from the authenticated ZTE ZXHN H108N router by querying
     * its discovered DHCP/LAN and WLAN endpoints, and merges any verified QoS speed rules.
     */
    suspend fun fetchDevices(): Result<List<RouterDiscoveredDevice>> = withContext(Dispatchers.IO) {
        val config = activeConfig ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        val caps = activeCapabilities ?: return@withContext Result.failure(IllegalStateException("Router not inspected"))

        try {
            val mergedByMac = LinkedHashMap<String, RouterDiscoveredDevice>()

            // 1. Primary LAN / DHCP client table
            val dhcpPath = caps.deviceListEndpoint
            if (dhcpPath != null) {
                val resp = getWithSessionRetry(config, dhcpPath)
                if (ZteHtmlParser.isValidZteContentPage(resp.code, resp.body)) {
                    ZteHtmlParser.parseConnectedDevices(resp.body, DeviceConnectionType.ETHERNET)
                        .forEach { dev -> mergedByMac[dev.macAddress] = dev }
                }
            }

            // 2. WLAN associated wireless clients (enriches Wi-Fi status & catches static-IP Wi-Fi devices)
            val wlanPath = caps.wlanEndpoint
            if (wlanPath != null) {
                val resp = getWithSessionRetry(config, wlanPath)
                if (ZteHtmlParser.isValidZteContentPage(resp.code, resp.body)) {
                    ZteHtmlParser.parseConnectedDevices(resp.body, DeviceConnectionType.WIFI)
                        .forEach { wifiDev ->
                            val existing = mergedByMac[wifiDev.macAddress]
                            if (existing != null) {
                                mergedByMac[wifiDev.macAddress] = existing.copy(
                                    ipAddress = existing.ipAddress.ifBlank { wifiDev.ipAddress },
                                    hostname = existing.hostname.ifBlank { wifiDev.hostname },
                                    isOnline = existing.isOnline || wifiDev.isOnline,
                                    connectionType = DeviceConnectionType.WIFI,
                                    connectionDurationSeconds = wifiDev.connectionDurationSeconds
                                        ?: existing.connectionDurationSeconds
                                )
                            } else {
                                mergedByMac[wifiDev.macAddress] = wifiDev
                            }
                        }
                }
            }

            // 3. Merge active QoS rate limits directly from router if supported
            val qosPath = caps.speedControlEndpoint
            if (qosPath != null &&
                (caps.speedControlSupport == SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT ||
                    caps.speedControlSupport == SpeedControlSupport.PARTIAL_RATE_LIMIT)
            ) {
                val qosResp = runCatching { getWithSessionRetry(config, qosPath) }.getOrNull()
                if (qosResp != null && ZteHtmlParser.isValidZteContentPage(qosResp.code, qosResp.body)) {
                    val qosInspection = ZteHtmlParser.inspectQoSPage(qosResp.body)
                    activeQoSInspection = qosInspection
                    for (rule in qosInspection.existingRules.filter { it.enabled }) {
                        val targetKey = mergedByMac.values.firstOrNull { dev ->
                            (rule.macAddress != null && dev.macAddress.equals(rule.macAddress, ignoreCase = true)) ||
                                (rule.ipAddress != null && dev.ipAddress == rule.ipAddress)
                        }?.macAddress
                        if (targetKey != null) {
                            val current = mergedByMac[targetKey]!!
                            mergedByMac[targetKey] = current.copy(
                                appliedDownloadLimitMbps = rule.downloadLimitMbps,
                                appliedUploadLimitMbps = rule.uploadLimitMbps,
                                qosRuleId = rule.ruleId
                            )
                        }
                    }
                }
            }

            Result.success(mergedByMac.values.toList())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches real WAN byte counters & DSL sync rates and calculates live Mbps from real counter deltas.
     */
    suspend fun fetchTrafficStats(): Result<RouterTrafficSnapshot> = withContext(Dispatchers.IO) {
        val config = activeConfig ?: return@withContext Result.failure(IllegalStateException("Not connected"))
        val caps = activeCapabilities ?: return@withContext Result.failure(IllegalStateException("Router not inspected"))

        try {
            val wanHtml = caps.trafficEndpoint?.let { path ->
                val resp = getWithSessionRetry(config, path)
                if (ZteHtmlParser.isValidZteContentPage(resp.code, resp.body)) resp.body else null
            }

            val dslHtml = caps.dslEndpoint?.let { path ->
                val resp = runCatching { getWithSessionRetry(config, path) }.getOrNull()
                if (resp != null && ZteHtmlParser.isValidZteContentPage(resp.code, resp.body)) resp.body else null
            }

            val now = System.currentTimeMillis()
            val snapshot = ZteHtmlParser.parseTrafficStats(
                wanHtml = wanHtml,
                dslHtml = dslHtml,
                nowMillis = now,
                previousSnapshot = lastTrafficSnapshot
            )
            lastTrafficSnapshot = snapshot
            Result.success(snapshot)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Applies a real download/upload speed limit to a specific device on the router's QoS / Traffic Control
     * interface and immediately verifies by re-reading the router's live rules that the change took effect.
     */
    suspend fun applyDeviceSpeedLimit(
        macAddress: String,
        ipAddress: String,
        downloadMbps: Double?,
        uploadMbps: Double?
    ): SpeedControlResult = withContext(Dispatchers.IO) {
        val config = activeConfig
            ?: return@withContext SpeedControlResult.NetworkError("Router is not connected.")
        val caps = activeCapabilities
            ?: return@withContext SpeedControlResult.NetworkError("Router capabilities have not been inspected.")

        if (caps.speedControlSupport != SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT &&
            caps.speedControlSupport != SpeedControlSupport.PARTIAL_RATE_LIMIT
        ) {
            return@withContext SpeedControlResult.UnsupportedByFirmware(
                supportLevel = caps.speedControlSupport,
                reasonEn = caps.speedControlSummaryEn,
                reasonAr = caps.speedControlSummaryAr
            )
        }

        val qosPath = caps.speedControlEndpoint
            ?: return@withContext SpeedControlResult.UnsupportedByFirmware(
                supportLevel = SpeedControlSupport.UNSUPPORTED_BY_FIRMWARE,
                reasonEn = "No traffic control endpoint was found on this router.",
                reasonAr = "لم يتم العثور على صفحة التحكم في السرعة على هذا الراوتر."
            )

        if ((downloadMbps == null || downloadMbps <= 0.0) && (uploadMbps == null || uploadMbps <= 0.0)) {
            return@withContext removeDeviceSpeedLimit(macAddress, ipAddress, null)
        }

        val normalizedMac = OuiVendorLookup.normalizeMac(macAddress)

        try {
            // Step 1: Fetch live QoS page to get fresh session token & existing rules
            val livePage = getWithSessionRetry(config, qosPath)
            if (!ZteHtmlParser.isValidZteContentPage(livePage.code, livePage.body)) {
                return@withContext SpeedControlResult.RejectedByRouter("QoS page unavailable (HTTP ${livePage.code}).")
            }

            val qosSpec = ZteHtmlParser.inspectQoSPage(livePage.body)
            activeQoSInspection = qosSpec

            val existingRule = qosSpec.existingRules.firstOrNull { rule ->
                (rule.macAddress != null && rule.macAddress.equals(normalizedMac, ignoreCase = true)) ||
                    (rule.ipAddress != null && ipAddress.isNotBlank() && rule.ipAddress == ipAddress)
            }

            val downValue = downloadMbps?.takeIf { it > 0.0 }?.let {
                if (qosSpec.usesKbps) (it * 1000.0).roundToInt().toString() else "%.2f".format(it)
            } ?: "0"

            val upValue = uploadMbps?.takeIf { it > 0.0 }?.let {
                if (qosSpec.usesKbps) (it * 1000.0).roundToInt().toString() else "%.2f".format(it)
            } ?: "0"

            val form = FormBody.Builder()
                .add("IF_ACTION", if (existingRule != null) "apply" else "new")
                .add("Enable", "1")
                .add("RuleEnable", "1")

            existingRule?.let { form.add("IF_INDEX", it.ruleId) }
            qosSpec.sessionToken?.let { form.add("_SESSION_TOKEN", it) }

            if (qosSpec.macFieldName != null) {
                form.add(qosSpec.macFieldName, normalizedMac)
            }
            if (qosSpec.ipFieldName != null && ipAddress.isNotBlank()) {
                form.add(qosSpec.ipFieldName, ipAddress)
            }
            if (qosSpec.downloadFieldName != null) {
                form.add(qosSpec.downloadFieldName, downValue)
            }
            if (qosSpec.uploadFieldName != null) {
                form.add(qosSpec.uploadFieldName, upValue)
            }

            // Step 2: Submit real configuration write to router
            val writeResp = postForm(config, qosPath, form.build())
            if (writeResp.code !in 200..399) {
                return@withContext SpeedControlResult.RejectedByRouter("Router returned HTTP ${writeResp.code}")
            }

            // Step 3: Mandatory Post-Write Verification — re-fetch rules from router
            val verifyPage = getWithSessionRetry(config, qosPath)
            if (!ZteHtmlParser.isValidZteContentPage(verifyPage.code, verifyPage.body)) {
                return@withContext SpeedControlResult.VerificationFailed(
                    reasonEn = "Could not re-read router QoS table to confirm whether the limit was saved.",
                    reasonAr = "تعذر إعادة قراءة جدول QoS من الراوتر للتحقق من حفظ حد السرعة."
                )
            }

            val verifiedSpec = ZteHtmlParser.inspectQoSPage(verifyPage.body)
            val matchedRule = verifiedSpec.existingRules.firstOrNull { rule ->
                rule.enabled && (
                    (rule.macAddress != null && rule.macAddress.equals(normalizedMac, ignoreCase = true)) ||
                        (rule.ipAddress != null && ipAddress.isNotBlank() && rule.ipAddress == ipAddress)
                    )
            }

            if (matchedRule == null) {
                return@withContext SpeedControlResult.VerificationFailed(
                    reasonEn = "Router accepted the HTTP request, but the new speed rule did not appear in the router's active QoS table.",
                    reasonAr = "استجاب الراوتر للطلب، لكن قاعدة تحديد السرعة لم تظهر في جدول QoS الفعلي بالراوتر."
                )
            }

            val downMatches = downloadMbps == null || downloadMbps <= 0.0 ||
                (matchedRule.downloadLimitMbps != null && abs(matchedRule.downloadLimitMbps - downloadMbps) <= 0.15)
            val upMatches = uploadMbps == null || uploadMbps <= 0.0 || qosSpec.uploadFieldName == null ||
                (matchedRule.uploadLimitMbps != null && abs(matchedRule.uploadLimitMbps - uploadMbps) <= 0.15)

            if (!downMatches || !upMatches) {
                return@withContext SpeedControlResult.VerificationFailed(
                    reasonEn = "Router rule values (DL: ${matchedRule.downloadLimitMbps ?: "-"} / UL: ${matchedRule.uploadLimitMbps ?: "-"} Mbps) did not match requested limits.",
                    reasonAr = "القيم المحفوظة في الراوتر لا تطابق حدود السرعة المطلوبة."
                )
            }

            SpeedControlResult.VerifiedApplied(
                macAddress = normalizedMac,
                downloadMbps = matchedRule.downloadLimitMbps,
                uploadMbps = matchedRule.uploadLimitMbps,
                ruleId = matchedRule.ruleId
            )
        } catch (e: Exception) {
            SpeedControlResult.NetworkError(e.message ?: "Failed to communicate with router")
        }
    }

    /**
     * Removes an active per-device speed limit (sets Unlimited) on the router and verifies removal.
     */
    suspend fun removeDeviceSpeedLimit(
        macAddress: String,
        ipAddress: String,
        knownRuleId: String?
    ): SpeedControlResult = withContext(Dispatchers.IO) {
        val config = activeConfig
            ?: return@withContext SpeedControlResult.NetworkError("Router is not connected.")
        val caps = activeCapabilities
            ?: return@withContext SpeedControlResult.NetworkError("Router capabilities have not been inspected.")

        if (caps.speedControlSupport != SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT &&
            caps.speedControlSupport != SpeedControlSupport.PARTIAL_RATE_LIMIT
        ) {
            return@withContext SpeedControlResult.UnsupportedByFirmware(
                supportLevel = caps.speedControlSupport,
                reasonEn = caps.speedControlSummaryEn,
                reasonAr = caps.speedControlSummaryAr
            )
        }

        val qosPath = caps.speedControlEndpoint
            ?: return@withContext SpeedControlResult.UnsupportedByFirmware(
                supportLevel = SpeedControlSupport.UNSUPPORTED_BY_FIRMWARE,
                reasonEn = "No traffic control endpoint was found on this router.",
                reasonAr = "لم يتم العثور على صفحة التحكم في السرعة على هذا الراوتر."
            )

        val normalizedMac = OuiVendorLookup.normalizeMac(macAddress)

        try {
            val livePage = getWithSessionRetry(config, qosPath)
            if (!ZteHtmlParser.isValidZteContentPage(livePage.code, livePage.body)) {
                return@withContext SpeedControlResult.RejectedByRouter("QoS page unavailable (HTTP ${livePage.code}).")
            }

            val qosSpec = ZteHtmlParser.inspectQoSPage(livePage.body)
            val targetRule = qosSpec.existingRules.firstOrNull { rule ->
                (knownRuleId != null && rule.ruleId == knownRuleId) ||
                    (rule.macAddress != null && rule.macAddress.equals(normalizedMac, ignoreCase = true)) ||
                    (rule.ipAddress != null && ipAddress.isNotBlank() && rule.ipAddress == ipAddress)
            }

            if (targetRule == null) {
                return@withContext SpeedControlResult.VerifiedRemoved(normalizedMac)
            }

            val form = FormBody.Builder()
                .add("IF_ACTION", "delete")
                .add("IF_INDEX", targetRule.ruleId)

            qosSpec.sessionToken?.let { form.add("_SESSION_TOKEN", it) }

            val delResp = postForm(config, qosPath, form.build())
            if (delResp.code !in 200..399) {
                return@withContext SpeedControlResult.RejectedByRouter("Router rejected delete (HTTP ${delResp.code})")
            }

            // Re-fetch and verify rule is gone
            val verifyPage = getWithSessionRetry(config, qosPath)
            val verifiedSpec = ZteHtmlParser.inspectQoSPage(verifyPage.body)
            val stillExists = verifiedSpec.existingRules.any { rule ->
                rule.enabled && (
                    (rule.macAddress != null && rule.macAddress.equals(normalizedMac, ignoreCase = true)) ||
                        (rule.ipAddress != null && ipAddress.isNotBlank() && rule.ipAddress == ipAddress)
                    )
            }

            if (stillExists) {
                return@withContext SpeedControlResult.VerificationFailed(
                    reasonEn = "Router still reports an active speed limit rule for this device after deletion.",
                    reasonAr = "لا يزال الراوتر يعرض قاعدة تحديد سرعة نشطة لهذا الجهاز بعد محاولة الحذف."
                )
            }

            SpeedControlResult.VerifiedRemoved(normalizedMac)
        } catch (e: Exception) {
            SpeedControlResult.NetworkError(e.message ?: "Failed to remove speed limit")
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        val config = activeConfig
        if (config != null) {
            runCatching {
                val form = FormBody.Builder().add("logout", "1").build()
                postForm(config, "/getpage.gch?pid=1002&nextpage=logout.gch", form)
            }
        }
        activeConfig = null
        activeCapabilities = null
        activeQoSInspection = null
        lastTrafficSnapshot = null
        cookieJar.clear()
    }

    private fun inspectRouterCapabilities(
        config: RouterConnectionConfig,
        authMethod: String
    ): Triple<RouterFirmwareInfo, RouterCapabilities, ZteHtmlParser.QoSPageInspection?> {
        val probeResults = mutableListOf<EndpointProbeResult>()

        // 1. Device / Firmware Info
        var firmwareInfo = RouterFirmwareInfo(authMethodDetected = authMethod)
        for (path in DEV_INFO_ENDPOINTS) {
            val resp = safeGet(config, path)
            val ok = ZteHtmlParser.isValidZteContentPage(resp.code, resp.body)
            probeResults += EndpointProbeResult(path, "device_info", resp.code, ok, if (ok) "Detected firmware info" else "Unavailable")
            if (ok) {
                firmwareInfo = ZteHtmlParser.parseDeviceInfo(resp.body, authMethod)
                break
            }
        }

        // 2. LAN / DHCP Connected Devices
        var deviceListEndpoint: String? = null
        for (path in DHCP_LAN_ENDPOINTS) {
            val resp = safeGet(config, path)
            val ok = ZteHtmlParser.isValidZteContentPage(resp.code, resp.body)
            probeResults += EndpointProbeResult(path, "lan_dhcp_devices", resp.code, ok, if (ok) "Supported" else "Unavailable")
            if (ok) {
                deviceListEndpoint = path
                break
            }
        }

        // 3. WLAN Associated Devices
        var wlanEndpoint: String? = null
        for (path in WLAN_CLIENT_ENDPOINTS) {
            val resp = safeGet(config, path)
            val ok = ZteHtmlParser.isValidZteContentPage(resp.code, resp.body)
            probeResults += EndpointProbeResult(path, "wlan_clients", resp.code, ok, if (ok) "Supported" else "Unavailable")
            if (ok) {
                wlanEndpoint = path
                break
            }
        }

        // 4. WAN Traffic Byte Counters
        var trafficEndpoint: String? = null
        for (path in WAN_TRAFFIC_ENDPOINTS) {
            val resp = safeGet(config, path)
            val ok = ZteHtmlParser.isValidZteContentPage(resp.code, resp.body)
            val parsed = if (ok) ZteHtmlParser.parseTrafficStats(resp.body, null, System.currentTimeMillis(), null) else null
            val hasCounters = ok && (parsed?.bytesReceived != null || parsed?.bytesSent != null)
            probeResults += EndpointProbeResult(
                path,
                "wan_traffic",
                resp.code,
                hasCounters,
                if (hasCounters) "Byte counters available" else if (ok) "Page loaded without byte counters" else "Unavailable"
            )
            if (hasCounters) {
                trafficEndpoint = path
                if (firmwareInfo.wanIpAddress == null && parsed != null && parsed.wanIpAddress != null) {
                    firmwareInfo = firmwareInfo.copy(wanIpAddress = parsed.wanIpAddress)
                }
                break
            }
        }

        // 5. DSL Line Info
        var dslEndpoint: String? = null
        for (path in DSL_INFO_ENDPOINTS) {
            val resp = safeGet(config, path)
            val ok = ZteHtmlParser.isValidZteContentPage(resp.code, resp.body)
            probeResults += EndpointProbeResult(path, "dsl_info", resp.code, ok, if (ok) "Supported" else "Unavailable")
            if (ok) {
                dslEndpoint = path
                break
            }
        }

        // 6. Per-Device Speed Control / QoS Traffic Control Probing
        var bestQoSLevel = SpeedControlSupport.UNSUPPORTED_BY_FIRMWARE
        var bestQoSEndpoint: String? = null
        var bestQoSInspection: ZteHtmlParser.QoSPageInspection? = null

        for (path in QOS_CONTROL_ENDPOINTS) {
            val resp = safeGet(config, path)
            val ok = ZteHtmlParser.isValidZteContentPage(resp.code, resp.body)
            if (!ok) {
                probeResults += EndpointProbeResult(path, "qos_speed_control", resp.code, false, "Unavailable")
                continue
            }
            val qosInspection = ZteHtmlParser.inspectQoSPage(resp.body)
            probeResults += EndpointProbeResult(
                path,
                "qos_speed_control",
                resp.code,
                qosInspection.supportLevel == SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT ||
                    qosInspection.supportLevel == SpeedControlSupport.PARTIAL_RATE_LIMIT,
                qosInspection.detailNote
            )

            if (qosPriorityRank(qosInspection.supportLevel) > qosPriorityRank(bestQoSLevel)) {
                bestQoSLevel = qosInspection.supportLevel
                bestQoSEndpoint = path
                bestQoSInspection = qosInspection
            }
            if (bestQoSLevel == SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT) break
        }

        val (summaryEn, summaryAr) = buildSpeedControlSummary(bestQoSLevel, bestQoSInspection)

        val capabilities = RouterCapabilities(
            inspectedAtMillis = System.currentTimeMillis(),
            supportsDeviceList = deviceListEndpoint != null || wlanEndpoint != null,
            deviceListEndpoint = deviceListEndpoint,
            supportsWlanClientList = wlanEndpoint != null,
            wlanEndpoint = wlanEndpoint,
            supportsTrafficCounters = trafficEndpoint != null,
            trafficEndpoint = trafficEndpoint,
            supportsDslLineInfo = dslEndpoint != null,
            dslEndpoint = dslEndpoint,
            speedControlSupport = bestQoSLevel,
            speedControlEndpoint = bestQoSEndpoint,
            speedControlSupportsMacMatch = bestQoSInspection?.supportsMacMatch == true,
            speedControlSupportsIpMatch = bestQoSInspection?.supportsIpMatch == true,
            speedControlUsesKbps = bestQoSInspection?.usesKbps ?: true,
            speedControlSummaryEn = summaryEn,
            speedControlSummaryAr = summaryAr,
            probeResults = probeResults
        )

        return Triple(firmwareInfo, capabilities, bestQoSInspection)
    }

    private fun buildSpeedControlSummary(
        level: SpeedControlSupport,
        inspection: ZteHtmlParser.QoSPageInspection?
    ): Pair<String, String> = when (level) {
        SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT -> {
            val matcherEn = when {
                inspection?.supportsMacMatch == true && inspection.supportsIpMatch -> "MAC & IP"
                inspection?.supportsMacMatch == true -> "MAC address"
                else -> "IP address"
            }
            val matcherAr = when {
                inspection?.supportsMacMatch == true && inspection.supportsIpMatch -> "عنوان MAC و IP"
                inspection?.supportsMacMatch == true -> "عنوان MAC"
                else -> "عنوان IP"
            }
            "Per-device Download & Upload speed limits supported via router Traffic Control ($matcherEn)." to
                "يدعم هذا الإصدار تحديد سرعة التحميل والرفع لكل جهاز فعلياً عبر الراوتر ($matcherAr)."
        }

        SpeedControlSupport.PARTIAL_RATE_LIMIT ->
            "Firmware supports partial numeric rate limiting only (single direction or limited matcher)." to
                "يدعم هذا الإصدار تحديد سرعة جزئي فقط (اتجاه واحد أو تطابق محدود)."

        SpeedControlSupport.PRIORITY_QOS_ONLY ->
            "This ZXHN H108N firmware supports QoS priority queues only — it does not expose numeric Mbps download/upload speed caps per device." to
                "إصدار النظام المثبت على راوتر ZXHN H108N يدعم أولويات QoS فقط ولا يوفر تحديد سرعة رقمية (Mbps) لكل جهاز."

        SpeedControlSupport.UNSUPPORTED_BY_FIRMWARE ->
            "Per-device speed control / QoS traffic shaping is not exposed by this ZTE ZXHN H108N firmware build." to
                "التحكم في سرعة كل جهاز (QoS Traffic Control) غير متاح في إصدار النظام الحالي لراوتر ZTE ZXHN H108N."

        SpeedControlSupport.UNKNOWN ->
            "Connect to the router to inspect its actual QoS and speed-control capabilities." to
                "اتصل بالراوتر لفحص إمكانيات التحكم في السرعة التي يدعمها النظام."
    }

    private fun qosPriorityRank(level: SpeedControlSupport): Int = when (level) {
        SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT -> 4
        SpeedControlSupport.PARTIAL_RATE_LIMIT -> 3
        SpeedControlSupport.PRIORITY_QOS_ONLY -> 2
        SpeedControlSupport.UNSUPPORTED_BY_FIRMWARE -> 1
        SpeedControlSupport.UNKNOWN -> 0
    }

    private data class RawHttpResponse(val code: Int, val body: String)

    private fun getWithSessionRetry(config: RouterConnectionConfig, path: String): RawHttpResponse {
        val resp = getRaw(config, path)
        if (ZteHtmlParser.looksLikeLoginRedirect(resp.body)) {
            // Session expired on router; re-authenticate silently using active session config
            reauthenticateBlocking(config)
            return getRaw(config, path)
        }
        return resp
    }

    private fun reauthenticateBlocking(config: RouterConnectionConfig) {
        val loginPage = runCatching { getRaw(config, "/") }.getOrNull() ?: return
        val inspection = ZteHtmlParser.inspectLoginPage(loginPage.body)
        if (inspection.isAlreadyAuthenticated) return
        val nonce = inspection.randomNonce
        val pwd = if (inspection.usesSha256) {
            ZteHtmlParser.sha256Hex(config.password + (nonce ?: ""))
        } else {
            config.password
        }
        val form = FormBody.Builder()
            .add("Username", config.username)
            .add("Password", pwd)
            .add("action", "login")
            .apply {
                inspection.loginToken?.let { add("Frm_Logintoken", it) }
                inspection.loginCheckToken?.let { add("Frm_Loginchecktoken", it) }
                nonce?.let { add("LoginRandomNum", it) }
            }
            .build()
        runCatching { postForm(config, "/", form) }
    }

    private fun safeGet(config: RouterConnectionConfig, path: String): RawHttpResponse {
        return try {
            getRaw(config, path)
        } catch (_: Exception) {
            RawHttpResponse(0, "")
        }
    }

    private fun getRaw(config: RouterConnectionConfig, path: String): RawHttpResponse {
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        val request = Request.Builder()
            .url("${config.baseUrl}$normalizedPath")
            .header("User-Agent", "Mozilla/5.0 (Android; NetControl)")
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            return RawHttpResponse(response.code, response.body?.string().orEmpty())
        }
    }

    private fun postForm(config: RouterConnectionConfig, path: String, formBody: FormBody): RawHttpResponse {
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        val request = Request.Builder()
            .url("${config.baseUrl}$normalizedPath")
            .header("User-Agent", "Mozilla/5.0 (Android; NetControl)")
            .header("Origin", config.baseUrl)
            .header("Referer", "${config.baseUrl}/")
            .post(formBody)
            .build()
        httpClient.newCall(request).execute().use { response ->
            return RawHttpResponse(response.code, response.body?.string().orEmpty())
        }
    }

    companion object {
        private val DEV_INFO_ENDPOINTS = listOf(
            "/getpage.gch?pid=1002&nextpage=status_dev_info_t.gch",
            "/status_dev_info_t.gch"
        )

        private val DHCP_LAN_ENDPOINTS = listOf(
            "/getpage.gch?pid=1002&nextpage=net_dhcp_dynamic_t.gch",
            "/getpage.gch?pid=1002&nextpage=status_lan_info_t.gch",
            "/getpage.gch?pid=1002&nextpage=status_lan_dhcp_t.gch",
            "/net_dhcp_dynamic_t.gch"
        )

        private val WLAN_CLIENT_ENDPOINTS = listOf(
            "/getpage.gch?pid=1002&nextpage=wlan_asso_dev_t.gch",
            "/getpage.gch?pid=1002&nextpage=status_wlan_info_t.gch",
            "/getpage.gch?pid=1002&nextpage=net_wlan_assoc_t.gch"
        )

        private val WAN_TRAFFIC_ENDPOINTS = listOf(
            "/getpage.gch?pid=1002&nextpage=status_wan_if_t.gch",
            "/getpage.gch?pid=1002&nextpage=status_net_info_t.gch",
            "/getpage.gch?pid=1002&nextpage=status_wan_info_t.gch"
        )

        private val DSL_INFO_ENDPOINTS = listOf(
            "/getpage.gch?pid=1002&nextpage=status_dsl_info_t.gch",
            "/getpage.gch?pid=1002&nextpage=status_adsl_info_t.gch"
        )

        private val QOS_CONTROL_ENDPOINTS = listOf(
            "/getpage.gch?pid=1002&nextpage=net_qos_traffictl_t.gch",
            "/getpage.gch?pid=1002&nextpage=net_qos_shaper_t.gch",
            "/getpage.gch?pid=1002&nextpage=app_qos_shaper_t.gch",
            "/getpage.gch?pid=1002&nextpage=net_qos_cls_t.gch",
            "/getpage.gch?pid=1002&nextpage=app_qos_conf_t.gch"
        )
    }
}
