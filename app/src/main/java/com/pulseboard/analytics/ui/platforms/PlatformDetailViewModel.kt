package com.pulseboard.analytics.ui.platforms

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.data.api.ConnectionDto
import com.pulseboard.analytics.data.api.PlatformAnalyticsDto
import com.pulseboard.analytics.data.model.DateRange
import com.pulseboard.analytics.data.model.Metric
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.data.model.RangePreset
import kotlinx.coroutines.launch
import java.time.LocalDate

data class PlatformDetailUiState(
    val range: DateRange = DateRange.of(RangePreset.LAST_30),
    val metric: Metric = Metric.VIEWS,
    val analytics: PlatformAnalyticsDto? = null,
    val connection: ConnectionDto? = null,
    val loading: Boolean = true,
    val syncing: Boolean = false,
    val error: ApiResult.Err? = null,
    val syncMessage: String? = null,
)

class PlatformDetailViewModel(
    private val container: AppContainer,
    private val platform: Platform,
) : ViewModel() {

    private val repo = container.repository

    var state by mutableStateOf(PlatformDetailUiState())
        private set

    init {
        load()
    }

    fun setPreset(preset: RangePreset) {
        if (preset == RangePreset.CUSTOM) return
        state = state.copy(range = DateRange.of(preset))
        load()
    }

    fun setCustomRange(from: LocalDate, to: LocalDate) {
        state = state.copy(range = DateRange.custom(from, to))
        load()
    }

    fun setMetric(metric: Metric) {
        state = state.copy(metric = metric)
    }

    fun retry() = load()

    fun sync() {
        viewModelScope.launch {
            val connection = state.connection ?: run {
                state = state.copy(syncMessage = "Connect $platform.label first.")
                return@launch
            }
            state = state.copy(syncing = true, syncMessage = null)
            when (val result = repo.syncConnection(connection.id)) {
                is ApiResult.Ok -> {
                    state = state.copy(syncing = false, connection = result.data, syncMessage = "Synced ${platform.label}")
                    load()
                }
                is ApiResult.Err -> state = state.copy(syncing = false, syncMessage = result.message)
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            val analytics = repo.platformAnalytics(platform, state.range)
            val connections = repo.connections()
            val connection = (connections as? ApiResult.Ok)?.data?.firstOrNull { it.platform == platform.id }
            when (analytics) {
                is ApiResult.Err -> state = state.copy(loading = false, error = analytics, connection = connection)
                is ApiResult.Ok -> state = state.copy(
                    loading = false,
                    analytics = analytics.data,
                    connection = connection,
                    error = null,
                )
            }
        }
    }
}
