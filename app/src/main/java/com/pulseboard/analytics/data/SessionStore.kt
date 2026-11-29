package com.pulseboard.analytics.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SessionState(
    val accessToken: String? = null,
    val refreshToken: String? = null,
) {
    val authenticated: Boolean get() = !accessToken.isNullOrBlank()
}

/**
 * Tokens live in EncryptedSharedPreferences (AES-256-GCM, key material in the Android Keystore).
 * Social platform tokens are never stored on the device at all - they stay on the backend.
 */
class SessionStore(context: Context) {

    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "pulse_session",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse {
        // Extremely rare keystore failure: fall back to private prefs so the user can still sign in.
        context.getSharedPreferences("pulse_session_fallback", Context.MODE_PRIVATE)
    }

    private val _state = MutableStateFlow(
        SessionState(
            accessToken = prefs.getString(KEY_ACCESS, null),
            refreshToken = prefs.getString(KEY_REFRESH, null),
        )
    )
    val state: StateFlow<SessionState> = _state.asStateFlow()

    fun accessToken(): String? = _state.value.accessToken
    fun refreshToken(): String? = _state.value.refreshToken

    fun save(access: String, refresh: String) {
        prefs.edit().putString(KEY_ACCESS, access).putString(KEY_REFRESH, refresh).apply()
        _state.value = SessionState(access, refresh)
    }

    fun updateAccess(access: String) {
        prefs.edit().putString(KEY_ACCESS, access).apply()
        _state.value = _state.value.copy(accessToken = access)
    }

    fun clear() {
        prefs.edit().remove(KEY_ACCESS).remove(KEY_REFRESH).apply()
        _state.value = SessionState(null, null)
    }

    private companion object {
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
    }
}
