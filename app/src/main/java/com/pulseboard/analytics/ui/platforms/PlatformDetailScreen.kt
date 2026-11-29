package com.pulseboard.analytics.ui.platforms

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.api.PlatformAnalyticsDto
import com.pulseboard.analytics.data.model.Metric
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.ui.AppNav
import com.pulseboard.analytics.ui.ScreenScaffold
import com.pulseboard.analytics.ui.appViewModel
import com.pulseboard.analytics.ui.components.CustomRangeDialog
import com.pulseboard.analytics.ui.components.EmptyState
import com.pulseboard.analytics.ui.components.InfoBanner
import com.pulseboard.analytics.ui.components.KeyValueRow
import com.pulseboard.analytics.ui.components.LoadingState
import com.pulseboard.analytics.ui.components.Pill
import com.pulseboard.analytics.ui.components.PlatformMark
import com.pulseboard.analytics.ui.components.RangeSelector
import com.pulseboard.analytics.ui.components.ResultError
import com.pulseboard.analytics.ui.components.SegmentedControl
import com.pulseboard.analytics.ui.components.SectionHeader
import com.pulseboard.analytics.ui.components.StatGrid
import com.pulseboard.analytics.ui.components.StatSpec
import com.pulseboard.analytics.ui.components.SurfaceCard
import com.pulseboard.analytics.ui.components.TrendChart
import com.pulseboard.analytics.ui.components.toChartData
import com.pulseboard.analytics.ui.theme.pulseColors
import com.pulseboard.analytics.util.formatCompact
import com.pulseboard.analytics.util.formatMoney
import com.pulseboard.analytics.util.formatPercent
import com.pulseboard.analytics.util.formatShortDate
import com.pulseboard.analytics.util.formatSyncTime
import com.pulseboard.analytics.util.percentChange
import java.util.Locale

