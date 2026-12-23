package com.example

import android.app.Application
import com.example.data.AppPreferencesStore
import com.example.data.NetControlDatabase
import com.example.data.RouterRepository
import com.example.data.SecureCredentialStore
import com.example.monitoring.BackgroundMonitorScheduler
import com.example.monitoring.NewDeviceNotifier
import com.example.router.ZteRouterClient

class AppContainer(application: Application) {
    val database: NetControlDatabase = NetControlDatabase.getInstance(application)
    val credentialStore: SecureCredentialStore = SecureCredentialStore(application)
    val preferencesStore: AppPreferencesStore = AppPreferencesStore(application)
    val notifier: NewDeviceNotifier = NewDeviceNotifier(application).apply { ensureChannelCreated() }
    val backgroundMonitorScheduler: BackgroundMonitorScheduler = BackgroundMonitorScheduler(application)
    val routerClient: ZteRouterClient = ZteRouterClient()

    val routerRepository: RouterRepository = RouterRepository(
        routerClient = routerClient,
        database = database,
        credentialStore = credentialStore,
        preferencesStore = preferencesStore,
        notifier = notifier
    )
}

class NetControlApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
