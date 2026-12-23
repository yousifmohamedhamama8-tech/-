package com.example.router

import java.security.MessageDigest

/**
 * Parses HTML, JavaScript `Transfer_meaning(...)` / `SetValue(...)` blocks, and forms
 * returned by ZTE ZXHN H108N `.gch` firmware management pages across V1.x / V2.0 / V2.5 builds.
 */
object ZteHtmlParser {

    data class LoginPageInspection(
        val loginToken: String?,
        val loginCheckToken: String?,
        val randomNonce: String?,
        val usesSha256: Boolean,
        val formAction: String?,
        val isAlreadyAuthenticated: Boolean,
        val errorMessage: String?,
        val isLockedOut: Boolean
    )

    data class QoSPageInspection(
        val supportLevel: SpeedControlSupport,
        val sessionToken: String?,
        val supportsMacMatch: Boolean,
        val supportsIpMatch: Boolean,
        val usesKbps: Boolean,
        val downloadFieldName: String?,
        val uploadFieldName: String?,
        val macFieldName: String?,
        val ipFieldName: String?,
        val existingRules: List<RouterQoSRule>,
        val detailNote: String
    )

    private val TRANSFER_MEANING_REGEX = Regex(
        """Transfer_meaning\s*\(\s*['"]([^'"]+)['"]\s*,\s*['"]([^'"]*)['"]\s*\)""",
        RegexOption.IGNORE_CASE
    )

    private val SET_VALUE_REGEX = Regex(
        """SetValue\s*\(\s*['"]([^'"]+)['"]\s*,\s*['"]([^'"]*)['"]\s*\)""",
        RegexOption.IGNORE_CASE
    )

