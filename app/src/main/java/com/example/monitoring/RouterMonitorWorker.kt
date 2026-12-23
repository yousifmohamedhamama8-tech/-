package com.example.monitoring

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.NetControlApplication

/**
 * Battery-conscious periodic WorkManager task that checks the ZTE ZXHN H108N router
 * for newly connected devices only when the phone is on a local Wi-Fi or Ethernet network.
 */
class RouterMonitorWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!isOnLocalNetwork(applicationContext)) {
            return Result.success()
        }

        val app = applicationContext as? NetControlApplication ?: return Result.success()
        val repository = app.container.routerRepository

        return try {
            repository.runBackgroundCheckOnce()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    private fun isOnLocalNetwork(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }
}
