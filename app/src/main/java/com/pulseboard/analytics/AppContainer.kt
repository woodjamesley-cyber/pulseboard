package com.pulseboard.analytics

import android.content.Context
import com.pulseboard.analytics.data.ApiClientHolder
import com.pulseboard.analytics.data.Repository
import com.pulseboard.analytics.data.SessionStore
import com.pulseboard.analytics.data.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow

class DeepLinkEvent(val uri: String, val receivedAt: Long = System.currentTimeMillis())

/**
 * Tiny manual dependency container. One instance per process, created in [PulseboardApp].
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val settings = SettingsStore(context.applicationContext)
    val session = SessionStore(context.applicationContext)
    val apiClient = ApiClientHolder.create(session) { settings.current().serverUrl }
    val repository = Repository(apiClient, session, settings)

    /** OAuth redirects arrive as pulseboard://oauth/callback?... and wake the connections screen. */
    val deepLinks = MutableStateFlow<DeepLinkEvent?>(null)
}
