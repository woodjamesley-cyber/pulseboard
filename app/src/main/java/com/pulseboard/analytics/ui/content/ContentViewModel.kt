package com.pulseboard.analytics.ui.content

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.data.api.ContentDto
import com.pulseboard.analytics.data.model.ContentSort
import com.pulseboard.analytics.data.model.DateRange
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.data.model.RangePreset
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ContentUiState(
    val range: DateRange = DateRange.of(RangePreset.LAST_30),
    val sort: ContentSort = ContentSort.VIEWS,
    val platform: Platform? = null,
    val items: List<ContentDto> = emptyList(),
    val loading: Boolean = true,
    val error: ApiResult.Err? = null,
)

class ContentViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository

    var state by mutableStateOf(ContentUiState())
        private set

    init {
        load()
    }

    fun setSort(sort: ContentSort) {
        state = state.copy(sort = sort)
        load()
    }

    fun setPlatform(platform: Platform?) {
        state = state.copy(platform = platform)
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
            when (val result = repo.topContent(state.range, state.sort, state.platform, 40)) {
                is ApiResult.Ok -> state = state.copy(loading = false, items = result.data.items, error = null)
                is ApiResult.Err -> state = state.copy(loading = false, error = result)
            }
        }
    }
}
