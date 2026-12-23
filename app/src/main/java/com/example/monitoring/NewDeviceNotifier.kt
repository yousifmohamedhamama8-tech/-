package com.example.monitoring

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AppLanguage
import com.example.data.NotificationEventEntity

/**
 * Posts localized Android notifications for newly connected router devices.
 * Uses a deterministic notification ID derived from [NotificationEventEntity.connectionSessionKey]
 * to prevent duplicate notifications for the same connection event.
 */
class NewDeviceNotifier(private val context: Context) {

    fun ensureChannelCreated() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_new_device_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_new_device_desc)
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun notifyNewDevice(event: NotificationEventEntity, language: AppLanguage): Boolean {
        ensureChannelCreated()
        if (!hasNotificationPermission()) return false

        val isArabic = language == AppLanguage.ARABIC
        val displayName = event.deviceName.ifBlank {
            if (isArabic) "جهاز غير معروف" else "Unknown Device"
        }
        val title = if (isArabic) {
            "اتصال جهاز جديد بالراوتر"
        } else {
            "New Device Connected"
        }

        val vendorPart = event.manufacturer?.takeIf { it.isNotBlank() }?.let { vendor ->
            if (isArabic) " • الشركة: $vendor" else " • Vendor: $vendor"
        }.orEmpty()

        val summaryText = if (isArabic) {
            "$displayName (${event.ipAddress.ifBlank { "بدون IP" }})"
        } else {
            "$displayName (${event.ipAddress.ifBlank { "No IP" }})"
        }

        val bigText = if (isArabic) {
            "الجهاز: $displayName\nعنوان IP: ${event.ipAddress.ifBlank { "غير متاح" }}\nعنوان MAC: ${event.macAddress}$vendorPart"
        } else {
            "Device: $displayName\nIP Address: ${event.ipAddress.ifBlank { "Unavailable" }}\nMAC Address: ${event.macAddress}$vendorPart"
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DEVICE_MAC, event.macAddress)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            event.connectionSessionKey.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(summaryText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(
                notificationIdFor(event.connectionSessionKey),
                notification
            )
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun notificationIdFor(sessionKey: String): Int =
        (sessionKey.hashCode() and 0x7FFFFFFF).coerceAtLeast(1000)

    companion object {
        const val CHANNEL_ID = "net_control_new_devices"
        const val EXTRA_DEVICE_MAC = "extra_device_mac"
    }
}
