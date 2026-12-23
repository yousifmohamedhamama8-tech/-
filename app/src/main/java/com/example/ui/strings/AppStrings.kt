package com.example.ui.strings

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.data.AppLanguage
import com.example.router.ConnectionStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class AppStrings(
    val language: AppLanguage,
    // Brand & Navigation
    val appBrand: String,
    val routerModelBadge: String,
    val navHome: String,
    val navDevices: String,
    val navNotifications: String,
    val navMonitor: String,
    val navSettings: String,

    // Connection Status
    val statusConnected: String,
    val statusConnecting: String,
    val statusDisconnected: String,
    val statusAuthError: String,
    val statusUnreachable: String,
    val statusTimeout: String,
    val statusError: String,

    // Home Dashboard
    val routerStatusTitle: String,
    val connectedDevicesCount: String,
    val downloadSpeed: String,
    val uploadSpeed: String,
    val mbpsUnit: String,
    val kbpsUnit: String,
    val unavailable: String,
    val lastSync: String,
    val neverSynced: String,
    val syncNow: String,
    val syncing: String,
    val networkActivity: String,
    val newlyConnectedDevices: String,
    val connectedDevicesPreview: String,
    val viewAll: String,
    val configureRouterCta: String,
    val homeDisconnectedTitle: String,
    val homeDisconnectedDesc: String,
    val noActivitySamplesYet: String,
    val noNewDevicesRecently: String,

    // Devices Screen
    val devicesTitle: String,
    val searchDevicesPlaceholder: String,
    val filterAll: String,
    val filterOnline: String,
    val filterOffline: String,
    val filterLimited: String,
    val onlineLabel: String,
    val offlineLabel: String,
    val unknownDevice: String,
    val unknownManufacturer: String,
    val randomizedMacLabel: String,
    val wifiLabel: String,
    val ethernetLabel: String,
    val ipAddressLabel: String,
    val macAddressLabel: String,
    val manufacturerLabel: String,
    val connectionTypeLabel: String,
    val connectionDurationLabel: String,
    val firstDetectedLabel: String,
    val lastSeenLabel: String,
    val noDevicesTitle: String,
    val noDevicesDesc: String,
    val noMatchingDevices: String,

    // Device Detail & Speed Control
    val deviceDetailsTitle: String,
    val backLabel: String,
    val deviceIdentitySection: String,
    val speedControlSection: String,
    val speedControlSubtitle: String,
    val currentAppliedLimit: String,
    val unlimitedLabel: String,
    val downloadLimitLabel: String,
    val uploadLimitLabel: String,
    val applyChanges: String,
    val applyingToRouter: String,
    val removeLimitUnlimited: String,
    val firmwareCapabilityTitle: String,
    val viewEndpointReport: String,
    val hideEndpointReport: String,
    val capabilityFullBadge: String,
    val capabilityPartialBadge: String,
    val capabilityPriorityOnlyBadge: String,
    val capabilityUnsupportedBadge: String,
    val capabilityUnknownBadge: String,
    val speedLimitVerifiedSuccess: String,
    val speedLimitRemovedSuccess: String,
    val speedControlRequiresConnection: String,
    val speedControlUnsupportedHint: String,
    val invalidSpeedValue: String,
    val noDataQuotaPolicyNote: String,

    // Notifications Screen
    val notificationsTitle: String,
    val markAllRead: String,
    val clearAll: String,
    val notificationPermissionTitle: String,
    val notificationPermissionDesc: String,
    val grantPermission: String,
    val newDeviceDetectedEvent: String,
    val noNotificationsTitle: String,
    val noNotificationsDesc: String,
    val unreadBadge: String,

    // Network Monitor Screen
    val monitorTitle: String,
    val liveThroughput: String,
    val trafficHistoryChart: String,
    val dslLineRates: String,
    val dslDownstream: String,
    val dslUpstream: String,
    val totalReceived: String,
    val totalSent: String,
    val wanIpLabel: String,
    val pollIntervalLabel: String,
    val secondsUnit: String,
    val countersUnavailableNote: String,

    // Settings Screen
    val settingsTitle: String,
    val routerConnectionSection: String,
    val routerIpLabel: String,
    val routerIpHint: String,
    val usernameLabel: String,
    val passwordLabel: String,
    val useHttpsLabel: String,
    val secureVaultNote: String,
    val connectButton: String,
    val disconnectButton: String,
    val testConnectionButton: String,
    val testingConnection: String,
    val connectionTestResultTitle: String,
    val firmwareDiagnosticsSection: String,
    val modelLabel: String,
    val firmwareVersionLabel: String,
    val hardwareVersionLabel: String,
    val serialNumberLabel: String,
    val uptimeLabel: String,
    val authMethodLabel: String,
    val supportedLabel: String,
    val notSupportedLabel: String,
    val deviceDiscoveryFeature: String,
    val wlanClientsFeature: String,
    val trafficCountersFeature: String,
    val perDeviceSpeedLimitFeature: String,
    val preferencesSection: String,
    val languageLabel: String,
    val arabicOption: String,
    val englishOption: String,
    val newDeviceAlertsToggle: String,
    val newDeviceAlertsDesc: String,
    val backgroundMonitorToggle: String,
    val backgroundMonitorDesc: String,
    val clearDataButton: String,
    val clearDataConfirmTitle: String,
    val clearDataConfirmDesc: String,
    val confirmLabel: String,
    val cancelLabel: String,
    val credentialsRequiredError: String
) {
    fun statusText(status: ConnectionStatus): String = when (status) {
        ConnectionStatus.CONNECTED -> statusConnected
        ConnectionStatus.CONNECTING -> statusConnecting
        ConnectionStatus.DISCONNECTED -> statusDisconnected
        ConnectionStatus.AUTH_ERROR -> statusAuthError
        ConnectionStatus.UNREACHABLE -> statusUnreachable
        ConnectionStatus.TIMEOUT -> statusTimeout
        ConnectionStatus.ERROR -> statusError
    }

    fun formatTimestamp(millis: Long?): String {
        if (millis == null || millis <= 0L) return neverSynced
        val locale = if (language == AppLanguage.ARABIC) Locale.forLanguageTag("ar") else Locale.US
        return SimpleDateFormat("HH:mm:ss • dd/MM", locale).format(Date(millis))
    }

    fun formatDuration(seconds: Long?): String {
        if (seconds == null || seconds < 0L) return unavailable
        val days = seconds / 86400
        val hours = (seconds % 86400) / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (language == AppLanguage.ARABIC) {
            buildString {
                if (days > 0) append("${days}ي ")
                if (hours > 0 || days > 0) append("${hours}س ")
                if (mins > 0 || hours > 0 || days > 0) append("${mins}د ")
                if (days == 0L && hours == 0L) append("${secs}ث")
            }.trim()
        } else {
            buildString {
                if (days > 0) append("${days}d ")
                if (hours > 0 || days > 0) append("${hours}h ")
                if (mins > 0 || hours > 0 || days > 0) append("${mins}m ")
                if (days == 0L && hours == 0L) append("${secs}s")
            }.trim()
        }
    }

    fun formatBytes(bytes: Long?): String {
        if (bytes == null || bytes < 0L) return unavailable
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatSpeed(mbps: Double?): String {
        if (mbps == null || mbps < 0.0) return "—"
        return String.format(Locale.US, "%.2f", mbps)
    }

    companion object {
        fun forLanguage(language: AppLanguage): AppStrings =
            if (language == AppLanguage.ARABIC) Arabic else English

        val Arabic = AppStrings(
            language = AppLanguage.ARABIC,
            appBrand = "NET CONTROL",
            routerModelBadge = "ZTE ZXHN H108N",
            navHome = "الرئيسية",
            navDevices = "الأجهزة",
            navNotifications = "الإشعارات",
            navMonitor = "المراقبة",
            navSettings = "الإعدادات",

            statusConnected = "متصل بالراوتر",
            statusConnecting = "جاري الاتصال...",
            statusDisconnected = "غير متصل",
            statusAuthError = "فشل المصادقة",
            statusUnreachable = "الراوتر غير متاح",
            statusTimeout = "انتهت مهلة الاتصال",
            statusError = "خطأ في الاتصال",

            routerStatusTitle = "حالة الراوتر",
            connectedDevicesCount = "الأجهزة المتصلة",
            downloadSpeed = "سرعة التحميل",
            uploadSpeed = "سرعة الرفع",
            mbpsUnit = "Mbps",
            kbpsUnit = "kbps",
            unavailable = "غير متاح",
            lastSync = "آخر مزامنة",
            neverSynced = "لم تتم المزامنة بعد",
            syncNow = "تحديث الآن",
            syncing = "جاري التحديث...",
            networkActivity = "نشاط الشبكة الفعلي",
            newlyConnectedDevices = "الأجهزة المتصلة حديثاً",
            connectedDevicesPreview = "معاينة الأجهزة المتصلة",
            viewAll = "عرض الكل",
            configureRouterCta = "إعداد اتصال الراوتر",
            homeDisconnectedTitle = "الراوتر غير متصل حالياً",
            homeDisconnectedDesc = "انتقل إلى الإعدادات لإدخال عنوان IP الخاص براوتر ZTE ZXHN H108N وبيانات الدخول لبدء الفحص الفعلي للشبكة.",
            noActivitySamplesYet = "تظهر القراءات الفعلية بعد دورتي مزامنة على الأقل عند توفر عدادات WAN في الراوتر.",
            noNewDevicesRecently = "لم يتم اكتشاف اتصال أجهزة جديدة مؤخراً.",

            devicesTitle = "إدارة الأجهزة المتصلة",
            searchDevicesPlaceholder = "ابحث بالاسم أو IP أو MAC أو الشركة...",
            filterAll = "الكل",
            filterOnline = "متصل",
            filterOffline = "غير متصل",
            filterLimited = "محدد السرعة",
            onlineLabel = "متصل",
            offlineLabel = "غير متصل",
            unknownDevice = "جهاز بدون اسم",
            unknownManufacturer = "الشركة غير معروفة",
            randomizedMacLabel = "عنوان MAC عشوائي",
            wifiLabel = "Wi-Fi",
            ethernetLabel = "سلكي LAN",
            ipAddressLabel = "عنوان IP",
            macAddressLabel = "عنوان MAC",
            manufacturerLabel = "الشركة المصنعة",
            connectionTypeLabel = "نوع الاتصال",
            connectionDurationLabel = "مدة الاتصال",
            firstDetectedLabel = "أول اكتشاف",
            lastSeenLabel = "آخر ظهور",
            noDevicesTitle = "لا توجد أجهزة مكتشفة",
            noDevicesDesc = "اتصل براوتر ZTE ZXHN H108N لعرض الأجهزة الفعلية المتصلة بالشبكة دون أي بيانات وهمية.",
            noMatchingDevices = "لا توجد أجهزة تطابق معايير البحث الحالية.",

            deviceDetailsTitle = "تفاصيل الجهاز والتحكم بالسرعة",
            backLabel = "رجوع",
            deviceIdentitySection = "بيانات الجهاز الشبكية",
            speedControlSection = "التحكم اليدوي في سرعة الجهاز",
            speedControlSubtitle = "تحديد سرعة التحميل والرفع لهذا الجهاز بشكل منفصل عبر إعدادات QoS الفعلية في الراوتر.",
            currentAppliedLimit = "الحد المطبق حالياً في الراوتر",
            unlimitedLabel = "غير محدود",
            downloadLimitLabel = "حد سرعة التحميل (Mbps)",
            uploadLimitLabel = "حد سرعة الرفع (Mbps)",
            applyChanges = "تطبيق التغييرات",
            applyingToRouter = "جاري الإرسال والتحقق من الراوتر...",
            removeLimitUnlimited = "إزالة الحد / غير محدود",
            firmwareCapabilityTitle = "فحص إمكانيات نظام الراوتر",
            viewEndpointReport = "عرض تقرير فحص صفحات الراوتر",
            hideEndpointReport = "إخفاء تقرير الفحص",
            capabilityFullBadge = "مدعوم بالكامل (تحميل + رفع)",
            capabilityPartialBadge = "مدعوم جزئياً",
            capabilityPriorityOnlyBadge = "أولويات QoS فقط (بدون حد Mbps)",
            capabilityUnsupportedBadge = "غير مدعوم في هذا الإصدار",
            capabilityUnknownBadge = "لم يتم الفحص بعد",
            speedLimitVerifiedSuccess = "تم تطبيق حد السرعة والتحقق من حفظه فعلياً في إعدادات الراوتر.",
            speedLimitRemovedSuccess = "تمت إزالة حد السرعة والتحقق من عودة الجهاز إلى وضع غير محدود في الراوتر.",
            speedControlRequiresConnection = "يجب الاتصال بالراوتر أولاً لتطبيق أو إزالة حدود السرعة.",
            speedControlUnsupportedHint = "لا يقوم التطبيق بتغيير الأرقام محلياً بشكل وهمي؛ نظام هذا الراوتر لا يدعم تحديد سرعة Mbps لكل جهاز عبر واجهة الإدارة.",
            invalidSpeedValue = "أدخل قيمة سرعة رقمية صالحة أكبر من 0.",
            noDataQuotaPolicyNote = "تحكم يدوي فقط في سرعة التحميل والرفع — بدون حصص استهلاك أو فصل تلقائي.",

            notificationsTitle = "إشعارات الأجهزة الجديدة",
            markAllRead = "تحديد الكل كمقروء",
            clearAll = "مسح السجل",
            notificationPermissionTitle = "تفعيل إشعارات أندرويد",
            notificationPermissionDesc = "اسمح بالإشعارات لتنبيهك فور اتصال جهاز جديد براوتر ZTE ZXHN H108N.",
            grantPermission = "السماح بالإشعارات",
            newDeviceDetectedEvent = "تم اكتشاف اتصال جهاز جديد",
            noNotificationsTitle = "لا توجد إشعارات بعد",
            noNotificationsDesc = "عند اتصال أي جهاز جديد بالراوتر سيتم تسجيله هنا مع عنوان MAC و IP وإرسال إشعار فوري.",
            unreadBadge = "جديد",

            monitorTitle = "مراقبة الشبكة",
            liveThroughput = "معدل النقل الفعلي",
            trafficHistoryChart = "سجل نشاط الشبكة (Mbps)",
            dslLineRates = "سرعة خط DSL من الراوتر",
            dslDownstream = "مزامنة التحميل",
            dslUpstream = "مزامنة الرفع",
            totalReceived = "إجمالي المستلم (WAN)",
            totalSent = "إجمالي المرسل (WAN)",
            wanIpLabel = "عنوان WAN IP",
            pollIntervalLabel = "معدل التحديث التلقائي",
            secondsUnit = "ث",
            countersUnavailableNote = "عدادات حركة WAN غير متاحة من هذا الإصدار أو لم يتم الاتصال بعد.",

            settingsTitle = "اتصال الراوتر والإعدادات",
            routerConnectionSection = "إعدادات الاتصال براوتر ZTE ZXHN H108N",
            routerIpLabel = "عنوان IP للراوتر",
            routerIpHint = "192.168.1.1",
            usernameLabel = "اسم المستخدم",
            passwordLabel = "كلمة المرور",
            useHttpsLabel = "استخدام HTTPS (إن كان مفعلاً بالراوتر)",
            secureVaultNote = "يتم تشفير بيانات الدخول محلياً عبر Android Keystore (AES-256-GCM) ولا تُحفظ كنص مكشوف أبداً.",
            connectButton = "اتصال بالراوتر",
            disconnectButton = "قطع الاتصال",
            testConnectionButton = "اختبار الاتصال",
            testingConnection = "جاري فحص الاتصال...",
            connectionTestResultTitle = "نتيجة اختبار الاتصال",
            firmwareDiagnosticsSection = "معلومات الراوتر وفحص القدرات",
            modelLabel = "الطراز",
            firmwareVersionLabel = "إصدار النظام",
            hardwareVersionLabel = "إصدار العتاد",
            serialNumberLabel = "الرقم التسلسلي",
            uptimeLabel = "مدة التشغيل",
            authMethodLabel = "طريقة المصادقة",
            supportedLabel = "مدعوم",
            notSupportedLabel = "غير مدعوم",
            deviceDiscoveryFeature = "اكتشاف الأجهزة (LAN/DHCP)",
            wlanClientsFeature = "أجهزة الواي فاي (WLAN)",
            trafficCountersFeature = "عدادات سرعة الشبكة (WAN)",
            perDeviceSpeedLimitFeature = "تحديد سرعة كل جهاز (QoS)",
            preferencesSection = "تفضيلات التطبيق والمراقبة",
            languageLabel = "لغة الواجهة",
            arabicOption = "العربية",
            englishOption = "English",
            newDeviceAlertsToggle = "إشعارات الأجهزة الجديدة",
            newDeviceAlertsDesc = "إرسال إشعار أندرويد عند اتصال جهاز جديد بالشبكة.",
            backgroundMonitorToggle = "المراقبة الدورية في الخلفية",
            backgroundMonitorDesc = "فحص ذكي كل 15 دقيقة عبر WorkManager على شبكة Wi-Fi فقط لتوفير البطارية.",
            clearDataButton = "مسح بيانات الدخول والسجل المحلي",
            clearDataConfirmTitle = "مسح البيانات المحفوظة؟",
            clearDataConfirmDesc = "سيتم قطع الاتصال ومسح بيانات الدخول المشفرة وقائمة الأجهزة وسجل الإشعارات المحفوظة محلياً.",
            confirmLabel = "تأكيد المسح",
            cancelLabel = "إلغاء",
            credentialsRequiredError = "يرجى إدخال اسم المستخدم وكلمة المرور للراوتر."
        )

        val English = AppStrings(
            language = AppLanguage.ENGLISH,
            appBrand = "NET CONTROL",
            routerModelBadge = "ZTE ZXHN H108N",
            navHome = "Home",
            navDevices = "Devices",
            navNotifications = "Alerts",
            navMonitor = "Monitor",
            navSettings = "Settings",

            statusConnected = "Connected",
            statusConnecting = "Connecting...",
            statusDisconnected = "Disconnected",
            statusAuthError = "Auth Failed",
            statusUnreachable = "Unreachable",
            statusTimeout = "Timed Out",
            statusError = "Error",

            routerStatusTitle = "Router Status",
            connectedDevicesCount = "Connected Devices",
            downloadSpeed = "Download Speed",
            uploadSpeed = "Upload Speed",
            mbpsUnit = "Mbps",
            kbpsUnit = "kbps",
            unavailable = "Unavailable",
            lastSync = "Last Sync",
            neverSynced = "Not synced yet",
            syncNow = "Sync Now",
            syncing = "Syncing...",
            networkActivity = "Live Network Activity",
            newlyConnectedDevices = "Newly Connected Devices",
            connectedDevicesPreview = "Connected Devices Preview",
            viewAll = "View All",
            configureRouterCta = "Configure Router Connection",
            homeDisconnectedTitle = "Router Not Connected",
            homeDisconnectedDesc = "Open Settings to enter your ZTE ZXHN H108N router IP and admin credentials to inspect and manage your real network.",
            noActivitySamplesYet = "Real speed readings appear after two sync intervals when router WAN counters are available.",
            noNewDevicesRecently = "No new device connections detected recently.",

            devicesTitle = "Connected Devices",
            searchDevicesPlaceholder = "Search by name, IP, MAC, or vendor...",
            filterAll = "All",
            filterOnline = "Online",
            filterOffline = "Offline",
            filterLimited = "Limited",
            onlineLabel = "Online",
            offlineLabel = "Offline",
            unknownDevice = "Unnamed Device",
            unknownManufacturer = "Unknown Vendor",
            randomizedMacLabel = "Randomized MAC",
            wifiLabel = "Wi-Fi",
            ethernetLabel = "Ethernet",
            ipAddressLabel = "IP Address",
            macAddressLabel = "MAC Address",
            manufacturerLabel = "Manufacturer",
            connectionTypeLabel = "Connection",
            connectionDurationLabel = "Duration",
            firstDetectedLabel = "First Detected",
            lastSeenLabel = "Last Seen",
            noDevicesTitle = "No Discovered Devices",
            noDevicesDesc = "Connect to your ZTE ZXHN H108N router to display actual connected devices — no placeholder data is used.",
            noMatchingDevices = "No devices match your current filter.",

            deviceDetailsTitle = "Device Details & Speed Control",
            backLabel = "Back",
            deviceIdentitySection = "Device Network Identity",
            speedControlSection = "Manual Device Speed Control",
            speedControlSubtitle = "Set separate Download and Upload limits in Mbps directly on the router's QoS / Traffic Control table.",
            currentAppliedLimit = "Current Verified Router Limit",
            unlimitedLabel = "Unlimited",
            downloadLimitLabel = "Download Limit (Mbps)",
            uploadLimitLabel = "Upload Limit (Mbps)",
            applyChanges = "Apply Changes",
            applyingToRouter = "Applying & verifying on router...",
            removeLimitUnlimited = "Remove Limit / Unlimited",
            firmwareCapabilityTitle = "Router Firmware Capability Check",
            viewEndpointReport = "Inspect Probed Router Endpoints",
            hideEndpointReport = "Hide Endpoint Report",
            capabilityFullBadge = "Full Support (DL + UL)",
            capabilityPartialBadge = "Partial Support",
            capabilityPriorityOnlyBadge = "Priority QoS Only (No Mbps Cap)",
            capabilityUnsupportedBadge = "Unsupported by Firmware",
            capabilityUnknownBadge = "Not Inspected",
            speedLimitVerifiedSuccess = "Speed limit applied and verified in the router's live QoS configuration.",
            speedLimitRemovedSuccess = "Speed limit removed and verified as Unlimited on the router.",
            speedControlRequiresConnection = "Connect to the router first to apply or remove speed limits.",
            speedControlUnsupportedHint = "NET CONTROL never fakes local numbers: this router firmware does not expose per-device Mbps rate caps.",
            invalidSpeedValue = "Enter a valid numeric speed limit greater than 0.",
            noDataQuotaPolicyNote = "Manual Download/Upload rate limits only — no usage quotas or automatic disconnection.",

            notificationsTitle = "New Device Alerts",
            markAllRead = "Mark All Read",
            clearAll = "Clear Log",
            notificationPermissionTitle = "Enable Android Notifications",
            notificationPermissionDesc = "Grant notification access to receive alerts immediately when a new device connects.",
            grantPermission = "Allow Notifications",
            newDeviceDetectedEvent = "New device connected",
            noNotificationsTitle = "No Alerts Yet",
            noNotificationsDesc = "Newly detected devices will be recorded here with MAC address, IP, and vendor details.",
            unreadBadge = "NEW",

            monitorTitle = "Network Monitor",
            liveThroughput = "Real-Time Throughput",
            trafficHistoryChart = "Network Activity History (Mbps)",
            dslLineRates = "Router DSL Sync Rates",
            dslDownstream = "DSL Downstream",
            dslUpstream = "DSL Upstream",
            totalReceived = "Total WAN Received",
            totalSent = "Total WAN Sent",
            wanIpLabel = "WAN IP Address",
            pollIntervalLabel = "Auto-Refresh Interval",
            secondsUnit = "s",
            countersUnavailableNote = "WAN traffic byte counters are unavailable from this firmware or router is disconnected.",

            settingsTitle = "Router Connection & Settings",
            routerConnectionSection = "ZTE ZXHN H108N Router Configuration",
            routerIpLabel = "Router IP Address",
            routerIpHint = "192.168.1.1",
            usernameLabel = "Username",
            passwordLabel = "Password",
            useHttpsLabel = "Use HTTPS (if enabled on router)",
            secureVaultNote = "Credentials are encrypted locally with Android Keystore (AES-256-GCM) and never hardcoded or stored in plaintext.",
            connectButton = "Connect to Router",
            disconnectButton = "Disconnect",
            testConnectionButton = "Test Connection",
            testingConnection = "Testing connection...",
            connectionTestResultTitle = "Connection Test Result",
            firmwareDiagnosticsSection = "Firmware & Probed Capabilities",
            modelLabel = "Model",
            firmwareVersionLabel = "Firmware",
            hardwareVersionLabel = "Hardware",
            serialNumberLabel = "Serial Number",
            uptimeLabel = "Uptime",
            authMethodLabel = "Auth Method",
            supportedLabel = "Supported",
            notSupportedLabel = "Unsupported",
            deviceDiscoveryFeature = "Device Discovery (LAN/DHCP)",
            wlanClientsFeature = "Wi-Fi Clients (WLAN)",
            trafficCountersFeature = "WAN Traffic Counters",
            perDeviceSpeedLimitFeature = "Per-Device Speed Limit (QoS)",
            preferencesSection = "App & Monitoring Preferences",
            languageLabel = "Interface Language",
            arabicOption = "العربية",
            englishOption = "English",
            newDeviceAlertsToggle = "New Device Notifications",
            newDeviceAlertsDesc = "Show an Android notification whenever a new device connects.",
            backgroundMonitorToggle = "Background Monitoring",
            backgroundMonitorDesc = "Battery-friendly 15-min WorkManager check on local Wi-Fi only.",
            clearDataButton = "Clear Saved Credentials & Local Cache",
            clearDataConfirmTitle = "Clear Saved Data?",
            clearDataConfirmDesc = "This disconnects from the router and deletes encrypted credentials, cached devices, and alert history.",
            confirmLabel = "Confirm Clear",
            cancelLabel = "Cancel",
            credentialsRequiredError = "Please enter the router username and password."
        )
    }
}

val LocalStrings = staticCompositionLocalOf { AppStrings.Arabic }
