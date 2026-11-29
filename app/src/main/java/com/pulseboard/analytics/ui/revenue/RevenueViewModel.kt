package com.pulseboard.analytics.ui.revenue

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.data.api.PlatformInfoDto
import com.pulseboard.analytics.data.api.RevenueDto
import com.pulseboard.analytics.data.model.DateRange
import com.pulseboard.analytics.data.model.RangePreset
import kotlinx.coroutines.launch
import java.time.LocalDate

data class RevenueUiState(
    val range: DateRange = DateRange.of(RangePreset.LAST_30),
    val revenue: RevenueDto? = null,
    val platforms: List<PlatformInfoDto> = emptyList(),
    val loading: Boolean = true,
    val error: ApiResult.Err? = null,
)

class RevenueViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository

    var state by mutableStateOf(RevenueUiState())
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

    fun retry() = load()

    fun load() {
        viewModelScope.launch {
            state = state.copy(loading = true, error = null)
            val revenue = repo.revenue(state.range)
            if (revenue is ApiResult.Err) {
                state = state.copy(loading = false, error = revenue)
                return@launch
            }
            val platforms = repo.platforms()
            state = state.copy(
                loading = false,
                revenue = (revenue as ApiResult.Ok).data,
                platforms = (platforms as? ApiResult.Ok)?.data ?: state.platforms,
                error = null,
            )
        }
    }
}
