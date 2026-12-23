package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.mutableStateOf
import com.example.monitoring.NewDeviceNotifier
import com.example.ui.NetControlApp
import com.example.ui.NetControlViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: NetControlViewModel by viewModels {
        val container = (application as NetControlApplication).container
        NetControlViewModel.Factory(
            repository = container.routerRepository,
            backgroundScheduler = container.backgroundMonitorScheduler
        )
    }

    private val deepLinkDeviceMac = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        handleNotificationIntent(intent)

        setContent {
            NetControlApp(
                viewModel = viewModel,
                initialDeviceMac = deepLinkDeviceMac.value
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        viewModel.setForegroundActive(true)
    }

    override fun onStop() {
        super.onStop()
        viewModel.setForegroundActive(false)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val mac = intent?.getStringExtra(NewDeviceNotifier.EXTRA_DEVICE_MAC)
        if (!mac.isNullOrBlank()) {
            deepLinkDeviceMac.value = mac
        }
    }
}
