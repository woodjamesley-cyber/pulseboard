package com.pulseboard.analytics.ui.analytics

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.model.Metric
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.ui.AppNav
import com.pulseboard.analytics.ui.ScreenScaffold
import com.pulseboard.analytics.ui.appViewModel
import com.pulseboard.analytics.ui.components.BarComparison
import com.pulseboard.analytics.ui.components.BarItem
import com.pulseboard.analytics.ui.components.ChartData
import com.pulseboard.analytics.ui.components.ChartSeries
import com.pulseboard.analytics.ui.components.CustomRangeDialog
import com.pulseboard.analytics.ui.components.DonutChart
import com.pulseboard.analytics.ui.components.DonutSlice
import com.pulseboard.analytics.ui.components.DropdownSelector
import com.pulseboard.analytics.ui.components.EmptyState
import com.pulseboard.analytics.ui.components.HeatCell
import com.pulseboard.analytics.ui.components.InfoBanner
import com.pulseboard.analytics.ui.components.LoadingState
import com.pulseboard.analytics.ui.components.PostingHeatmap
import com.pulseboard.analytics.ui.components.RangeSelector
import com.pulseboard.analytics.ui.components.ResultError
import com.pulseboard.analytics.ui.components.SectionHeader
import com.pulseboard.analytics.ui.components.SegmentedControl
import com.pulseboard.analytics.ui.components.SurfaceCard
import com.pulseboard.analytics.ui.components.TrendChart
import com.pulseboard.analytics.ui.components.toChartData
import com.pulseboard.analytics.ui.theme.pulseColors
import com.pulseboard.analytics.util.formatCompact
import com.pulseboard.analytics.util.formatPercent

