package com.pulseboard.analytics.ui.analytics

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.data.api.ConnectionDto
import com.pulseboard.analytics.data.api.InsightsDto
import com.pulseboard.analytics.data.api.OverviewDto
import com.pulseboard.analytics.data.api.TimeseriesDto
import com.pulseboard.analytics.data.model.DateRange
import com.pulseboard.analytics.data.model.Metric
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.data.model.RangePreset
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate

data class AnalyticsUiState(
    val range: DateRange = DateRange.of(RangePreset.LAST_30),
    val metric: Metric = Metric.VIEWS,
    val overview: OverviewDto? = null,
    val trend: TimeseriesDto? = null,
    val insights: InsightsDto? = null,
    val connections: List<ConnectionDto> = emptyList(),
    val compareA: Platform? = null,
    val compareB: Platform? = null,
    val compareTrendA: TimeseriesDto? = null,
    val compareTrendB: TimeseriesDto? = null,
    val loading: Boolean = true,
    val comparing: Boolean = false,
    val error: ApiResult.Err? = null,
)

class AnalyticsViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository

    var state by mutableStateOf(AnalyticsUiState())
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
        if (metric == state.metric) return
        state = state.copy(metric = metric)
        loadTrend()
    }

    fun setCompareA(platform: Platform) {
        state = state.copy(compareA = platform)
        loadCompare()
    }

    fun setCompareB(platform: Platform) {
        state = state.copy(compareB = platform)
        loadCompare()
    }

    fun retry() = load()

    fun load() {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            val overview = repo.overview(state.range)
            if (overview is ApiResult.Err) {
                state = state.copy(loading = false, error = overview)
                return@launch
            }
            val trend = repo.timeseries(state.metric.key, state.range, splitByPlatform = true)
            val insights = repo.insights(state.range)
            val connections = repo.connections()
            val connected = (connections as? ApiResult.Ok)?.data ?: state.connections
            val platforms = connected.mapNotNull { Platform.fromId(it.platform) }.distinct()
            val a = state.compareA ?: platforms.getOrNull(0)
            val b = state.compareB ?: platforms.getOrNull(1)
            state = state.copy(
                loading = false,
                overview = (overview as ApiResult.Ok).data,
                trend = (trend as? ApiResult.Ok)?.data,
                insights = (insights as? ApiResult.Ok)?.data,
                connections = connected,
                compareA = a,
                compareB = b,
                error = null,
            )
            if (a != null && b != null) loadCompare()
        }
    }

    private fun loadTrend() {
        viewModelScope.launch {
            val trend = repo.timeseries(state.metric.key, state.range, splitByPlatform = true)
            if (trend is ApiResult.Ok) state = state.copy(trend = trend.data)
        }
    }

    private fun loadCompare() {
        val a = state.compareA
        val b = state.compareB
        if (a == null || b == null || a == b) return
        viewModelScope.launch {
            state = state.copy(comparing = true)
            coroutineScope {
                val first = async { repo.timeseries(state.metric.key, state.range, false, listOf(a)) }
                val second = async { repo.timeseries(state.metric.key, state.range, false, listOf(b)) }
                state = state.copy(
                    comparing = false,
                    compareTrendA = (first.await() as? ApiResult.Ok)?.data,
                    compareTrendB = (second.await() as? ApiResult.Ok)?.data,
                )
            }
        }
    }
}
