package com.pulseboard.analytics.ui.revenue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.api.RevenueDto
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.ui.AppNav
import com.pulseboard.analytics.ui.ScreenScaffold
import com.pulseboard.analytics.ui.appViewModel
import com.pulseboard.analytics.ui.components.BarComparison
import com.pulseboard.analytics.ui.components.BarItem
import com.pulseboard.analytics.ui.components.ChartData
import com.pulseboard.analytics.ui.components.ChartSeries
import com.pulseboard.analytics.ui.components.CustomRangeDialog
import com.pulseboard.analytics.ui.components.EmptyState
import com.pulseboard.analytics.ui.components.InfoBanner
import com.pulseboard.analytics.ui.components.LoadingState
import com.pulseboard.analytics.ui.components.Pill
import com.pulseboard.analytics.ui.components.PlatformMark
import com.pulseboard.analytics.ui.components.RangeSelector
import com.pulseboard.analytics.ui.components.ResultError
import com.pulseboard.analytics.ui.components.SectionHeader
import com.pulseboard.analytics.ui.components.SurfaceCard
import com.pulseboard.analytics.ui.components.TrendChart
import com.pulseboard.analytics.ui.theme.Numeric
import androidx.compose.ui.graphics.Color
import com.pulseboard.analytics.ui.theme.pulseColors
import com.pulseboard.analytics.util.formatMoney
import com.pulseboard.analytics.util.formatSyncTime