@Composable
fun PlatformDetailScreen(container: AppContainer, nav: AppNav, platform: Platform) {
    val vm = appViewModel(container) { PlatformDetailViewModel(it, platform) }
    val state = vm.state
    val analytics = state.analytics
    val c = pulseColors()
    val widthDp = LocalConfiguration.current.screenWidthDp
    val columns = when {
        widthDp >= 1000 -> 4
        widthDp >= 760 -> 3
        else -> 2
    }
    var showRangeDialog by remember { mutableStateOf(false) }

    ScreenScaffold(
        title = platform.label,
        subtitle = state.connection?.handle?.takeIf { it.isNotBlank() }?.let { "@$it" }
            ?: state.connection?.displayName
            ?: "Not connected",
        onBack = nav::back,
        actions = {
            if (state.syncing) {
                CircularProgressIndicator(color = c.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            } else {
                IconButton(onClick = vm::sync, enabled = state.connection != null) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = "Sync ${platform.label}",
                        tint = if (state.connection != null) c.accent else c.textTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        },
    ) {
        if (state.loading && analytics == null) {
            LoadingState()
            return@ScreenScaffold
        }
        if (state.error != null && analytics == null) {
            ResultError(error = state.error!!, onRetry = vm::retry, modifier = Modifier.padding(20.dp))
            return@ScreenScaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlatformMark(platform, size = 46.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            platform.label,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = state.connection?.let { formatSyncTime(it.lastSyncedAt) } ?: "Connect to start syncing",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textSecondary,
                        )
                    }
                    Pill(
                        text = when (state.connection?.status) {
                            "CONNECTED" -> "Live"
                            "EXPIRED" -> "Reconnect needed"
                            null -> "Not connected"
                            else -> state.connection?.status ?: ""
                        },
                        color = when (state.connection?.status) {
                            "CONNECTED" -> c.positive
                            "EXPIRED" -> c.negative
                            else -> c.textTertiary
                        },
                    )
                }
            }

            if (state.connection == null) {
                item {
                    EmptyState(
                        title = "Connect ${platform.label}",
                        message = "Link your account with official OAuth and Pulseboard will start collecting " +
                            "the metrics ${platform.label} publishes through its API.",
                        actionLabel = "Open connections",
                        onAction = nav::connections,
                    )
                }
            }

            item {
                RangeSelector(
                    range = state.range,
                    onPreset = vm::setPreset,
                    onCustom = { showRangeDialog = true },
                )
            }

            if (state.syncMessage != null) {
                item {
                    InfoBanner(
                        title = "Sync",
                        message = state.syncMessage,
                        tint = if (state.syncMessage.startsWith("Synced")) c.positive else c.negative,
                    )
                }
            }

            if (analytics != null && analytics.hasData) {
                item {
                    StatGrid(
                        columns = columns,
                        specs = platformSpecs(analytics, platform),
                    )
                }

                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Performance",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                SegmentedControl(
                                    options = listOf(
                                        "views" to "Views",
                                        "likes" to "Likes",
                                        "comments" to "Comments",
                                        "followers" to "Followers",
                                    ),
                                    selectedKey = state.metric.key,
                                    onSelect = { vm.setMetric(Metric.fromKey(it)) },
                                )
                            }
                            val series = analytics.series.filter { it.platform == platform.id || analytics.series.size == 1 }
                            val chart = com.pulseboard.analytics.data.api.TimeseriesDto(
                                metric = state.metric.key,
                                series = series,
                                hasData = series.isNotEmpty(),
                            )
                            TrendChart(
                                data = chart.toChartData(platform.color),
                                height = 200.dp,
                                showLegend = false,
                            )
                        }
                    }
                }

                if (analytics.extras.isNotEmpty()) {
                    item {
                        SurfaceCard(Modifier.fillMaxWidth()) {
                            Column {
                                SectionHeader(
                                    title = "Platform-specific metrics",
                                    subtitle = "Only what ${platform.label} actually reports",
                                )
                                Spacer(Modifier.height(6.dp))
                                analytics.extras.entries
                                    .filter { it.value > 0 || it.key == "ctr" }
                                    .forEach { (key, value) ->
                                        val meta = extraMetricMeta(key)
                                        KeyValueRow(
                                            label = meta.first,
                                            value = meta.second(value),
                                        )
                                    }
                            }
                        }
                    }
                }

                if (analytics.content.isNotEmpty()) {
                    item {
                        SurfaceCard(Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SectionHeader(
                                    title = "Best performing",
                                    subtitle = "Ranked by views in this range",
                                    actionLabel = "All content",
                                    onAction = nav::content,
                                )
                                analytics.content.take(5).forEachIndexed { index, item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { nav.content() }
                                            .padding(vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "${index + 1}",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = c.textTertiary,
                                            modifier = Modifier.width(20.dp),
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                item.title.ifBlank { "Untitled" },
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                formatShortDate(item.publishedAt),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = c.textTertiary,
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                formatCompact(item.views),
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                "${formatPercent(item.engagementRate, 2)} eng.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = c.textTertiary,
                                            )
                                        }
                                    }
                                    if (index != analytics.content.take(5).lastIndex) {
                                        HorizontalDivider(color = c.border.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                    }
                }

                if (analytics.unavailable.isNotEmpty()) {
                    item {
                        SurfaceCard(Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SectionHeader(
                                    title = "Not available from ${platform.label}",
                                    subtitle = "We don't estimate these numbers",
                                )
                                analytics.unavailable.forEach { limit ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Box(
                                            Modifier
                                                .padding(top = 5.dp)
                                                .size(5.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(c.negative)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                limit.metric.replaceFirstChar { it.uppercase() },
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                limit.reason,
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

                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column {
                            SectionHeader("Revenue", subtitle = "Reported earnings only")
                            Spacer(Modifier.height(6.dp))
                            val cents = analytics.totals.revenueCents
                            Text(
                                if (cents > 0) formatMoney(cents, analytics.currency) else "Not available",
                                style = MaterialTheme.typography.headlineSmall,
                                color = if (cents > 0) c.positive else c.textSecondary,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                platform.revenueNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary,
                            )
                        }
                    }
                }
            } else if (analytics != null && !analytics.hasData && state.connection != null) {
                item {
                    EmptyState(
                        title = "No ${platform.label} data yet",
                        message = "The account is connected. Data appears after the first successful sync — " +
                            "some platforms backfill up to 30 days of history.",
                        icon = Icons.Filled.Visibility,
                        actionLabel = "Sync now",
                        onAction = vm::sync,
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

private fun platformSpecs(analytics: PlatformAnalyticsDto, platform: Platform): List<StatSpec> {
    val totals = analytics.totals
    val previous = analytics.previous
    return listOf(
        StatSpec(
            label = if (platform == Platform.TIKTOK) "Video views" else "Views",
            value = formatCompact(if (platform == Platform.TIKTOK) totals.videoViews else totals.views),
            delta = percentChange(totals.views, previous.views),
            icon = Icons.Filled.Visibility,
            accent = platform.color,
        ),
        StatSpec(
            label = "Likes",
            value = formatCompact(totals.likes),
            delta = percentChange(totals.likes, previous.likes),
            icon = Icons.Filled.Favorite,
            accent = Color(0xFFFF5C7A),
        ),
        StatSpec(
            label = "Comments",
            value = formatCompact(totals.comments),
            delta = percentChange(totals.comments, previous.comments),
            icon = Icons.Filled.ChatBubble,
        ),
        StatSpec(
            label = "Shares",
            value = formatCompact(totals.shares),
            delta = percentChange(totals.shares, previous.shares),
            icon = Icons.Filled.Share,
        ),
        StatSpec(
            label = if (platform == Platform.YOUTUBE || platform == Platform.TWITCH) "Subscribers" else "Followers",
            value = formatCompact(if (platform == Platform.YOUTUBE) totals.subscribers else totals.followers),
            delta = percentChange(totals.followers, previous.followers),
            icon = Icons.Filled.Group,
        ),
        StatSpec(
            label = "Engagement",
            value = formatCompact(totals.engagement),
            delta = percentChange(totals.engagement, previous.engagement),
            icon = Icons.Filled.Favorite,
        ),
        StatSpec(
            label = "Revenue",
            value = if (totals.revenueCents > 0) formatMoney(totals.revenueCents, analytics.currency) else "Not available",
            delta = percentChange(totals.revenueCents, previous.revenueCents),
            icon = Icons.Filled.Payments,
            deltaAvailable = totals.revenueCents > 0,
        ),
    )
}

private fun extraMetricMeta(key: String): Pair<String, (Double) -> String> = when (key) {
    "watchTimeMinutes" -> "Watch time" to { v: Double -> "${formatCompact(v)} min" }
    "avgViewDurationSeconds" -> "Average view duration" to { v: Double -> "${String.format(Locale.US, "%.0f", v)}s" }
    "impressions" -> "Impressions" to { v: Double -> formatCompact(v) }
    "ctr" -> "Click-through rate" to { v: Double -> formatPercent(v, 2) }
    "reach" -> "Reach" to { v: Double -> formatCompact(v) }
    "saves" -> "Saves" to { v: Double -> formatCompact(v) }
    "reactions" -> "Reactions" to { v: Double -> formatCompact(v) }
    "profileViews" -> "Profile visits" to { v: Double -> formatCompact(v) }
    "hoursStreamed" -> "Hours streamed" to { v: Double -> String.format(Locale.US, "%.1f", v) }
    "followersGained" -> "Followers gained" to { v: Double -> formatCompact(v) }
    else -> key.replaceFirstChar { it.uppercase() } to { v: Double -> formatCompact(v) }
}
