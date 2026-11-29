package com.pulseboard.analytics.ui.connections

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.data.api.ConnectionDto
import com.pulseboard.analytics.data.api.PlatformInfoDto
import com.pulseboard.analytics.data.model.Platform
import kotlinx.coroutines.launch

const val OAUTH_REDIRECT_URI = "pulseboard://oauth/callback"

data class ConnectionsUiState(
    val platforms: List<PlatformInfoDto> = emptyList(),
    val connections: List<ConnectionDto> = emptyList(),
    val loading: Boolean = true,
    val error: ApiResult.Err? = null,
    val busyPlatform: String? = null,
    val busyConnection: String? = null,
    val message: String? = null,
    val messageIsError: Boolean = false,
    val authIssue: ApiResult.Err? = null,
    val pendingUrl: String? = null,
    val syncingAll: Boolean = false,
)

class ConnectionsViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository
    val deepLinks = container.deepLinks

    var state by mutableStateOf(ConnectionsUiState())
        private set

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            state = state.copy(loading = state.connections.isEmpty() && state.platforms.isEmpty(), error = null)
            val platforms = repo.platforms()
            if (platforms is ApiResult.Err) {
                state = state.copy(loading = false, error = platforms)
                return@launch
            }
            val connections = repo.connections()
            state = state.copy(
                loading = false,
                platforms = (platforms as ApiResult.Ok).data,
                connections = (connections as? ApiResult.Ok)?.data ?: emptyList(),
                error = (connections as? ApiResult.Err),
            )
        }
    }

    fun connect(platform: Platform) {
        if (state.busyPlatform != null) return
        state = state.copy(busyPlatform = platform.id, message = null, authIssue = null)
        viewModelScope.launch {
            when (val result = repo.startOAuth(platform, OAUTH_REDIRECT_URI)) {
                is ApiResult.Ok -> state = state.copy(busyPlatform = null, pendingUrl = result.data.authorizeUrl)
                is ApiResult.Err -> state = state.copy(busyPlatform = null, authIssue = result)
            }
        }
    }

    fun consumePendingUrl() {
        state = state.copy(pendingUrl = null)
    }

    fun clearAuthIssue() {
        state = state.copy(authIssue = null)
    }

    fun onOAuthReturned() {
        state = state.copy(message = "Checking connection status…", messageIsError = false)
        load()
    }

    fun disconnect(connection: ConnectionDto) {
        viewModelScope.launch {
            state = state.copy(busyConnection = connection.id, message = null)
            when (val result = repo.disconnect(connection.id)) {
                is ApiResult.Ok -> {
                    state = state.copy(
                        busyConnection = null,
                        message = "Disconnected ${connection.handle.ifBlank { connection.platform }}. Its stored tokens were revoked on the server.",
                    )
                    load()
                }
                is ApiResult.Err -> state = state.copy(busyConnection = null, message = result.message, messageIsError = true)
            }
        }
    }

    fun sync(connection: ConnectionDto) {
        viewModelScope.launch {
            state = state.copy(busyConnection = connection.id, message = null)
            when (val result = repo.syncConnection(connection.id)) {
                is ApiResult.Ok -> {
                    state = state.copy(
                        busyConnection = null,
                        message = "Synced ${connection.handle.ifBlank { connection.platform }} just now.",
                    )
                    load()
                }
                is ApiResult.Err -> state = state.copy(busyConnection = null, message = result.message, messageIsError = true)
            }
        }
    }

    fun syncAll() {
        viewModelScope.launch {
            state = state.copy(syncingAll = true, message = null)
            when (val result = repo.syncAllConnections()) {
                is ApiResult.Ok -> state = state.copy(
                    syncingAll = false,
                    message = "Refreshed ${result.data} connection${if (result.data == 1) "" else "s"}.",
                )
                is ApiResult.Err -> state = state.copy(syncingAll = false, message = result.message, messageIsError = true)
            }
            load()
        }
    }

    fun dismissMessage() {
        state = state.copy(message = null)
    }
}
