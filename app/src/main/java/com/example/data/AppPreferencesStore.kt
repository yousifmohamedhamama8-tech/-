package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "net_control_app_prefs"
)

enum class AppLanguage(val code: String) {
    ARABIC("ar"),
    ENGLISH("en");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: ARABIC
    }
}

data class AppPreferences(
    val language: AppLanguage = AppLanguage.ARABIC,
    val notificationsEnabled: Boolean = true,
    val backgroundMonitoringEnabled: Boolean = false,
    val foregroundPollIntervalSeconds: Int = 10
)

class AppPreferencesStore(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("app_language")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val BACKGROUND_MONITORING_ENABLED = booleanPreferencesKey("background_monitoring_enabled")
        val POLL_INTERVAL_SECONDS = intPreferencesKey("poll_interval_seconds")
    }

    val preferencesFlow: Flow<AppPreferences> = context.appPrefsDataStore.data.map { prefs ->
        AppPreferences(
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE]),
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            backgroundMonitoringEnabled = prefs[Keys.BACKGROUND_MONITORING_ENABLED] ?: false,
            foregroundPollIntervalSeconds = (prefs[Keys.POLL_INTERVAL_SECONDS] ?: 10).coerceIn(5, 60)
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.appPrefsDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.appPrefsDataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setBackgroundMonitoringEnabled(enabled: Boolean) {
        context.appPrefsDataStore.edit { it[Keys.BACKGROUND_MONITORING_ENABLED] = enabled }
    }

    suspend fun setForegroundPollIntervalSeconds(seconds: Int) {
        context.appPrefsDataStore.edit { it[Keys.POLL_INTERVAL_SECONDS] = seconds.coerceIn(5, 60) }
    }
}
