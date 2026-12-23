package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppLanguage
import com.example.data.AppPreferences
import com.example.data.AppPreferencesStore
import com.example.data.NetControlDatabase
import com.example.data.RouterRepository
import com.example.data.SecureCredentialStore
import com.example.monitoring.NewDeviceNotifier
import com.example.router.DeviceConnectionType
import com.example.router.RouterDiscoveredDevice
import com.example.router.ZteRouterClient
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36]) // Pinned to 36 for Robolectric 4.16.1 compatibility
class NewDeviceDetectionRobolectricTest {

    private lateinit var context: Context
    private lateinit var database: NetControlDatabase
    private lateinit var repository: RouterRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, NetControlDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = RouterRepository(
            routerClient = ZteRouterClient(allowLoopbackForTesting = true),
            database = database,
            credentialStore = SecureCredentialStore(context),
            preferencesStore = AppPreferencesStore(context),
            notifier = NewDeviceNotifier(context)
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `app name resource matches Net Control`() {
        assertEquals("Net Control", context.getString(R.string.app_name))
    }

    @Test
    fun `detects brand new devices without duplicate alerts and handles offline-to-online reconnects`() = runBlocking {
        val prefs = AppPreferences(language = AppLanguage.ARABIC, notificationsEnabled = false)

        val baselineDevice = RouterDiscoveredDevice(
            macAddress = "F4:5C:89:10:20:30",
            ipAddress = "192.168.1.10",
            hostname = "iPhone-Home",
            manufacturer = "Apple",
            isRandomizedMac = false,
            isOnline = true,
            connectionType = DeviceConnectionType.WIFI,
            connectionDurationSeconds = 500
        )

        // 1. Initial baseline sync populates devices without alert spam
        repository.reconcileDevicesAndNotify(listOf(baselineDevice), 1_000L, prefs)
        assertEquals(1, database.deviceDao().getAllDevicesSnapshot().size)
        assertEquals(0, database.notificationEventDao().observeAllEvents().first().size)

        // 2. A brand-new device connects -> generates exactly ONE notification event
        val guestDevice = RouterDiscoveredDevice(
            macAddress = "50:01:BB:44:55:66",
            ipAddress = "192.168.1.25",
            hostname = "Galaxy-Guest",
            manufacturer = "Samsung",
            isRandomizedMac = false,
            isOnline = true,
            connectionType = DeviceConnectionType.WIFI,
            connectionDurationSeconds = 12
        )
        repository.reconcileDevicesAndNotify(listOf(baselineDevice, guestDevice), 2_000L, prefs)

        val eventsAfterJoin = database.notificationEventDao().observeAllEvents().first()
        assertEquals(1, eventsAfterJoin.size)
        assertEquals("50:01:BB:44:55:66", eventsAfterJoin[0].macAddress)
        assertEquals("192.168.1.25", eventsAfterJoin[0].ipAddress)
        assertEquals("Samsung", eventsAfterJoin[0].manufacturer)

        // 3. Repeated sync with same online devices MUST NOT create duplicate notifications
        repository.reconcileDevicesAndNotify(listOf(baselineDevice, guestDevice), 3_000L, prefs)
        repository.reconcileDevicesAndNotify(listOf(baselineDevice, guestDevice), 4_000L, prefs)
        assertEquals(1, database.notificationEventDao().observeAllEvents().first().size)

        // 4. Guest device disconnects -> marked offline
        repository.reconcileDevicesAndNotify(listOf(baselineDevice), 5_000L, prefs)
        val offlineGuest = database.deviceDao().getDeviceByMac("50:01:BB:44:55:66")
        assertFalse(offlineGuest!!.isOnline)

        // 5. Guest device reconnects later -> triggers a new connection event with new session key
        repository.reconcileDevicesAndNotify(listOf(baselineDevice, guestDevice), 6_000L, prefs)
        val reconnectedGuest = database.deviceDao().getDeviceByMac("50:01:BB:44:55:66")
        assertTrue(reconnectedGuest!!.isOnline)
        assertEquals(2, database.notificationEventDao().observeAllEvents().first().size)
    }
}
