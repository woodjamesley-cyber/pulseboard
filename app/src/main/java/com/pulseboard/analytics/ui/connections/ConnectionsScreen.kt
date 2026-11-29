package com.pulseboard.analytics.ui.connections

import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.api.ConnectionDto
import com.pulseboard.analytics.data.api.PlatformInfoDto
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.ui.AppNav
import com.pulseboard.analytics.ui.ScreenScaffold
import com.pulseboard.analytics.ui.appViewModel
import com.pulseboard.analytics.ui.components.GhostButton
import com.pulseboard.analytics.ui.components.InfoBanner
import com.pulseboard.analytics.ui.components.LoadingState
import com.pulseboard.analytics.ui.components.Pill
import com.pulseboard.analytics.ui.components.PlatformMark
import com.pulseboard.analytics.ui.components.ResultError
import com.pulseboard.analytics.ui.components.SectionHeader
import com.pulseboard.analytics.ui.components.SurfaceCard
import com.pulseboard.analytics.ui.theme.pulseColors
import com.pulseboard.analytics.util.formatAbsoluteTime
import com.pulseboard.analytics.util.formatSyncTime

@Composable
fun ConnectionsScreen(container: AppContainer, nav: AppNav) {
    val vm = appViewModel(container) { ConnectionsViewModel(it) }
    val state = vm.state
    val c = pulseColors()
    val context = LocalContext.current
    val deepLinks by vm.deepLinks.collectAsStateWithLifecycle()
    var disconnectTarget by remember { mutableStateOf<ConnectionDto?>(null) }
    var scopesTarget by remember { mutableStateOf<ConnectionDto?>(null) }

    LaunchedEffect(state.pendingUrl) {
        val url = state.pendingUrl ?: return@LaunchedEffect
        vm.consumePendingUrl()
        runCatching {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(context, Uri.parse(url))
        }.onFailure {
            // No browser installed: the OAuth page can still be opened by the user manually.
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.load()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(deepLinks) {
        if (deepLinks != null) {
            vm.onOAuthReturned()
            container.deepLinks.value = null
        }
    }

    ScreenScaffold(
        title = "Connections",
        subtitle = "Official OAuth, secure server-side tokens",
        actions = {
            if (state.syncingAll) {
                CircularProgressIndicator(color = c.accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            } else {
                GhostButton(
                    text = "Refresh all",
                    onClick = vm::syncAll,
                    icon = Icons.Filled.Refresh,
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        },
    ) {
        if (state.loading) {
            LoadingState(message = "Reading connection status…")
            return@ScreenScaffold
        }
        if (state.error != null && state.connections.isEmpty() && state.platforms.isEmpty()) {
            ResultError(error = state.error!!, onRetry = vm::load, modifier = Modifier.padding(20.dp))
            return@ScreenScaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                InfoBanner(
                    title = "You never share a password",
                    message = "Connections use each platform's official OAuth screen. Access tokens are encrypted with " +
                        "AES-256-GCM on the Pulseboard server and are never stored inside this app.",
                    icon = Icons.Filled.Lock,
                )
            }

            if (state.message != null) {
                item {
                    InfoBanner(
                        title = if (state.messageIsError) "Couldn't finish" else "Done",
                        message = state.message,
                        tint = if (state.messageIsError) c.negative else c.positive,
                        icon = if (state.messageIsError) Icons.Filled.Refresh else Icons.Filled.Check,
                    )
                }
            }

            item {
                SectionHeader(
                    title = "Connected accounts",
                    subtitle = if (state.connections.isEmpty()) "Nothing connected yet" else "${state.connections.size} linked",
                )
            }

            if (state.connections.isEmpty()) {
                item {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "No accounts yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                "Pick a platform below, approve access in the browser window that opens, and " +
                                    "Pulseboard will start importing the last 30 days of stats.",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.textSecondary,
                            )
                        }
                    }
                }
            }

            items(state.connections.size) { index ->
                val connection = state.connections[index]
                ConnectionCard(
                    connection = connection,
                    busy = state.busyConnection == connection.id,
                    onSync = { vm.sync(connection) },
                    onDisconnect = { disconnectTarget = connection },
                    onScopes = { scopesTarget = connection },
                )
            }

            item {
                SectionHeader(
                    title = "Add a platform",
                    subtitle = "Availability depends on each platform's developer programme",
                )
            }

            items((state.platforms.ifEmpty { fallbackPlatformInfos() }).size) { index ->
                val info = (state.platforms.ifEmpty { fallbackPlatformInfos() })[index]
                val platform = Platform.fromId(info.id)
                if (platform != null) {
                    val existing = state.connections.firstOrNull { it.platform == info.id }
                    ConnectRow(
                        info = info,
                        platform = platform,
                        connected = existing != null,
                        busy = state.busyPlatform == info.id,
                        onConnect = { vm.connect(platform) },
                    )
                }
            }

            item {
                Text(
                    "Some platforms require you to own an approved developer app before OAuth can complete. " +
                        "When that is the case Pulseboard tells you exactly which credentials the backend is missing " +
                        "instead of showing a broken connect button.",
                    style = MaterialTheme.typography.labelSmall,
                    color = c.textTertiary,
                )
            }
        }
    }

    if (disconnectTarget != null) {
        val target = disconnectTarget!!
        AlertDialog(
            onDismissRequest = { disconnectTarget = null },
            title = { Text("Disconnect ${Platform.fromId(target.platform)?.label ?: target.platform}?") },
            text = {
                Text(
                    "Pulseboard will delete the stored tokens and stop syncing this account. " +
                        "Historical rows already collected stay in your workspace until you delete your account.",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.disconnect(target)
                    disconnectTarget = null
                }) { Text("Disconnect", color = c.negative) }
            },
            dismissButton = { TextButton(onClick = { disconnectTarget = null }) { Text("Keep it") } },
        )
    }

    if (scopesTarget != null) {
        val target = scopesTarget!!
        AlertDialog(
            onDismissRequest = { scopesTarget = null },
            title = { Text("Granted permissions") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "These scopes were approved during OAuth. Revoke access any time from the platform's own " +
                            "security settings — Pulseboard notices immediately on the next sync.",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                    )
                    Spacer(Modifier.height(4.dp))
                    if (target.scopes.isEmpty()) {
                        Text("No scopes recorded for this connection.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        target.scopes.forEach { scope ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = c.positive,
                                    modifier = Modifier.size(13.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(scope, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { scopesTarget = null }) { Text("Close") } },
        )
    }

    if (state.authIssue != null) {
        val issue = state.authIssue!!
        AlertDialog(
            onDismissRequest = vm::clearAuthIssue,
            title = { Text("Can't start that connection yet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(issue.message, style = MaterialTheme.typography.bodySmall)
                    if (issue.requiredEnv.isNotEmpty()) {
                        Text(
                            "The backend needs these values in its environment:",
                            style = MaterialTheme.typography.labelMedium,
                            color = c.textSecondary,
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(c.cardElevated)
                                .padding(10.dp),
                        ) {
                            issue.requiredEnv.forEach { key ->
                                Text(key, style = MaterialTheme.typography.bodySmall, color = c.accent)
                            }
                        }
                    }
                    if (!issue.docsUrl.isNullOrBlank()) {
                        Text(
                            "Setup guide: ${issue.docsUrl}",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textTertiary,
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = vm::clearAuthIssue) { Text("Got it") } },
        )
    }
}

@Composable
private fun ConnectionCard(
    connection: ConnectionDto,
    busy: Boolean,
    onSync: () -> Unit,
    onDisconnect: () -> Unit,
    onScopes: () -> Unit,
) {
    val c = pulseColors()
    val platform = Platform.fromId(connection.platform)
    SurfaceCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (platform != null) {
                    PlatformMark(platform, size = 38.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        connection.displayName.ifBlank { connection.handle },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "@${connection.handle} · ${platform?.label ?: connection.platform}",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Pill(
                    text = when (connection.status) {
                        "CONNECTED" -> "Connected"
                        "EXPIRED" -> "Reconnect"
                        else -> connection.status.lowercase().replaceFirstChar { it.uppercase() }
                    },
                    color = when (connection.status) {
                        "CONNECTED" -> c.positive
                        "EXPIRED" -> c.negative
                        else -> c.textTertiary
                    },
                )
            }

            HorizontalDivider(color = c.border.copy(alpha = 0.6f))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Last sync", style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
                    Text(formatSyncTime(connection.lastSyncedAt), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Coverage", style = MaterialTheme.typography.labelSmall, color = c.textTertiary)
                    Text(
                        if (connection.metricDays > 0) "${connection.metricDays} days stored" else "Waiting for first sync",
                        style = MaterialTheme.typography.bodySmall,
                        color = c.textSecondary,
                    )
                }
            }

            if (connection.lastError != null) {
                InfoBanner(
                    title = "Needs attention",
                    message = connection.lastError,
                    tint = c.negative,
                    icon = Icons.Filled.Refresh,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(
                    text = if (busy) "Working…" else "Sync now",
                    onClick = onSync,
                    enabled = !busy,
                    icon = Icons.Filled.Refresh,
                    modifier = Modifier.weight(1f),
                )
                GhostButton(
                    text = "Permissions",
                    onClick = onScopes,
                    icon = Icons.Filled.Lock,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton(
                    text = "Disconnect",
                    onClick = onDisconnect,
                    destructive = true,
                    modifier = Modifier.weight(1f),
                )
                if (connection.connectedAt != null) {
                    Text(
                        "Connected ${formatAbsoluteTime(connection.connectedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textTertiary,
                        modifier = Modifier.weight(1f).padding(top = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectRow(
    info: PlatformInfoDto,
    platform: Platform,
    connected: Boolean,
    busy: Boolean,
    onConnect: () -> Unit,
) {
    val c = pulseColors()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.card)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlatformMark(platform, size = 34.dp, dimmed = !connected)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                platform.label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = when {
                    connected -> "Already connected"
                    !info.oauthConfigured -> info.notes.ifBlank { "Developer credentials required" }
                    platform.availability.isNotBlank() -> platform.availability
                    else -> info.capabilities.take(3).joinToString(", ").ifBlank { "Ready to connect" }
                },
                style = MaterialTheme.typography.labelSmall,
                color = c.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (connected) {
            Pill(text = "Linked", color = c.positive, leading = Icons.Filled.Link)
        } else if (busy) {
            CircularProgressIndicator(color = c.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        } else {
            GhostButton(
                text = if (info.oauthConfigured) "Connect" else "Details",
                onClick = onConnect,
                icon = Icons.Filled.Link,
            )
        }
    }
}

private fun fallbackPlatformInfos(): List<PlatformInfoDto> = Platform.entries.map { platform ->
    PlatformInfoDto(
        id = platform.id,
        name = platform.label,
        glyph = platform.glyph,
        oauthConfigured = false,
        revenueAccess = when (platform.revenueAccess.name) {
            "REPORTED" -> "reported"
            "CREATOR_PROGRAM" -> "creator_program"
            "PARTIAL" -> "partial"
            else -> "unavailable"
        },
        revenueNote = platform.revenueNote,
        notes = "Waiting for the backend platform catalog.",
        capabilities = emptyList(),
        requiredEnv = emptyList(),
    )
}
