package com.pulseboard.analytics.ui.dashboard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.data.api.ConnectionDto
import com.pulseboard.analytics.data.api.ContentDto
import com.pulseboard.analytics.data.api.InsightsDto
import com.pulseboard.analytics.data.api.NotificationDto
import com.pulseboard.analytics.data.api.OverviewDto
import com.pulseboard.analytics.data.api.TimeseriesDto
import com.pulseboard.analytics.data.model.ContentSort
import com.pulseboard.analytics.data.model.DateRange
import com.pulseboard.analytics.data.model.Metric
import com.pulseboard.analytics.data.model.RangePreset
import kotlinx.coroutines.launch
import java.time.LocalDate

data class DashboardUiState(
    val range: DateRange = DateRange.of(RangePreset.LAST_30),
    val metric: Metric = Metric.VIEWS,
    val overview: OverviewDto? = null,
    val trend: TimeseriesDto? = null,
    val topContent: List<ContentDto> = emptyList(),
    val insights: InsightsDto? = null,
    val connections: List<ConnectionDto> = emptyList(),
    val notifications: List<NotificationDto> = emptyList(),
    val unread: Int = 0,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: ApiResult.Err? = null,
)

class DashboardViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository
    private val settings = container.settings

    var state by mutableStateOf(
        DashboardUiState(range = DateRange.of(RangePreset.fromKey(settings.current().lastRange)))
    )
        private set

    init {
        load(showLoader = true)
    }

    fun setPreset(preset: RangePreset) {
        if (preset == RangePreset.CUSTOM) return
        settings.setLastRange(preset.key)
        state = state.copy(range = DateRange.of(preset))
        load(showLoader = true)
    }

    fun setCustomRange(from: LocalDate, to: LocalDate) {
        settings.setLastRange(RangePreset.CUSTOM.key)
        state = state.copy(range = DateRange.custom(from, to))
        load(showLoader = true)
    }

    fun setMetric(metric: Metric) {
        if (metric == state.metric) return
        state = state.copy(metric = metric)
        loadTrend()
    }

    fun retry() = load(showLoader = true)

    fun refresh() = load(showLoader = false, syncFirst = true)

    fun markAllRead() {
        viewModelScope.launch {
            repo.markNotificationsRead(emptyList(), all = true)
            state = state.copy(unread = 0, notifications = state.notifications.map { it.copy(read = true) })
        }
    }

    private fun load(showLoader: Boolean, syncFirst: Boolean = false) {
        viewModelScope.launch {
            state = state.copy(loading = showLoader || state.overview == null, refreshing = true, error = null)
            if (syncFirst) repo.syncAllConnections()

            val range = state.range
            val overviewResult = repo.overview(range)
            if (overviewResult is ApiResult.Err) {
                state = state.copy(loading = false, refreshing = false, error = overviewResult)
                return@launch
            }
            val overview = (overviewResult as ApiResult.Ok).data
            val connections = repo.connections()
            val trend = repo.timeseries(state.metric.key, range, splitByPlatform = true)
            val content = repo.topContent(range, ContentSort.VIEWS, limit = 4)
            val insights = repo.insights(range)
            val notifications = repo.notifications(12)

            state = state.copy(
                loading = false,
                refreshing = false,
                error = null,
                overview = overview,
                connections = (connections as? ApiResult.Ok)?.data ?: state.connections,
                trend = (trend as? ApiResult.Ok)?.data ?: state.trend,
                topContent = (content as? ApiResult.Ok)?.data?.items ?: emptyList(),
                insights = (insights as? ApiResult.Ok)?.data,
                notifications = (notifications as? ApiResult.Ok)?.data?.items ?: state.notifications,
                unread = (notifications as? ApiResult.Ok)?.data?.unread ?: state.unread,
            )
        }
    }

    private fun loadTrend() {
        viewModelScope.launch {
            val result = repo.timeseries(state.metric.key, state.range, splitByPlatform = true)
            if (result is ApiResult.Ok) state = state.copy(trend = result.data)
        }
    }
}
