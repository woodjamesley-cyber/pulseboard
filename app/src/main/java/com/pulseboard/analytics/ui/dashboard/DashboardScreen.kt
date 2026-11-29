package com.pulseboard.analytics.ui.dashboard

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import coil.compose.AsyncImage
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.api.ContentDto
import com.pulseboard.analytics.data.api.PlatformSummaryDto
import com.pulseboard.analytics.data.model.DateRange
import com.pulseboard.analytics.data.model.Metric
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.ui.AppNav
import com.pulseboard.analytics.ui.ShellViewModel
import com.pulseboard.analytics.ui.appViewModel
import com.pulseboard.analytics.ui.components.AvatarCircle
import com.pulseboard.analytics.ui.components.CustomRangeDialog
import com.pulseboard.analytics.ui.components.DeltaChip
import com.pulseboard.analytics.ui.components.EmptyState
import com.pulseboard.analytics.ui.components.InfoBanner
import com.pulseboard.analytics.ui.components.Pill
import com.pulseboard.analytics.ui.components.PlatformMark
import com.pulseboard.analytics.ui.components.RangeSelector
import com.pulseboard.analytics.ui.components.ResultError
import com.pulseboard.analytics.ui.components.ScoreRing
import com.pulseboard.analytics.ui.components.SectionHeader
import com.pulseboard.analytics.ui.components.SegmentedControl
import com.pulseboard.analytics.ui.components.SkeletonStatGrid
import com.pulseboard.analytics.ui.components.Sparkline
import com.pulseboard.analytics.ui.components.StatGrid
import com.pulseboard.analytics.ui.components.StatSpec
import com.pulseboard.analytics.ui.components.SurfaceCard
import com.pulseboard.analytics.ui.components.TrendChart
import com.pulseboard.analytics.ui.components.Wordmark
import com.pulseboard.analytics.ui.components.toChartData
import com.pulseboard.analytics.ui.theme.Numeric
import com.pulseboard.analytics.ui.theme.pulseColors
import com.pulseboard.analytics.util.formatAbsoluteTime
import com.pulseboard.analytics.util.formatCompact
import com.pulseboard.analytics.util.formatMoney
import com.pulseboard.analytics.util.formatPercent
import com.pulseboard.analytics.util.formatShortDate
import com.pulseboard.analytics.util.formatSyncTime
import com.pulseboard.analytics.util.percentChange

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(container: AppContainer, nav: AppNav, shellVm: ShellViewModel) {
    val vm = appViewModel(container) { DashboardViewModel(it) }
    val state = vm.state
    val c = pulseColors()
    var showRangeDialog by remember { mutableStateOf(false) }
    var showNotifications by remember { mutableStateOf(false) }
    val widthDp = LocalConfiguration.current.screenWidthDp
    val columns = when {
        widthDp >= 1000 -> 4
        widthDp >= 760 -> 3
        else -> 2
    }

    LaunchedEffect(state.connections.size) {
        shellVm.refresh()
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Wordmark(logoSize = 30.dp)
                    Spacer(Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { showNotifications = true }) {
                            Icon(
                                Icons.Filled.Notifications,
                                contentDescription = "Notifications",
                                tint = c.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (state.unread > 0) {
                            Box(
                                Modifier
                                    .padding(top = 10.dp, end = 10.dp)
                                    .size(7.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(c.negative)
                                    .align(Alignment.TopEnd)
                            )
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    AvatarCircle(
                        name = shellVm.user?.displayName ?: "Creator",
                        imageUrl = shellVm.user?.avatarUrl,
                        size = 34.dp,
                        modifier = Modifier.clickable { nav.settings() },
                    )
                }
            }

            item {
                Column {
                    Text(
                        text = greeting(shellVm.user?.displayName),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Here is how every channel is performing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.textSecondary,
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

            if (state.error != null && state.overview == null) {
                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        ResultError(error = state.error!!, onRetry = vm::retry)
                    }
                }
            }

            if (state.loading && state.overview == null) {
                item { SkeletonStatGrid(tiles = if (columns == 2) 4 else columns) }
                item {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(c.card)
                    )
                }
            }

            val overview = state.overview
            val noConnections = state.connections.isEmpty() && !state.loading && overview?.hasData != true
            if (noConnections) {
                item {
                    EmptyState(
                        title = "Connect your first channel",
                        message = "Pulseboard pulls numbers straight from official platform APIs. " +
                            "Link an account and your dashboard fills up within a minute.",
                        icon = Icons.Filled.Insights,
                        actionLabel = "Open connections",
                        onAction = nav::connections,
                    )
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader("Available platforms", subtitle = "Official OAuth only — we never see your password")
                        Platform.entries.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { platform ->
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(c.card)
                                            .clickable { nav.platform(platform) }
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PlatformMark(platform, size = 24.dp, dimmed = true)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            platform.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = c.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }

            if (overview != null && (overview.hasData || state.connections.isNotEmpty())) {
                item {
                    HeroViewsCard(
                        views = overview.totals.views,
                        previousViews = overview.previous.views,
                        platformCount = overview.platforms.size,
                        spark = state.trend?.let { trend ->
                            trend.series.firstOrNull()?.points?.map { it.value } ?: emptyList()
                        } ?: emptyList(),
                        rangeDays = state.range.days,
                    )
                }

                item {
                    StatGrid(
                        columns = columns,
                        specs = listOf(
                            StatSpec(
                                label = "Followers",
                                value = formatCompact(overview.totals.followers),
                                delta = percentChange(overview.totals.followers, overview.previous.followers),
                                icon = Icons.Filled.Group,
                                accent = c.accent,
                            ),
                            StatSpec(
                                label = "Likes",
                                value = formatCompact(overview.totals.likes),
                                delta = percentChange(overview.totals.likes, overview.previous.likes),
                                icon = Icons.Filled.Favorite,
                                accent = Color(0xFFFF5C7A),
                            ),
                            StatSpec(
                                label = "Comments",
                                value = formatCompact(overview.totals.comments),
                                delta = percentChange(overview.totals.comments, overview.previous.comments),
                                icon = Icons.Filled.ChatBubble,
                                accent = Color(0xFF4CC9F0),
                            ),
                            StatSpec(
                                label = "Shares",
                                value = formatCompact(overview.totals.shares),
                                delta = percentChange(overview.totals.shares, overview.previous.shares),
                                icon = Icons.Filled.Share,
                                accent = Color(0xFFFFB020),
                            ),
                            StatSpec(
                                label = "Subscribers",
                                value = formatCompact(overview.totals.subscribers),
                                delta = percentChange(overview.totals.subscribers, overview.previous.subscribers),
                                icon = Icons.Filled.Subscriptions,
                                accent = Color(0xFFFF0033),
                            ),
                            StatSpec(
                                label = "Engagement",
                                value = formatCompact(overview.totals.engagement),
                                delta = percentChange(overview.totals.engagement, overview.previous.engagement),
                                icon = Icons.Filled.Bolt,
                                accent = Color(0xFF2EE6A8),
                            ),
                            StatSpec(
                                label = "Profile visits",
                                value = if (overview.totals.profileViews > 0) formatCompact(overview.totals.profileViews) else "Not available",
                                delta = percentChange(overview.totals.profileViews, overview.previous.profileViews),
                                icon = Icons.Filled.Search,
                                accent = Color(0xFF9F8BFF),
                                deltaAvailable = overview.totals.profileViews > 0,
                            ),
                            StatSpec(
                                label = "Est. revenue",
                                value = formatMoney(overview.totals.revenueCents, overview.currency),
                                delta = percentChange(overview.totals.revenueCents, overview.previous.revenueCents),
                                icon = Icons.Filled.Payments,
                                accent = c.positive,
                                caption = if (overview.revenueAvailablePlatforms.isEmpty()) "no revenue API" else "reported",
                                deltaAvailable = overview.totals.revenueCents > 0,
                            ),
                        ),
                    )
                }

                if (overview.platforms.isNotEmpty()) {
                    item {
                        SurfaceCard(Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                SectionHeader(
                                    title = "Platform breakdown",
                                    subtitle = "Tap a platform for the full breakdown",
                                    actionLabel = "Manage",
                                    onAction = nav::connections,
                                )
                                Spacer(Modifier.height(4.dp))
                                overview.platforms.forEachIndexed { index, summary ->
                                    PlatformSummaryRow(
                                        summary = summary,
                                        currency = overview.currency,
                                        onOpen = {
                                            Platform.fromId(summary.platform)?.let(nav::platform)
                                        },
                                    )
                                    if (index != overview.platforms.lastIndex) {
                                        HorizontalDivider(color = c.border.copy(alpha = 0.6f))
                                    }
                                }
                            }
                        }
                    }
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
                                    "Trend",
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
                            }
                            TrendChart(
                                data = state.trend?.toChartData(c.accent) ?: com.pulseboard.analytics.ui.components.ChartData(emptyList(), emptyList()),
                                height = 190.dp,
                            )
                            Text(
                                text = "Bucketed by ${state.range.granularity} · ${state.range.days} days in view",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textTertiary,
                            )
                        }
                    }
                }

                val insights = state.insights
                if (insights != null && insights.hasData) {
                    item {
                        SurfaceCard(Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SectionHeader("Creator score", subtitle = insights.notes)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ScoreRing(score = insights.performanceScore.score, grade = insights.performanceScore.grade, size = 108.dp)
                                    Spacer(Modifier.width(16.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        MetricLine("Engagement rate", formatPercent(insights.engagementRate, 2))
                                        val prediction = insights.prediction
                                        if (prediction != null) {
                                            MetricLine(
                                                "Next 30 days",
                                                "~${formatCompact(prediction.next30Days)} views",
                                            )
                                            Text(
                                                "Modelled from ${insights.followerGrowthWeeks.size} weeks of history · ${prediction.confidence} confidence",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = c.textTertiary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (state.topContent.isNotEmpty()) {
                    item {
                        SurfaceCard(Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SectionHeader(
                                    title = "Top performing content",
                                    subtitle = "Sorted by views in this range",
                                    actionLabel = "See all",
                                    onAction = nav::content,
                                )
                                state.topContent.take(3).forEach { content ->
                                    ContentRow(content = content, onClick = nav::content)
                                }
                            }
                        }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = formatSyncTime(overview.lastSyncedAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textTertiary,
                        )
                        InfoBanner(
                            title = "Know what you're looking at",
                            message = "Metrics come from official platform APIs. Revenue is labelled reported, " +
                                "estimated or unavailable per platform — Pulseboard never invents numbers.",
                            icon = Icons.Filled.Payments,
                            tint = c.textSecondary,
                        )
                        if (overview.lastSyncedAt != null) {
                            Text(
                                text = "Last successful sync ${formatAbsoluteTime(overview.lastSyncedAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = c.textTertiary,
                            )
                        }
                    }
                }
            }
        }

        if (state.refreshing && !state.loading) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 18.dp)
            ) {
                CircularProgressIndicator(color = c.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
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

    if (showNotifications) {
        ModalBottomSheet(
            onDismissRequest = { showNotifications = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionHeader(
                    title = "Notifications",
                    subtitle = "${state.unread} unread",
                    actionLabel = if (state.unread > 0) "Mark all read" else null,
                    onAction = vm::markAllRead,
                )
                if (state.notifications.isEmpty()) {
                    Text(
                        "Nothing yet. Milestones, view spikes and revenue updates will appear here after your next sync.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    state.notifications.forEach { notification ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (notification.read) Color.Transparent else c.accent.copy(alpha = 0.07f))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(if (notification.read) c.textTertiary else c.accent)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    notification.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    notification.body,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textSecondary,
                                )
                                Text(
                                    formatAbsoluteTime(notification.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = c.textTertiary,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }
            }
        }
    }
}

@Composable
private fun HeroViewsCard(
    views: Long,
    previousViews: Long,
    platformCount: Int,
    spark: List<Double>,
    rangeDays: Long,
) {
    val c = pulseColors()
    SurfaceCard(modifier = Modifier.fillMaxWidth(), highlight = true) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "TOTAL VIEWS",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textSecondary,
                )
                Pill(
                    text = "$platformCount platform${if (platformCount == 1) "" else "s"}",
                    color = c.accent,
                )
            }
            Text(
                text = formatCompact(views),
                style = Numeric.copy(fontSize = MaterialTheme.typography.displayLarge.fontSize),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeltaChip(percentChange(views, previousViews))
                Text(
                    "vs previous ${if (rangeDays == 1L) "day" else "$rangeDays days"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textTertiary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Sparkline(values = spark, height = 58.dp, color = c.accent)
        }
    }
}

@Composable
private fun PlatformSummaryRow(summary: PlatformSummaryDto, currency: String, onOpen: () -> Unit) {
    val c = pulseColors()
    val platform = Platform.fromId(summary.platform)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpen)
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (platform != null) {
            PlatformMark(platform, size = 32.dp)
        } else {
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(c.cardElevated))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                platform?.label ?: summary.platform,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "${formatCompact(summary.totals.views)} views · ${formatCompact(summary.totals.likes)} likes",
                style = MaterialTheme.typography.labelSmall,
                color = c.textSecondary,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                formatCompact(summary.totals.followers),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "followers",
                style = MaterialTheme.typography.labelSmall,
                color = c.textTertiary,
            )
        }
        Spacer(Modifier.width(10.dp))
        DeltaChip(percentChange(summary.totals.views, summary.previous.views), compact = true)
    }
}

@Composable
private fun ContentRow(content: ContentDto, onClick: () -> Unit) {
    val c = pulseColors()
    val platform = Platform.fromId(content.platform)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(c.cardElevated),
            contentAlignment = Alignment.Center,
        ) {
            if (!content.thumbnailUrl.isNullOrBlank()) {
                AsyncImage(
                    model = content.thumbnailUrl,
                    contentDescription = content.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                )
            } else if (platform != null) {
                PlatformMark(platform, size = 26.dp, dimmed = true)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                content.title.ifBlank { "Untitled ${content.kind}" },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${platform?.label ?: content.platform} · ${formatShortDate(content.publishedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = c.textTertiary,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                formatCompact(content.views),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text("views", style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
        }
    }
}

@Composable
private fun MetricLine(label: String, value: String) {
    val c = pulseColors()
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun greeting(name: String?): String {
    val first = name?.trim()?.split(" ")?.firstOrNull()?.takeIf { it.isNotBlank() }
    return if (first != null) "Hey $first" else "Your pulse"
}

@Suppress("unused")
private fun rangeLabel(range: DateRange): String = range.fromIso