@Composable
fun AnalyticsScreen(container: AppContainer, nav: AppNav) {
    val vm = appViewModel(container) { AnalyticsViewModel(it) }
    val state = vm.state
    val c = pulseColors()
    var showRangeDialog by remember { mutableStateOf(false) }
    val connectedPlatforms = remember(state.connections) {
        state.connections.mapNotNull { Platform.fromId(it.platform) }.distinct()
    }

    ScreenScaffold(title = "Analytics", subtitle = "Trends, comparisons and growth signals") {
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

            if (connectedPlatforms.isEmpty()) {
                item {
                    EmptyState(
                        title = "No analytics yet",
                        message = "Connect at least one platform and Pulseboard will chart views, engagement and follower growth here.",
                        icon = Icons.Filled.BarChart,
                        actionLabel = "Open connections",
                        onAction = nav::connections,
                    )
                }
                return@LazyColumn
            }

            item {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Engagement over time",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        SegmentedControl(
                            options = listOf(
                                "views" to "Views",
                                "likes" to "Likes",
                                "followers" to "Followers",
                                "engagement" to "Engage",
                            ),
                            selectedKey = state.metric.key,
                            onSelect = { vm.setMetric(Metric.fromKey(it)) },
                        )
                        TrendChart(
                            data = state.trend?.toChartData(c.accent) ?: ChartData(emptyList(), emptyList()),
                            height = 220.dp,
                        )
                        Text(
                            "Bucketed by ${state.range.granularity} across ${connectedPlatforms.size} platform(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textTertiary,
                        )
                    }
                }
            }

            val overview = state.overview
            if (overview != null && overview.platforms.isNotEmpty()) {
                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            SectionHeader(
                                title = "Platform comparison",
                                subtitle = "Views in this range",
                            )
                            BarComparison(
                                items = overview.platforms.mapNotNull { summary ->
                                    val platform = Platform.fromId(summary.platform) ?: return@mapNotNull null
                                    BarItem(
                                        label = platform.label,
                                        value = summary.totals.views.toDouble(),
                                        color = platform.color,
                                        caption = "${formatCompact(summary.totals.likes)} likes",
                                    )
                                },
                            )
                        }
                    }
                }

                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SectionHeader("Share of views", subtitle = "Who is driving the reach")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                DonutChart(
                                    slices = overview.platforms.mapNotNull { summary ->
                                        val platform = Platform.fromId(summary.platform) ?: return@mapNotNull null
                                        DonutSlice(platform.label, summary.totals.views.toDouble(), platform.color)
                                    },
                                    modifier = Modifier.size(150.dp),
                                    centerLabel = "views",
                                    centerValue = formatCompact(overview.totals.views),
                                    strokeWidth = 16.dp,
                                )
                                Spacer(Modifier.width(16.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    overview.platforms.forEach { summary ->
                                        val platform = Platform.fromId(summary.platform) ?: return@forEach
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Spacer(Modifier.size(7.dp))
                                            Column {
                                                Text(
                                                    platform.label,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                                Text(
                                                    "${formatCompact(summary.totals.views)} views",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = c.textSecondary,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (connectedPlatforms.size >= 2) {
                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.Icon(
                                    Icons.Filled.BarChart,
                                    contentDescription = null,
                                    tint = c.accent,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    "Compare two platforms",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DropdownSelector(
                                    selected = state.compareA ?: connectedPlatforms.first(),
                                    options = connectedPlatforms,
                                    optionLabel = { it.label },
                                    onSelect = vm::setCompareA,
                                    modifier = Modifier.weight(1f),
                                )
                                DropdownSelector(
                                    selected = state.compareB ?: connectedPlatforms.last(),
                                    options = connectedPlatforms,
                                    optionLabel = { it.label },
                                    onSelect = vm::setCompareB,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            val a = state.compareA
                            val b = state.compareB
                            val labels = state.compareTrendA?.series?.firstOrNull()?.points?.map { it.date }.orEmpty()
                            val chart = if (a != null && b != null && labels.isNotEmpty()) {
                                ChartData(
                                    labels = labels,
                                    series = listOfNotNull(
                                        state.compareTrendA?.series?.firstOrNull()?.let {
                                            ChartSeries(a.label, a.color, it.points.map { p -> p.value })
                                        },
                                        state.compareTrendB?.series?.firstOrNull()?.let {
                                            ChartSeries(b.label, b.color, it.points.map { p -> p.value })
                                        },
                                    ),
                                )
                            } else ChartData(emptyList(), emptyList())
                            TrendChart(data = chart, height = 180.dp)
                            Text(
                                "Comparing ${state.metric.label.lowercase()} between ${a?.label ?: "—"} and ${b?.label ?: "—"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textTertiary,
                            )
                        }
                    }
                }
            }

            val insights = state.insights
            if (insights != null && insights.bestPostingTimes.isNotEmpty()) {
                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionHeader(
                                title = "Best posting times",
                                subtitle = "Derived from when your audience engaged most",
                            )
                            PostingHeatmap(
                                cells = insights.bestPostingTimes.mapNotNull { slot ->
                                    val dayIndex = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                                        .indexOfFirst { it.equals(slot.dayOfWeek.take(3), ignoreCase = true) }
                                    if (dayIndex < 0) null else HeatCell(dayIndex, slot.hour, slot.score)
                                },
                            )
                        }
                    }
                }
            }

            if (insights != null && insights.engagementRate != null) {
                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SectionHeader("Engagement rate", subtitle = "Likes + comments + shares + saves ÷ views")
                            Text(
                                formatPercent(insights.engagementRate, 2),
                                style = MaterialTheme.typography.displaySmall,
                                color = c.positive,
                            )
                            Text(
                                "Creator score ${insights.performanceScore.score}/100 · grade ${insights.performanceScore.grade}",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary,
                            )
                        }
                    }
                }
            }

            item {
                InfoBanner(
                    title = "How these numbers are produced",
                    message = "Every point is stored per day when a platform sync runs. Missing days stay missing rather " +
                        "than being interpolated, and metrics an API doesn't expose are excluded.",
                    tint = c.textSecondary,
                )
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
