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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.api.ConnectionDto
import com.pulseboard.analytics.data.api.PlatformInfoDto
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.ui.AppNav
import com.pulseboard.analytics.ui.ScreenScaffold
import com.pulseboard.analytics.ui.appViewModel
import com.pulseboard.analytics.ui.components.LoadingState
import com.pulseboard.analytics.ui.components.Pill
import com.pulseboard.analytics.ui.components.PlatformMark
import com.pulseboard.analytics.ui.components.ResultError
import com.pulseboard.analytics.ui.components.SectionHeader
import com.pulseboard.analytics.ui.components.SurfaceCard
import com.pulseboard.analytics.ui.theme.pulseColors
import com.pulseboard.analytics.util.formatCompact
import com.pulseboard.analytics.util.formatSyncTime

@Composable
fun PlatformsScreen(container: AppContainer, nav: AppNav) {
    val vm = appViewModel(container) { PlatformsViewModel(it) }
    val state = vm.state
    val c = pulseColors()
    val widthDp = LocalConfiguration.current.screenWidthDp
    val columns = when {
        widthDp >= 1100 -> 4
        widthDp >= 760 -> 3
        else -> 2
    }

    ScreenScaffold(title = "Platforms", subtitle = "Every channel you run, in one grid") {
        if (state.loading) {
            LoadingState()
            return@ScreenScaffold
        }
        if (state.error != null) {
            ResultError(error = state.error!!, onRetry = vm::load, modifier = Modifier.padding(20.dp))
            return@ScreenScaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.connections.isNotEmpty()) {
                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SectionHeader(
                                title = "Connected accounts",
                                subtitle = "${state.connections.size} linked",
                                actionLabel = "Manage",
                                onAction = nav::connections,
                            )
                            state.connections.forEach { connection ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Platform.fromId(connection.platform)?.let {
                                        PlatformMark(it, size = 24.dp)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(
                                        connection.handle.ifBlank { connection.displayName },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        formatSyncTime(connection.lastSyncedAt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.textTertiary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    title = "All supported platforms",
                    subtitle = "Tap a platform for its analytics page",
                )
            }

            items(state.platforms.chunked(columns).size) { rowIndex ->
                val row = state.platforms.chunked(columns)[rowIndex]
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { info ->
                        PlatformCard(
                            info = info,
                            connection = state.connections.firstOrNull { it.platform == info.id },
                            onClick = {
                                Platform.fromId(info.id)?.let(nav::platform)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Platforms connect through their official OAuth apps. Metrics a platform doesn't publish " +
                        "are shown as unavailable — never estimated.",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textTertiary,
                )
            }
        }
    }
}

@Composable
private fun PlatformCard(
    info: PlatformInfoDto,
    connection: ConnectionDto?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = pulseColors()
    val platform = Platform.fromId(info.id)
    val connected = connection != null
    SurfaceCard(modifier = modifier.clickable(onClick = onClick)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (platform != null) {
                    PlatformMark(platform, size = 34.dp, dimmed = !connected)
                } else {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(c.cardElevated))
                }
                Spacer(Modifier.weight(1f))
                when {
                    connection?.status == "EXPIRED" -> Pill(
                        text = "Expired",
                        color = c.negative,
                        leading = Icons.Filled.Error,
                    )
                    connected -> Pill(text = "Live", color = c.positive, leading = Icons.Filled.Check)
                    !info.oauthConfigured -> Pill(text = "Setup", color = c.textTertiary)
                    else -> Pill(text = "Off", color = c.textTertiary)
                }
            }
            Text(
                platform?.label ?: info.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    connected && connection.followerCount != null -> "${formatCompact(connection.followerCount)} followers"
                    connected -> connection.handle.ifBlank { "Connected" }
                    !info.oauthConfigured -> info.notes.ifBlank { "Needs developer credentials" }
                    else -> "${info.capabilities.size} metrics available"
                },
                style = MaterialTheme.typography.labelSmall,
                color = c.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.GridView,
                    contentDescription = null,
                    tint = c.textTertiary,
                    modifier = Modifier.size(11.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = when (info.revenueAccess) {
                        "reported" -> "Revenue: reported"
                        "creator_program" -> "Revenue: creator fund"
                        "partial" -> "Revenue: restricted"
                        else -> "Revenue: unavailable"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
