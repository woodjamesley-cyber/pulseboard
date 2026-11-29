package com.pulseboard.analytics.ui.components

import androidx.compose.ui.graphics.Color
import com.pulseboard.analytics.data.api.SeriesDto
import com.pulseboard.analytics.data.api.TimeseriesDto
import com.pulseboard.analytics.data.model.Platform

fun SeriesDto.displayLabel(): String =
    label.ifBlank { Platform.fromId(platform)?.label ?: "Total" }

fun SeriesDto.displayColor(fallback: Color): Color =
    Platform.fromId(platform)?.color ?: fallback

fun TimeseriesDto.toChartData(fallbackColor: Color): ChartData {
    val usable = series.filter { it.points.isNotEmpty() }
    if (usable.isEmpty()) return ChartData(emptyList(), emptyList())
    val labels = usable.first().points.map { it.date }
    return ChartData(
        labels = labels,
        series = usable.map { s ->
            ChartSeries(
                label = s.displayLabel(),
                color = s.displayColor(fallbackColor),
                values = s.points.map { it.value },
            )
        },
    )
}

/** Total of the first series, useful for hero numbers when the overview is unavailable. */
fun TimeseriesDto.totalValue(): Double = series.firstOrNull()?.points?.sumOf { it.value } ?: 0.0
