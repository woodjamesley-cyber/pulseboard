package com.pulseboard.analytics.ui.content

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.api.ContentDto
import com.pulseboard.analytics.data.model.ContentSort
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.ui.AppNav
import com.pulseboard.analytics.ui.ScreenScaffold
import com.pulseboard.analytics.ui.appViewModel
import com.pulseboard.analytics.ui.components.CustomRangeDialog
import com.pulseboard.analytics.ui.components.DropdownSelector
import com.pulseboard.analytics.ui.components.EmptyState
import com.pulseboard.analytics.ui.components.LoadingState
import com.pulseboard.analytics.ui.components.Pill
import com.pulseboard.analytics.ui.components.PlatformMark
import com.pulseboard.analytics.ui.components.RangeSelector
import com.pulseboard.analytics.ui.components.ResultError
import com.pulseboard.analytics.ui.theme.Numeric
import com.pulseboard.analytics.ui.theme.pulseColors
import com.pulseboard.analytics.util.formatCompact
import com.pulseboard.analytics.util.formatPercent
import com.pulseboard.analytics.util.formatShortDate

@Composable
fun TopContentScreen(container: AppContainer, nav: AppNav) {
    val vm = appViewModel(container) { ContentViewModel(it) }
    val state = vm.state
    val c = pulseColors()
    val uriHandler = LocalUriHandler.current
    var showRangeDialog by remember { mutableStateOf(false) }
    val connectedPlatforms = remember(state.items) {
        state.items.mapNotNull { Platform.fromId(it.platform) }.distinct().ifEmpty { Platform.entries.toList() }
    }

    ScreenScaffold(title = "Top content", subtitle = "Your best posts and videos, side by side") {
        if (state.loading && state.items.isEmpty()) {
            LoadingState()
            return@ScreenScaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                RangeSelector(
                    range = state.range,
                    onPreset = vm::setPreset,
                    onCustom = { showRangeDialog = true },
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ContentSort.entries.forEach { sort ->
                        val active = sort == state.sort
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (active) c.accent.copy(alpha = 0.16f) else c.card)
                                .clickable { vm.setSort(sort) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                sort.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) c.accent else c.textSecondary,
                            )
                        }
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${state.items.size} item${if (state.items.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textTertiary,
                    )
                    DropdownSelector(
                        label = "Platform",
                        selected = state.platform,
                        options = listOf<Platform?>(null) + connectedPlatforms,
                        optionLabel = { it?.label ?: "All platforms" },
                        onSelect = vm::setPlatform,
                    )
                }
            }

            if (state.error != null) {
                item { ResultError(error = state.error!!, onRetry = vm::retry) }
            }

            if (!state.loading && state.items.isEmpty() && state.error == null) {
                item {
                    EmptyState(
                        title = "No content in this range",
                        message = "Once a connected platform returns posts for this period they'll be ranked here " +
                            "by views, likes, comments, shares or engagement.",
                        icon = Icons.Filled.Leaderboard,
                        actionLabel = "Open connections",
                        onAction = nav::connections,
                    )
                }
            }

            items(state.items, key = { it.id.ifBlank { "${it.platform}-${it.publishedAt}-${it.title}" } }) { item ->
                ContentCard(
                    item = item,
                    onClick = {
                        item.permalink?.takeIf { it.startsWith("http") }?.let { uriHandler.openUri(it) }
                    },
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

@Composable
private fun ContentCard(item: ContentDto, onClick: () -> Unit) {
    val c = pulseColors()
    val platform = Platform.fromId(item.platform)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(c.card)
            .clickable(enabled = item.permalink?.startsWith("http") == true, onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row {
            Box(
                modifier = Modifier
                    .size(74.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.cardElevated),
                contentAlignment = Alignment.Center,
            ) {
                if (!item.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = item.thumbnailUrl,
                        contentDescription = item.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    )
                } else if (platform != null) {
                    PlatformMark(platform, size = 30.dp, dimmed = true)
                }
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (platform != null) {
                        PlatformMark(platform, size = 16.dp)
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        platform?.label ?: item.platform,
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                    )
                    Spacer(Modifier.weight(1f))
                    if (item.permalink?.startsWith("http") == true) {
                        Icon(
                            Icons.Filled.OpenInNew,
                            contentDescription = "Open post",
                            tint = c.textTertiary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                Text(
                    item.title.ifBlank { "Untitled ${item.kind}" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        formatShortDate(item.publishedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textTertiary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Pill(text = "${formatPercent(item.engagementRate, 2)} eng.", color = c.positive)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            MetricColumn("Views", formatCompact(item.views))
            MetricColumn("Likes", formatCompact(item.likes))
            MetricColumn("Comments", formatCompact(item.comments))
            MetricColumn("Shares", formatCompact(item.shares))
        }
    }
}

@Composable
private fun MetricColumn(label: String, value: String) {
    val c = pulseColors()
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
        Text(
            value,
            style = Numeric.copy(fontSize = MaterialTheme.typography.titleSmall.fontSize),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
    }
}

@Suppress("unused")
private val placeholderColor = Color.Transparent