@Composable
fun RevenueScreen(container: AppContainer, nav: AppNav) {
    val vm = appViewModel(container) { RevenueViewModel(it) }
    val state = vm.state
    val c = pulseColors()
    var showRangeDialog by remember { mutableStateOf(false) }
    val revenue = state.revenue

    ScreenScaffold(title = "Revenue", subtitle = "Reported earnings only — never invented") {
        if (state.loading) {
            LoadingState()
            return@ScreenScaffold
        }
        if (state.error != null) {
            ResultError(error = state.error!!, onRetry = vm::retry, modifier = Modifier.padding(20.dp))
            return@ScreenScaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                RangeSelector(
                    range = state.range,
                    onPreset = vm::setPreset,
                    onCustom = { showRangeDialog = true },
                )
            }

            if (revenue == null || (!revenue.hasData && revenue.byPlatform.none { it.source != "unavailable" })) {
                item {
                    EmptyState(
                        title = "No revenue data yet",
                        message = revenue?.disclosure?.takeIf { it.isNotBlank() }
                            ?: "Revenue appears only when a platform publishes authorised earnings for your account. " +
                            "Instagram, X, Threads and Pinterest don't expose creator earnings through their APIs.",
                        icon = Icons.Filled.Payments,
                        actionLabel = "Review connections",
                        onAction = nav::connections,
                    )
                }
            } else {
                item { RevenueHero(revenue) }
                item { PeriodTiles(revenue) }
            }

            if (revenue != null && revenue.series.any { it.points.isNotEmpty() }) {
                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionHeader("Revenue trend", subtitle = "Daily reported earnings")
                            TrendChart(
                                data = ChartData(
                                    labels = revenue.series.first().points.map { it.date },
                                    series = revenue.series.filter { it.points.isNotEmpty() }.map { series ->
                                        val platform = Platform.fromId(series.platform)
                                        ChartSeries(
                                            label = platform?.label ?: series.label.ifBlank { "Total" },
                                            color = platform?.color ?: c.positive,
                                            values = series.points.map { it.value / 100.0 },
                                        )
                                    },
                                ),
                                height = 190.dp,
                                valueFormatter = { formatMoney(it.toLong() * 100) },
                            )
                        }
                    }
                }
            }

            if (revenue != null && revenue.byPlatform.isNotEmpty()) {
                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SectionHeader("Revenue by platform", subtitle = "Compare where the money comes from")
                            BarComparison(
                                items = revenue.byPlatform.map { row ->
                                    val platform = Platform.fromId(row.platform)
                                    BarItem(
                                        label = platform?.label ?: row.platform,
                                        value = row.cents / 100.0,
                                        color = platform?.color ?: c.textSecondary,
                                        caption = when (row.source) {
                                            "reported" -> "reported"
                                            "estimated" -> "estimated"
                                            "creator_program" -> "creator fund"
                                            else -> "unavailable"
                                        },
                                    )
                                },
                                valueFormatter = { formatMoney((it * 100).toLong(), revenue.currency) },
                            )
                        }
                    }
                }

                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader("Source of each number", subtitle = "Transparency matters more than a total")
                            revenue.byPlatform.forEach { row ->
                                val platform = Platform.fromId(row.platform)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (platform != null) {
                                        PlatformMark(platform, size = 28.dp)
                                        Spacer(Modifier.width(9.dp))
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            platform?.label ?: row.platform,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            row.note.ifBlank { platform?.revenueNote ?: "" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.textSecondary,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            if (row.source == "unavailable") "Not available"
                                            else formatMoney(row.cents, row.currency),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (row.source == "unavailable") c.textTertiary else c.positive,
                                        )
                                        Pill(
                                            text = when (row.source) {
                                                "reported" -> "Reported"
                                                "estimated" -> "Estimated"
                                                "creator_program" -> "Creator fund"
                                                else -> "Unavailable"
                                            },
                                            color = when (row.source) {
                                                "reported" -> c.positive
                                                "estimated" -> Color(0xFFFFB020)
                                                "creator_program" -> c.accent
                                                else -> c.textTertiary
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val unavailable = state.platforms.filter { platform ->
                revenue?.byPlatform?.none { it.platform == platform.id } == true
            }
            if (unavailable.isNotEmpty()) {
                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(
                                title = "Not available from these platforms",
                                subtitle = "No API access, so no number is shown",
                            )
                            unavailable.forEach { info ->
                                val platform = Platform.fromId(info.id)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (platform != null) {
                                        PlatformMark(platform, size = 26.dp, dimmed = true)
                                        Spacer(Modifier.width(9.dp))
                                    }
                                    Column {
                                        Text(
                                            platform?.label ?: info.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            info.revenueNote.ifBlank { platform?.revenueNote ?: "" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.textSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (revenue != null) {
                item {
                    InfoBanner(
                        title = "How to read this",
                        message = "Reported means the platform's own API returned the figure. Estimated means a platform " +
                            "only exposes partial data and Pulseboard labels the derivation. Unavailable means the platform " +
                            "does not publish creator earnings at all." +
                            if (revenue.disclosure.isNotBlank()) "\n\n${revenue.disclosure}" else "",
                        icon = Icons.Filled.Info,
                        tint = c.textSecondary,
                    )
                }
                item {
                    Text(
                        formatSyncTime(revenue.lastSyncedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textTertiary,
                    )
                }
            }
        }
    }

    if (showRangeDialog) {
        CustomRangeDialog(
            initial = state.range,
            onDismiss = { showRangeDialog = false },
            onApply = vm::setCustomRange,
        )
    }
}

@Composable
private fun RevenueHero(revenue: RevenueDto) {
    val c = pulseColors()
    SurfaceCard(modifier = Modifier.fillMaxWidth(), highlight = true) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "TOTAL REPORTED EARNINGS",
                style = MaterialTheme.typography.labelSmall,
                color = c.textSecondary,
            )
            Text(
                formatMoney(revenue.totalCents, revenue.currency),
                style = Numeric.copy(fontSize = MaterialTheme.typography.displayLarge.fontSize),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "Across ${revenue.byPlatform.count { it.source != "unavailable" }} platform(s) with revenue access",
                style = MaterialTheme.typography.labelSmall,
                color = c.textTertiary,
            )
        }
    }
}

@Composable
private fun PeriodTiles(revenue: RevenueDto) {
    val c = pulseColors()
    val periods = listOf(
        "today" to "Today",
        "week" to "This week",
        "month" to "This month",
        "year" to "This year",
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        periods.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (key, label) ->
                    val cents = revenue.periods[key] ?: 0L
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.card)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
                        Text(
                            formatMoney(cents, revenue.currency),
                            style = Numeric.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}
