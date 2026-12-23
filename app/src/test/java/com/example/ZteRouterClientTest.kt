package com.example

import com.example.router.DeviceConnectionType
import com.example.router.OuiVendorLookup
import com.example.router.RouterAuthResult
import com.example.router.RouterConnectionConfig
import com.example.router.RouterHostValidator
import com.example.router.SpeedControlResult
import com.example.router.SpeedControlSupport
import com.example.router.ZteHtmlParser
import com.example.router.ZteRouterClient
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Protocol-level tests against real HTTP/GCH request/response flows modeled after
 * ZTE ZXHN H108N firmware variants (V2.5 Traffic Control & ISP Priority-Only QoS).
 */
class ZteRouterClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `host validator accepts private LAN IPs and rejects public hosts`() {
        assertTrue(RouterHostValidator.validate("192.168.1.1") is RouterHostValidator.ValidationResult.Valid)
        assertTrue(RouterHostValidator.validate("10.0.0.1:8080") is RouterHostValidator.ValidationResult.Valid)
        assertTrue(RouterHostValidator.validate("172.16.5.1") is RouterHostValidator.ValidationResult.Valid)
        assertTrue(RouterHostValidator.validate("8.8.8.8") is RouterHostValidator.ValidationResult.Invalid)
        assertTrue(RouterHostValidator.validate("example.com") is RouterHostValidator.ValidationResult.Invalid)
    }

    @Test
    fun `OUI lookup identifies real vendors and locally administered randomized MACs`() {
        val apple = OuiVendorLookup.lookup("f4-5c-89-11-22-33")
        assertEquals("Apple", apple.manufacturer)
        assertFalse(apple.isRandomizedMac)

        val samsung = OuiVendorLookup.lookup("50:01:BB:AA:BB:CC")
        assertEquals("Samsung", samsung.manufacturer)

        // 0xDA = 11011010 -> bit 1 set (locally administered), bit 0 clear (unicast)
        val randomized = OuiVendorLookup.lookup("DA:A1:19:44:55:66")
        assertNull(randomized.manufacturer)
        assertTrue(randomized.isRandomizedMac)
    }

    @Test
    fun `authentication with SHA-256 nonce succeeds and rejects wrong password`() = runBlocking {
        val validNonce = "84920134"
        val validPassword = "zte-secret-pass"
        val expectedHash = ZteHtmlParser.sha256Hex(validPassword + validNonce)
        var authenticated = false

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (request.method == "GET" && path == "/") {
                    return MockResponse().setResponseCode(200).setBody(
                        """
                        <html><script>
                        function doLogin(){ hex_sha256(pwd + LoginRandomNum); }
                        var LoginRandomNum = "$validNonce";
                        getObj("Frm_Logintoken").value = "TOKEN_991";
                        </script>
                        <form action="/" method="post">
                          <input name="Username" id="Frm_Username"/>
                          <input name="Password" id="Frm_Password"/>
                          <input type="hidden" name="Frm_Logintoken" value="TOKEN_991"/>
                        </form></html>
                        """.trimIndent()
                    )
                }
                if (request.method == "POST" && path == "/") {
                    val body = request.body.readUtf8()
                    authenticated = body.contains("Username=admin") &&
                        body.contains("Password=$expectedHash") &&
                        body.contains("Frm_Logintoken=TOKEN_991")
                    return if (authenticated) {
                        MockResponse().setResponseCode(200)
                            .addHeader("Set-Cookie", "SID=session_ok; Path=/")
                            .setBody("<html><script>top.location='template.gch';</script></html>")
                    } else {
                        MockResponse().setResponseCode(200)
                            .setBody("<html><div id='login_error'>Username or password is incorrect</div><input name='Frm_Username'/></html>")
                    }
                }
                if (path.contains("status_dev_info_t.gch")) {
                    return if (authenticated) {
                        MockResponse().setResponseCode(200).setBody(
                            """
                            <script>
                            Transfer_meaning('ModelName','ZXHN H108N V2.5');
                            Transfer_meaning('SoftwareVer','ZXHN H108N V2.5.4_EG');
                            Transfer_meaning('HardwareVer','V2.5');
                            Transfer_meaning('SerialNumber','ZTEG99887766');
                            Transfer_meaning('UpTime','7265');
                            </script>
                            """.trimIndent()
                        )
                    } else {
                        MockResponse().setResponseCode(200).setBody("<input name='Frm_Username'/>")
                    }
                }
                return MockResponse().setResponseCode(404)
            }
        }

        val client = ZteRouterClient(allowLoopbackForTesting = true)

        // 1. Wrong password must fail honestly
        val wrongResult = client.connectAndInspect(
            RouterConnectionConfig(
                host = "127.0.0.1",
                port = server.port,
                username = "admin",
                password = "wrong-password"
            )
        )
        assertTrue(wrongResult is RouterAuthResult.InvalidCredentials)

        // 2. Correct password authenticates and extracts real firmware info
        val okResult = client.connectAndInspect(
            RouterConnectionConfig(
                host = "127.0.0.1",
                port = server.port,
                username = "admin",
                password = validPassword
            )
        )
        assertTrue(okResult is RouterAuthResult.Success)
        val success = okResult as RouterAuthResult.Success
        assertEquals("ZXHN H108N V2.5", success.firmwareInfo.modelName)
        assertEquals("ZXHN H108N V2.5.4_EG", success.firmwareInfo.softwareVersion)
        assertEquals(7265L, success.firmwareInfo.uptimeSeconds)
        assertEquals("SHA-256 + Nonce", success.firmwareInfo.authMethodDetected)
    }

    @Test
    fun `apply change and remove speed limit verifies actual router QoS persistence`() = runBlocking {
        // Stateful in-memory QoS rule table simulating router NVRAM persistence
        data class FakeRule(val id: String, val mac: String, val ip: String, val downKbps: Int, val upKbps: Int)
        val rules = mutableListOf<FakeRule>()
        var rxBytes = 10_000_000L
        var txBytes = 2_000_000L

        fun renderQoSPage(): String {
            val rulesScript = rules.mapIndexed { i, r ->
                """
                Transfer_meaning('RuleId$i','${r.id}');
                Transfer_meaning('RuleMac$i','${r.mac}');
                Transfer_meaning('SrcIP$i','${r.ip}');
                Transfer_meaning('DownRate$i','${r.downKbps}');
                Transfer_meaning('UpRate$i','${r.upKbps}');
                Transfer_meaning('Enable$i','1');
                """.trimIndent()
            }.joinToString("\n")

            return """
            <html><body>
            <form name="Frm_Traffic" method="post">
              <input type="hidden" name="_SESSION_TOKEN" value="CSRF_77"/>
              <input name="Frm_MacAddr" />
              <input name="Frm_SrcIP" />
              <input name="Frm_DownRate" /> <!-- kbps -->
              <input name="Frm_UpRate" /> <!-- kbps -->
            </form>
            <script>
            $rulesScript
            </script>
            </body></html>
            """.trimIndent()
        }

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/" && request.method == "GET" ->
                        MockResponse().setBody("<form><input name='Frm_Logintoken' value='T1'/><input name='Username'/></form>")
                    path == "/" && request.method == "POST" ->
                        MockResponse().addHeader("Set-Cookie", "SID=ok").setBody("<script>template.gch</script>")
                    path.contains("status_dev_info_t.gch") ->
                        MockResponse().setBody("<script>Transfer_meaning('ModelName','ZXHN H108N V2.5');</script>")
                    path.contains("net_dhcp_dynamic_t.gch") ->
                        MockResponse().setBody(
                            """
                            <script>
                            Transfer_meaning('HostName0','Yousif-Phone');
                            Transfer_meaning('IPAddress0','192.168.1.15');
                            Transfer_meaning('MACAddress0','50:01:BB:11:22:33');
                            Transfer_meaning('LeaseTime0','3600');
                            Transfer_meaning('Active0','1');
                            </script>
                            """.trimIndent()
                        )
                    path.contains("wlan_asso_dev_t.gch") ->
                        MockResponse().setBody(
                            """
                            <script>
                            Transfer_meaning('MACAddress0','50:01:BB:11:22:33');
                            Transfer_meaning('OnlineTime0','1820');
                            </script>
                            """.trimIndent()
                        )
                    path.contains("status_wan_if_t.gch") -> {
                        val body = """
                            <script>
                            Transfer_meaning('BytesReceived','$rxBytes');
                            Transfer_meaning('BytesSent','$txBytes');
                            Transfer_meaning('ExternalIPAddress','41.45.12.9');
                            </script>
                        """.trimIndent()
                        rxBytes += 2_500_000L // +20 Mb on next poll
                        txBytes += 500_000L   // +4 Mb on next poll
                        MockResponse().setBody(body)
                    }
                    path.contains("net_qos_traffictl_t.gch") && request.method == "GET" ->
                        MockResponse().setBody(renderQoSPage())
                    path.contains("net_qos_traffictl_t.gch") && request.method == "POST" -> {
                        val params = parseFormBody(request.body.readUtf8())
                        when (params["IF_ACTION"]) {
                            "new" -> {
                                rules.add(
                                    FakeRule(
                                        id = (rules.size + 1).toString(),
                                        mac = params["Frm_MacAddr"].orEmpty(),
                                        ip = params["Frm_SrcIP"].orEmpty(),
                                        downKbps = params["Frm_DownRate"]?.toIntOrNull() ?: 0,
                                        upKbps = params["Frm_UpRate"]?.toIntOrNull() ?: 0
                                    )
                                )
                            }
                            "apply" -> {
                                val idx = rules.indexOfFirst { it.id == params["IF_INDEX"] }
                                if (idx >= 0) {
                                    rules[idx] = rules[idx].copy(
                                        downKbps = params["Frm_DownRate"]?.toIntOrNull() ?: 0,
                                        upKbps = params["Frm_UpRate"]?.toIntOrNull() ?: 0
                                    )
                                }
                            }
                            "delete" -> {
                                rules.removeAll { it.id == params["IF_INDEX"] }
                            }
                        }
                        MockResponse().setResponseCode(200).setBody(renderQoSPage())
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = ZteRouterClient(allowLoopbackForTesting = true)
        val auth = client.connectAndInspect(
            RouterConnectionConfig("127.0.0.1", server.port, "admin", "pass")
        ) as RouterAuthResult.Success

        assertEquals(SpeedControlSupport.FULL_BIDIRECTIONAL_RATE_LIMIT, auth.capabilities.speedControlSupport)
        assertTrue(auth.capabilities.supportsDeviceList)
        assertTrue(auth.capabilities.supportsTrafficCounters)

        // Fetch devices merges DHCP + WLAN + Vendor
        val devices = client.fetchDevices().getOrThrow()
        assertEquals(1, devices.size)
        assertEquals("Yousif-Phone", devices[0].hostname)
        assertEquals("Samsung", devices[0].manufacturer)
        assertEquals(DeviceConnectionType.WIFI, devices[0].connectionType)
        assertEquals(1820L, devices[0].connectionDurationSeconds)

        // 1. Apply 6.0 Mbps DL / 1.5 Mbps UL -> router stores 6000 / 1500 kbps & verifies
        val applied = client.applyDeviceSpeedLimit("50:01:BB:11:22:33", "192.168.1.15", 6.0, 1.5)
        assertTrue(applied is SpeedControlResult.VerifiedApplied)
        val verifiedApplied = applied as SpeedControlResult.VerifiedApplied
        assertEquals(6.0, verifiedApplied.downloadMbps!!, 0.05)
        assertEquals(1.5, verifiedApplied.uploadMbps!!, 0.05)
        assertEquals(1, rules.size)
        assertEquals(6000, rules[0].downKbps)
        assertEquals(1500, rules[0].upKbps)

        // 2. Modify existing rule -> 3.0 Mbps DL / 1.0 Mbps UL
        val updated = client.applyDeviceSpeedLimit("50:01:BB:11:22:33", "192.168.1.15", 3.0, 1.0)
        assertTrue(updated is SpeedControlResult.VerifiedApplied)
        assertEquals(1, rules.size)
        assertEquals(3000, rules[0].downKbps)
        assertEquals(1000, rules[0].upKbps)

        // 3. Remove limit -> Unlimited & verified empty on router
        val removed = client.removeDeviceSpeedLimit("50:01:BB:11:22:33", "192.168.1.15", verifiedApplied.ruleId)
        assertTrue(removed is SpeedControlResult.VerifiedRemoved)
        assertTrue(rules.isEmpty())

        // 4. Traffic snapshot delta test (probe already read initial 10_000_000L and incremented by 2_500_000L)
        val firstSnap = client.fetchTrafficStats().getOrThrow()
        assertEquals(12_500_000L, firstSnap.bytesReceived)
        assertNull(firstSnap.downloadMbps) // First sample has no previous delta
        Thread.sleep(600)
        val secondSnap = client.fetchTrafficStats().getOrThrow()
        assertNotNull(secondSnap.downloadMbps)
        assertTrue(secondSnap.downloadMbps!! > 0.0)
        assertNotNull(secondSnap.uploadMbps)
        assertTrue(secondSnap.uploadMbps!! > 0.0)
    }

    @Test
    fun `priority-only ISP firmware honestly reports PRIORITY_QOS_ONLY and refuses fake speed limits`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path == "/" && request.method == "GET" ->
                        MockResponse().setBody("<form><input name='Frm_Logintoken' value='T2'/><input name='Username'/></form>")
                    path == "/" && request.method == "POST" ->
                        MockResponse().addHeader("Set-Cookie", "SID=ok").setBody("template.gch")
                    path.contains("status_dev_info_t.gch") ->
                        MockResponse().setBody("<script>Transfer_meaning('ModelName','ZXHN H108N V2.5 ISP');</script>")
                    path.contains("net_qos_cls_t.gch") ->
                        MockResponse().setBody(
                            """
                            <html><form>
                              <select name="Frm_Priority"><option>High</option><option>Low</option></select>
                              <input name="Frm_DSCP"/>
                            </form></html>
                            """.trimIndent()
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = ZteRouterClient(allowLoopbackForTesting = true)
        val auth = client.connectAndInspect(
            RouterConnectionConfig("127.0.0.1", server.port, "admin", "pass")
        ) as RouterAuthResult.Success

        assertEquals(SpeedControlSupport.PRIORITY_QOS_ONLY, auth.capabilities.speedControlSupport)

        val attempt = client.applyDeviceSpeedLimit("AA:BB:CC:DD:EE:FF", "192.168.1.20", 4.0, 1.0)
        assertTrue(attempt is SpeedControlResult.UnsupportedByFirmware)
    }

    private fun parseFormBody(body: String): Map<String, String> =
        body.split("&").mapNotNull { pair ->
            val parts = pair.split("=", limit = 2)
            if (parts.size == 2) {
                java.net.URLDecoder.decode(parts[0], "UTF-8") to
                    java.net.URLDecoder.decode(parts[1], "UTF-8")
            } else null
        }.toMap()
}
