package com.pulseboard.analytics.ui.platforms

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.data.api.ConnectionDto
import com.pulseboard.analytics.data.api.PlatformInfoDto
import kotlinx.coroutines.launch

data class PlatformsUiState(
    val platforms: List<PlatformInfoDto> = emptyList(),
    val connections: List<ConnectionDto> = emptyList(),
    val loading: Boolean = true,
    val error: ApiResult.Err? = null,
)

class PlatformsViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository

    var state by mutableStateOf(PlatformsUiState())
        private set

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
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
                error = null,
            )
        }
    }
}