    private val INPUT_TAG_REGEX = Regex(
        """<input\b[^>]*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val TR_REGEX = Regex(
        """<tr\b[^>]*>(.*?)</tr>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val TD_REGEX = Regex(
        """<t[dh]\b[^>]*>(.*?)</t[dh]>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val IPV4_INLINE_REGEX = Regex("""\b(?:192\.168|10\.\d{1,3}|172\.(?:1[6-9]|2\d|3[01]))\.\d{1,3}\.\d{1,3}\b""")
    private val MAC_INLINE_REGEX = Regex("""\b(?:[0-9A-Fa-f]{2}[:-]){5}[0-9A-Fa-f]{2}\b""")

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Extracts all key-value pairs emitted by ZTE's `.gch` pages via Transfer_meaning(),
     * SetValue(), or hidden `<input name="..." value="...">` tags.
     */
    fun extractZteFieldMap(html: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()

        TRANSFER_MEANING_REGEX.findAll(html).forEach { match ->
            val key = match.groupValues[1].trim()
            val value = decodeHtmlEntities(match.groupValues[2].trim())
            if (key.isNotEmpty()) map[key] = value
        }

        SET_VALUE_REGEX.findAll(html).forEach { match ->
            val key = match.groupValues[1].trim()
            val value = decodeHtmlEntities(match.groupValues[2].trim())
            if (key.isNotEmpty() && !map.containsKey(key)) map[key] = value
        }

        INPUT_TAG_REGEX.findAll(html).forEach { match ->
            val tag = match.value
            val name = extractAttr(tag, "name") ?: extractAttr(tag, "id")
            val value = extractAttr(tag, "value")
            if (!name.isNullOrBlank() && value != null && !map.containsKey(name)) {
                map[name] = decodeHtmlEntities(value)
            }
        }

        return map
    }

    fun inspectLoginPage(html: String): LoginPageInspection {
        val fields = extractZteFieldMap(html)

        val loginToken = fields["Frm_Logintoken"]
            ?: Regex("""getObj\s*\(\s*['"]Frm_Logintoken['"]\s*\)\.value\s*=\s*['"]([^'"]+)['"]""")
                .find(html)?.groupValues?.getOrNull(1)
            ?: Regex("""Frm_Logintoken\s*=\s*['"]([^'"]+)['"]""")
                .find(html)?.groupValues?.getOrNull(1)

        val loginCheckToken = fields["Frm_Loginchecktoken"]
            ?: Regex("""getObj\s*\(\s*['"]Frm_Loginchecktoken['"]\s*\)\.value\s*=\s*['"]([^'"]+)['"]""")
                .find(html)?.groupValues?.getOrNull(1)

        val randomNonce = fields["LoginRandomNum"]
            ?: fields["Frm_LoginRandomNum"]
            ?: Regex("""(?:LoginRandomNum|rand_num|challenge)\s*=\s*['"]?(\d{4,16})['"]?""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.getOrNull(1)

        val usesSha256 = html.contains("hex_sha256", ignoreCase = true) ||
            html.contains("CryptoJS.SHA256", ignoreCase = true) ||
            html.contains("sha256(", ignoreCase = true)

        val formAction = Regex("""<form\b[^>]*\baction\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)

        val lower = html.lowercase()
        val hasLoginInputs = lower.contains("frm_username") ||
            lower.contains("name=\"username\"") ||
            lower.contains("name='username'") ||
            lower.contains("frm_logintoken")

        val isAlreadyAuth = !hasLoginInputs && (
            lower.contains("template.gch") ||
                lower.contains("status_dev_info") ||
                lower.contains("top_frame") ||
                lower.contains("mmstatus")
            )

        val isLockedOut = lower.contains("try again later") ||
            lower.contains("login_lock") ||
            lower.contains("locked") ||
            lower.contains("too many") ||
            lower.contains("3 times")

        val errorMsg = extractLoginErrorMessage(html)

        return LoginPageInspection(
            loginToken = loginToken,
            loginCheckToken = loginCheckToken,
            randomNonce = randomNonce,
            usesSha256 = usesSha256,
            formAction = formAction,
            isAlreadyAuthenticated = isAlreadyAuth,
            errorMessage = errorMsg,
            isLockedOut = isLockedOut
        )
    }

    fun looksLikeLoginRedirect(html: String): Boolean {
        val lower = html.lowercase()
        return lower.contains("frm_username") ||
            lower.contains("frm_logintoken") ||
            (lower.contains("action=\"login.gch\"") || lower.contains("login_check"))
    }

    fun isValidZteContentPage(httpCode: Int, html: String): Boolean {
        if (httpCode !in 200..299) return false
        if (html.isBlank()) return false
        if (looksLikeLoginRedirect(html)) return false
        val lower = html.lowercase()
        if (lower.contains("404 not found") || lower.contains("page not found") ||
            lower.contains("cannot find the page") || lower.contains("permission denied") ||
            lower.contains("unauthorized access")
        ) {
            return false
        }
        return true
    }

    fun parseDeviceInfo(html: String, authMethod: String?): RouterFirmwareInfo {
        val fields = extractZteFieldMap(html)
        val tablePairs = extractLabelValueTablePairs(html)

        fun pick(vararg keys: String): String? {
            for (k in keys) {
                fields[k]?.takeIf { it.isNotBlank() && it != "NULL" }?.let { return it }
            }
            for (k in keys) {
                tablePairs.entries.firstOrNull { (label, _) ->
                    label.contains(k, ignoreCase = true)
                }?.value?.takeIf { it.isNotBlank() }?.let { return it }
            }
            return null
        }

        val uptimeRaw = pick("UpTime", "PowerOnTime", "System Up Time", "Uptime")
        val uptimeSec = parseDurationToSeconds(uptimeRaw)

        return RouterFirmwareInfo(
            modelName = pick("ModelName", "Frm_ModelName", "Model Name", "Product Name")
                ?: if (html.contains("H108N", ignoreCase = true)) "ZXHN H108N" else null,
            hardwareVersion = pick("HardwareVer", "Frm_HardwareVer", "Hardware Version"),
            softwareVersion = pick("SoftwareVer", "Frm_SoftwareVer", "Software Version", "Firmware Version"),
            serialNumber = pick("SerialNumber", "Frm_SerialNumber", "Serial Number"),
            uptimeSeconds = uptimeSec,
            wanIpAddress = pick("ExternalIPAddress", "IPAddress", "WAN IP"),
            authMethodDetected = authMethod
        )
    }

    /**
     * Parses connected/leased LAN & DHCP devices from ZTE `.gch` pages.
     * Supports both Transfer_meaning indexed arrays (IPAddress0, MACAddress0, HostName0...)
     * and standard HTML tables containing MAC + IP rows.
     */
    fun parseConnectedDevices(
        html: String,
        defaultConnectionType: DeviceConnectionType = DeviceConnectionType.UNKNOWN
    ): List<RouterDiscoveredDevice> {
        val fields = extractZteFieldMap(html)
        val devicesByMac = LinkedHashMap<String, RouterDiscoveredDevice>()

        // Strategy 1: Indexed ZTE Transfer_meaning / hidden input arrays (e.g. MACAddress0, IPAddress0, HostName0)
        val indices = fields.keys.mapNotNull { key ->
            Regex("""^(?:MACAddress|MacAddr|MAC|HostMAC|StaMac|AssociatedDeviceMACAddress)(\d+)$""", RegexOption.IGNORE_CASE)
                .matchEntire(key)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }.distinct().sorted()

        for (idx in indices) {
            val rawMac = firstNonBlank(
                fields["MACAddress$idx"],
                fields["MacAddr$idx"],
                fields["MAC$idx"],
                fields["HostMAC$idx"],
                fields["StaMac$idx"],
                fields["AssociatedDeviceMACAddress$idx"]
            ) ?: continue
            if (!OuiVendorLookup.isValidMac(rawMac)) continue

            val mac = OuiVendorLookup.normalizeMac(rawMac)
            val ip = firstNonBlank(
                fields["IPAddress$idx"],
                fields["IpAddr$idx"],
                fields["IP$idx"],
                fields["HostIP$idx"],
                fields["AssociatedDeviceIPAddress$idx"]
            ) ?: ""

            val rawHost = firstNonBlank(
                fields["HostName$idx"],
                fields["DeviceName$idx"],
                fields["Name$idx"]
            ).orEmpty().takeIf { it.isNotBlank() && it != "NULL" && it != "unknown" && it != "*" } ?: ""

            val activeRaw = firstNonBlank(fields["Active$idx"], fields["Status$idx"], fields["Online$idx"])
            val isOnline = when (activeRaw?.lowercase()) {
                "0", "false", "offline", "inactive", "down" -> false
                else -> true
            }

            val ifaceRaw = firstNonBlank(fields["InterfaceType$idx"], fields["Port$idx"], fields["SSID$idx"], fields["ConnType$idx"])
            val connType = detectConnectionType(ifaceRaw, defaultConnectionType)

            val durationSec = parseDurationToSeconds(
                firstNonBlank(
                    fields["LeaseTime$idx"],
                    fields["ExpiredTime$idx"],
                    fields["OnlineTime$idx"],
                    fields["ConnectTime$idx"],
                    fields["LiveTime$idx"]
                )
            )

            val vendor = OuiVendorLookup.lookup(mac)
            devicesByMac[mac] = RouterDiscoveredDevice(
                macAddress = mac,
                ipAddress = ip,
                hostname = rawHost,
                manufacturer = vendor.manufacturer,
                isRandomizedMac = vendor.isRandomizedMac,
                isOnline = isOnline,
                connectionType = connType,
                connectionDurationSeconds = durationSec
            )
        }

        // Strategy 2: HTML table rows containing a MAC address (covers table-rendered ZTE DHCP & WLAN pages)
        if (devicesByMac.isEmpty()) {
            TR_REGEX.findAll(html).forEach { rowMatch ->
                val cells = TD_REGEX.findAll(rowMatch.groupValues[1])
                    .map { stripHtml(it.groupValues[1]).trim() }
                    .toList()
                if (cells.size < 2) return@forEach

                val macCell = cells.firstOrNull { MAC_INLINE_REGEX.containsMatchIn(it) } ?: return@forEach
                val rawMac = MAC_INLINE_REGEX.find(macCell)?.value ?: return@forEach
                if (!OuiVendorLookup.isValidMac(rawMac)) return@forEach

                val mac = OuiVendorLookup.normalizeMac(rawMac)
                val ipCell = cells.firstOrNull { IPV4_INLINE_REGEX.containsMatchIn(it) }
                val ip = ipCell?.let { IPV4_INLINE_REGEX.find(it)?.value }.orEmpty()

                val durationCell = cells.firstOrNull { cell ->
                    cell.contains(":") && cell != macCell && Regex("""\d{1,3}:\d{2}(:\d{2})?""").containsMatchIn(cell)
                        || Regex("""^\d+\s*(s|sec|min|m|h|hr|d)""", RegexOption.IGNORE_CASE).containsMatchIn(cell)
                }

                val connCell = cells.firstOrNull {
                    val l = it.lowercase()
                    l.contains("wlan") || l.contains("wifi") || l.contains("ssid") || l.contains("lan") || l.contains("eth")
                }

                val hostnameCell = cells.firstOrNull { cell ->
                    cell.isNotBlank() &&
                        cell != macCell &&
                        cell != ipCell &&
                        cell != durationCell &&
                        cell != connCell &&
                        !cell.equals("online", true) &&
                        !cell.equals("offline", true) &&
                        !cell.equals("active", true) &&
                        !cell.equals("dhcp", true) &&
                        !cell.all { it.isDigit() }
                }?.takeIf { it != "-" && it != "--" && it != "*" && it != "unknown" }.orEmpty()

                val isOffline = cells.any {
                    it.equals("offline", true) || it.equals("inactive", true) || it.equals("disconnected", true)
                }

                val vendor = OuiVendorLookup.lookup(mac)
                devicesByMac[mac] = RouterDiscoveredDevice(
                    macAddress = mac,
                    ipAddress = ip,
                    hostname = hostnameCell,
                    manufacturer = vendor.manufacturer,
                    isRandomizedMac = vendor.isRandomizedMac,
                    isOnline = !isOffline,
                    connectionType = detectConnectionType(connCell, defaultConnectionType),
                    connectionDurationSeconds = parseDurationToSeconds(durationCell)
                )
            }
        }

        return devicesByMac.values.toList()
    }

    /**
     * Parses WAN byte counters and DSL downstream/upstream sync rates from ZTE status pages.
     */
    fun parseTrafficStats(
        wanHtml: String?,
        dslHtml: String?,
        nowMillis: Long,
        previousSnapshot: RouterTrafficSnapshot?
    ): RouterTrafficSnapshot {
        val wanFields = wanHtml?.let { extractZteFieldMap(it) }.orEmpty()
        val dslFields = dslHtml?.let { extractZteFieldMap(it) }.orEmpty()
        val wanTable = wanHtml?.let { extractLabelValueTablePairs(it) }.orEmpty()
        val dslTable = dslHtml?.let { extractLabelValueTablePairs(it) }.orEmpty()

        fun findLong(fields: Map<String, String>, table: Map<String, String>, vararg keys: String): Long? {
            for (k in keys) {
                fields.entries.firstOrNull { it.key.equals(k, true) || it.key.startsWith(k, true) }
                    ?.value?.replace(",", "")?.filter { it.isDigit() }?.toLongOrNull()
                    ?.let { return it }
            }
            for (k in keys) {
                table.entries.firstOrNull { it.key.contains(k, true) }
                    ?.value?.replace(",", "")?.let { raw ->
                        Regex("""(\d+)""").find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    }?.let { return it }
            }
            return null
        }

        // Some ZTE pages combine "Packets/Bytes" as "12345/987654321"
        val rxBytes = findLong(
            wanFields, wanTable,
            "BytesReceived", "RxBytes", "TotalBytesReceived", "InBytes", "Received Bytes", "Bytes Recv"
        ) ?: extractSlashPairSecondLong(wanFields, wanTable, "Packets/Bytes Received", "RxPktBytes")

        val txBytes = findLong(
            wanFields, wanTable,
            "BytesSent", "TxBytes", "TotalBytesSent", "OutBytes", "Sent Bytes", "Bytes Sent"
        ) ?: extractSlashPairSecondLong(wanFields, wanTable, "Packets/Bytes Sent", "TxPktBytes")

        val dslDown = findLong(
            dslFields, dslTable,
            "DownstreamCurrRate", "CurrentRateDown", "Actual Data Rate Down", "Downstream Rate", "Line Rate - Downstream"
        )
        val dslUp = findLong(
            dslFields, dslTable,
            "UpstreamCurrRate", "CurrentRateUp", "Actual Data Rate Up", "Upstream Rate", "Line Rate - Upstream"
        )

        val wanIp = wanFields["ExternalIPAddress"]
            ?: wanFields["IPAddress"]
            ?: wanFields["IPAddress0"]
            ?: wanTable.entries.firstOrNull { it.key.contains("IP Address", true) }?.value
                ?.let { IPV4_INLINE_REGEX.find(it)?.value }

        var downloadMbps: Double? = null
        var uploadMbps: Double? = null
        if (previousSnapshot != null && nowMillis > previousSnapshot.timestampMillis) {
            val elapsedSec = (nowMillis - previousSnapshot.timestampMillis) / 1000.0
            if (elapsedSec >= 0.5) {
                if (rxBytes != null && previousSnapshot.bytesReceived != null && rxBytes >= previousSnapshot.bytesReceived) {
                    val deltaBytes = rxBytes - previousSnapshot.bytesReceived
                    downloadMbps = (deltaBytes * 8.0) / (elapsedSec * 1_000_000.0)
                }
                if (txBytes != null && previousSnapshot.bytesSent != null && txBytes >= previousSnapshot.bytesSent) {
                    val deltaBytes = txBytes - previousSnapshot.bytesSent
                    uploadMbps = (deltaBytes * 8.0) / (elapsedSec * 1_000_000.0)
                }
            }
        }

        return RouterTrafficSnapshot(
            timestampMillis = nowMillis,
            bytesReceived = rxBytes,
            bytesSent = txBytes,
            downloadMbps = downloadMbps,
            uploadMbps = uploadMbps,
            dslDownstreamKbps = dslDown,
            dslUpstreamKbps = dslUp,
            wanIpAddress = wanIp
        )
    }

    /**
     * Inspects a ZTE QoS / Traffic Control page to determine HONESTLY whether numeric
     * per-device download/upload rate limits are actually supported by this firmware.
     */
    fun inspectQoSPage(html: String): QoSPageInspection {
        val fields = extractZteFieldMap(html)
        val lower = html.lowercase()

        val sessionToken = firstNonBlank(
            fields["_SESSION_TOKEN"],
            fields["Frm_SessionToken"],
            Regex("""_SESSION_TOKEN\s*=\s*['"]([^'"]+)['"]""").find(html)?.groupValues?.getOrNull(1)
        )

        val formNames = extractAllFormFieldNames(html).distinct()
        val nonIndexedFields = fields.keys.filterNot { it.lastOrNull()?.isDigit() == true }
        val allNames = (formNames + nonIndexedFields).distinct()

        val downloadField = allNames.firstOrNull { name ->
            val l = name.lowercase()
            l.contains("downrate") || l.contains("download") || l.contains("maxdown") ||
                l.contains("ingress") || l.contains("rxrate") || l.contains("downstream")
        }
        val uploadField = allNames.firstOrNull { name ->
            val l = name.lowercase()
            l.contains("uprate") || l.contains("upload") || l.contains("maxup") ||
                l.contains("egress") || l.contains("txrate") || l.contains("upstream")
        }
        val genericRateField = allNames.firstOrNull { name ->
            val l = name.lowercase()
            l.contains("rate") || l.contains("bandwidth") || l.contains("peakrate") ||
                l.contains("committedrate") || l.contains("speedlimit") || l.contains("traffictl")
        }

        val macField = allNames.firstOrNull { name ->
            val l = name.lowercase()
            l.contains("mac") && !l.contains("mask")
        }
        val ipField = allNames.firstOrNull { name ->
            val l = name.lowercase()
            l.contains("ipaddr") || l.contains("srcip") || l.contains("startip") || l.contains("localip") || l == "frm_ip"
        }

        val usesKbps = !lower.contains("mbps") || lower.contains("kbps") || lower.contains("kb/s")
        val existingRules = parseExistingQoSRules(html, fields, usesKbps)

        val hasNumericRateControl = (downloadField != null || uploadField != null || genericRateField != null)
        val hasPriorityOnly = !hasNumericRateControl && (
            lower.contains("priority") || lower.contains("dscp") || lower.contains("queue") ||
                lower.contains("802.1p") || lower.contains("qos_cls")
            )

        val supportLevel = when {
            downloadField != null && uploadField != null && (macField != null || ipField != null) ->
                SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT
            hasNumericRateControl && (macField != null || ipField != null) ->
                SpeedControlSupport.PARTIAL_RATE_LIMIT
            hasPriorityOnly ->
                SpeedControlSupport.PRIORITY_QOS_ONLY
            else ->
                SpeedControlSupport.UNSUPPORTED_BY_FIRMWARE
        }

        val note = when (supportLevel) {
            SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT ->
                "Detected bidirectional rate fields ($downloadField / $uploadField) with device matcher (${macField ?: ipField})."
            SpeedControlSupport.PARTIAL_RATE_LIMIT ->
                "Detected partial numeric rate control (${downloadField ?: uploadField ?: genericRateField})."
            SpeedControlSupport.PRIORITY_QOS_ONLY ->
                "Firmware exposes QoS priority classification only; no numeric per-device download/upload rate fields found."
            else ->
                "No per-device numeric rate-limiting form fields detected on this page."
        }

        return QoSPageInspection(
            supportLevel = supportLevel,
            sessionToken = sessionToken,
            supportsMacMatch = macField != null,
            supportsIpMatch = ipField != null,
            usesKbps = usesKbps,
            downloadFieldName = downloadField ?: genericRateField,
            uploadFieldName = uploadField,
            macFieldName = macField,
            ipFieldName = ipField,
            existingRules = existingRules,
            detailNote = note
        )
    }

    fun parseExistingQoSRules(
        html: String,
        fields: Map<String, String> = extractZteFieldMap(html),
        usesKbps: Boolean = true
    ): List<RouterQoSRule> {
        val rules = mutableListOf<RouterQoSRule>()

        val ruleIndices = fields.keys.mapNotNull { key ->
            Regex("""^(?:RuleMac|MacAddr|MACAddress|SrcMac|SrcIP|StartIP|IPAddress|DownRate|MaxDownRate|PeakRate)(\d+)$""", RegexOption.IGNORE_CASE)
                .matchEntire(key)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }.distinct().sorted()

        for (idx in ruleIndices) {
            val mac = firstNonBlank(
                fields["RuleMac$idx"], fields["MacAddr$idx"], fields["MACAddress$idx"], fields["SrcMac$idx"]
            )?.takeIf { OuiVendorLookup.isValidMac(it) }?.let { OuiVendorLookup.normalizeMac(it) }

            val ip = firstNonBlank(
                fields["SrcIP$idx"], fields["StartIP$idx"], fields["IPAddress$idx"], fields["LocalIP$idx"]
            )?.takeIf { IPV4_INLINE_REGEX.containsMatchIn(it) }

            if (mac == null && ip == null) continue

            val downRaw = firstNonBlank(
                fields["DownRate$idx"], fields["MaxDownRate$idx"], fields["DownloadRate$idx"],
                fields["IngressRate$idx"], fields["PeakRate$idx"]
            )?.toDoubleOrNull()

            val upRaw = firstNonBlank(
                fields["UpRate$idx"], fields["MaxUpRate$idx"], fields["UploadRate$idx"],
                fields["EgressRate$idx"]
            )?.toDoubleOrNull()

            val downMbps = downRaw?.takeIf { it > 0.0 }?.let { if (usesKbps) it / 1000.0 else it }
            val upMbps = upRaw?.takeIf { it > 0.0 }?.let { if (usesKbps) it / 1000.0 else it }
            val enabled = firstNonBlank(fields["Enable$idx"], fields["RuleEnable$idx"]) != "0"

            val ruleId = firstNonBlank(fields["RuleId$idx"], fields["IF_INDEX$idx"]) ?: idx.toString()
            rules += RouterQoSRule(
                ruleId = ruleId,
                macAddress = mac,
                ipAddress = ip,
                downloadLimitMbps = downMbps,
                uploadLimitMbps = upMbps,
                enabled = enabled
            )
        }

        return rules
    }

    private fun extractAllFormFieldNames(html: String): List<String> {
        val names = mutableListOf<String>()
        Regex("""<(?:input|select)\b[^>]*\b(?:name|id)\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
            .findAll(html).forEach { names += it.groupValues[1] }
        return names
    }

    private fun extractSlashPairSecondLong(
        fields: Map<String, String>,
        table: Map<String, String>,
        vararg keys: String
    ): Long? {
        for (k in keys) {
            val v = fields[k] ?: table.entries.firstOrNull { it.key.contains(k, true) }?.value
            if (v != null && v.contains("/")) {
                v.substringAfter("/").replace(",", "").filter { it.isDigit() }.toLongOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun extractLoginErrorMessage(html: String): String? {
        val errorDiv = Regex(
            """(?:id|class)\s*=\s*['"][^'"]*(?:err|error_str|login_error)[^'"]*['"][^>]*>(.*?)</""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        ).find(html)?.groupValues?.getOrNull(1)?.let { stripHtml(it).trim() }

        if (!errorDiv.isNullOrBlank()) return errorDiv

        val jsErr = Regex("""(?:err_msg|error_str|login_err_msg)\s*=\s*['"]([^'"]+)['"]""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1)?.trim()
        if (!jsErr.isNullOrBlank()) return jsErr

        return null
    }

    private fun extractLabelValueTablePairs(html: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        TR_REGEX.findAll(html).forEach { match ->
            val cells = TD_REGEX.findAll(match.groupValues[1])
                .map { stripHtml(it.groupValues[1]).trim() }
                .filter { it.isNotEmpty() }
                .toList()
            if (cells.size >= 2) {
                val label = cells[0].trimEnd(':').trim()
                val value = cells[1].trim()
                if (label.isNotEmpty() && value.isNotEmpty() && !result.containsKey(label)) {
                    result[label] = value
                }
            }
        }
        return result
    }

    private fun detectConnectionType(raw: String?, fallback: DeviceConnectionType): DeviceConnectionType {
        if (raw.isNullOrBlank()) return fallback
        val l = raw.lowercase()
        return when {
            l.contains("wlan") || l.contains("wifi") || l.contains("wi-fi") || l.contains("ssid") || l.contains("802.11") ->
                DeviceConnectionType.WIFI
            l.contains("lan") || l.contains("eth") || l.contains("cable") || l.contains("wired") ->
                DeviceConnectionType.ETHERNET
            else -> fallback
        }
    }

    fun parseDurationToSeconds(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        trimmed.toLongOrNull()?.let { return it }

        // HH:MM:SS or MM:SS
        val colonParts = trimmed.split(":").mapNotNull { it.trim().toLongOrNull() }
        if (colonParts.size == 3) {
            return colonParts[0] * 3600 + colonParts[1] * 60 + colonParts[2]
        }
        if (colonParts.size == 2) {
            return colonParts[0] * 60 + colonParts[1]
        }

        // e.g. "2 days 04:15:10" or "1h 20m 30s"
        var total = 0L
        var matched = false
        Regex("""(\d+)\s*(?:days?|d)\b""", RegexOption.IGNORE_CASE).find(trimmed)?.let {
            total += it.groupValues[1].toLong() * 86400
            matched = true
        }
        Regex("""(\d+)\s*(?:hours?|hrs?|h)\b""", RegexOption.IGNORE_CASE).find(trimmed)?.let {
            total += it.groupValues[1].toLong() * 3600
            matched = true
        }
        Regex("""(\d+)\s*(?:minutes?|mins?|m)\b""", RegexOption.IGNORE_CASE).find(trimmed)?.let {
            total += it.groupValues[1].toLong() * 60
            matched = true
        }
        Regex("""(\d+)\s*(?:seconds?|secs?|s)\b""", RegexOption.IGNORE_CASE).find(trimmed)?.let {
            total += it.groupValues[1].toLong()
            matched = true
        }
        return if (matched) total else null
    }

    private fun extractAttr(tag: String, attrName: String): String? {
        val pattern = Regex("""\b$attrName\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE)
        val m = pattern.find(tag) ?: return null
        return m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
    }

    private fun stripHtml(raw: String): String = decodeHtmlEntities(HTML_TAG_REGEX.replace(raw, " "))
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun decodeHtmlEntities(text: String): String = text
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("\\x2d", "-")
        .replace("\\x3a", ":")

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() && it != "NULL" }
}
