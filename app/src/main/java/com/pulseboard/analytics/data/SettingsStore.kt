package com.pulseboard.analytics.data

import android.content.Context
import com.pulseboard.analytics.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val themeMode: String = "dark",
    val serverUrl: String = BuildConfig.DEFAULT_API_BASE_URL,
    val lastRange: String = "30d",
    val notificationsEnabled: Boolean = true,
    val lastPlatform: String? = null,
)

class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("pulse_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun read(): AppSettings = AppSettings(
        themeMode = prefs.getString(KEY_THEME, "dark") ?: "dark",
        serverUrl = prefs.getString(KEY_SERVER, BuildConfig.DEFAULT_API_BASE_URL) ?: BuildConfig.DEFAULT_API_BASE_URL,
        lastRange = prefs.getString(KEY_RANGE, "30d") ?: "30d",
        notificationsEnabled = prefs.getBoolean(KEY_NOTIFS, true),
        lastPlatform = prefs.getString(KEY_PLATFORM, null),
    )

    fun current(): AppSettings = _settings.value

    fun setThemeMode(mode: String) = update { it.copy(themeMode = mode) }

    fun setServerUrl(url: String) = update { it.copy(serverUrl = url.trim()) }

    fun setLastRange(rangeKey: String) = update { it.copy(lastRange = rangeKey) }

    fun setNotificationsEnabled(enabled: Boolean) = update { it.copy(notificationsEnabled = enabled) }

    fun setLastPlatform(platform: String?) = update { it.copy(lastPlatform = platform) }

    private fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        prefs.edit()
            .putString(KEY_THEME, next.themeMode)
            .putString(KEY_SERVER, next.serverUrl)
            .putString(KEY_RANGE, next.lastRange)
            .putBoolean(KEY_NOTIFS, next.notificationsEnabled)
            .putString(KEY_PLATFORM, next.lastPlatform)
            .apply()
        _settings.value = next
    }

    private companion object {
        const val KEY_THEME = "theme_mode"
        const val KEY_SERVER = "server_url"
        const val KEY_RANGE = "last_range"
        const val KEY_NOTIFS = "notifications_enabled"
        const val KEY_PLATFORM = "last_platform"
    }
}
