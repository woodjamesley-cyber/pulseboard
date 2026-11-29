package com.pulseboard.analytics.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.BuildConfig
import com.pulseboard.analytics.UiConfig
import com.pulseboard.analytics.data.api.NotificationSettingsDto
import com.pulseboard.analytics.ui.AppNav
import com.pulseboard.analytics.ui.ScreenScaffold
import com.pulseboard.analytics.ui.ShellViewModel
import com.pulseboard.analytics.ui.appViewModel
import com.pulseboard.analytics.ui.components.AvatarCircle
import com.pulseboard.analytics.ui.components.DropdownSelector
import com.pulseboard.analytics.ui.components.GhostButton
import com.pulseboard.analytics.ui.components.InfoBanner
import com.pulseboard.analytics.ui.components.Pill
import com.pulseboard.analytics.ui.components.PrimaryButton
import com.pulseboard.analytics.ui.components.PulseTextField
import com.pulseboard.analytics.ui.components.SectionHeader
import com.pulseboard.analytics.ui.components.SegmentedControl
import com.pulseboard.analytics.ui.components.SettingsSwitchRow
import com.pulseboard.analytics.ui.components.SurfaceCard
import com.pulseboard.analytics.ui.theme.pulseColors
import com.pulseboard.analytics.util.formatRangeLabel
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SettingsScreen(container: AppContainer, nav: AppNav, shellVm: ShellViewModel) {
    val vm = appViewModel(container) { SettingsViewModel(it) }
    val state = vm.state
    val c = pulseColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editingName by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf("") }
    var editingServer by remember { mutableStateOf(false) }
    var serverDraft by remember { mutableStateOf("") }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val bytes = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()
            val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
            if (bytes != null) vm.uploadAvatar(bytes, mime)
        }
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        vm.updateNotifications { it.copy(pushEnabled = granted) }
    }

    LaunchedEffect(state.user) {
        state.user?.let(shellVm::updateUser)
    }

    LaunchedEffect(state.pendingShare) {
        val intent = state.pendingShare ?: return@LaunchedEffect
        runCatching { context.startActivity(intent) }
        vm.consumeShare()
    }

    ScreenScaffold(
        title = "Settings",
        subtitle = "Profile, appearance, notifications and exports",
        onBack = nav::back,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.message != null) {
                item {
                    InfoBanner(
                        title = if (state.messageIsError) "Heads up" else "Saved",
                        message = state.message,
                        tint = if (state.messageIsError) c.negative else c.positive,
                    )
                }
            }

            item {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.clickable { imagePicker.launch("image/*") }) {
                                AvatarCircle(
                                    name = state.user?.displayName ?: "Creator",
                                    imageUrl = state.user?.avatarUrl,
                                    size = 58.dp,
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(c.accent),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Filled.Add,
                                        contentDescription = "Change picture",
                                        tint = androidx.compose.ui.graphics.Color.White,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    state.user?.displayName ?: "Your profile",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    state.user?.email ?: "—",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = c.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Pill(text = "Tap photo to change", color = c.textTertiary)
                            }
                            IconButton(onClick = {
                                nameDraft = state.user?.displayName ?: ""
                                editingName = true
                            }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit name", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (state.saving) {
                            Text("Saving…", style = MaterialTheme.typography.labelSmall, color = c.accent)
                        }
                    }
                }
            }

            item {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Palette, contentDescription = null, tint = c.accent, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Appearance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        SegmentedControl(
                            options = listOf("dark" to "Dark", "light" to "Light", "system" to "System"),
                            selectedKey = state.theme,
                            onSelect = vm::setTheme,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "The dark theme is tuned for long analytics sessions; light mode keeps contrast high on tablets.",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textTertiary,
                        )
                    }
                }
            }

            item {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Notifications, contentDescription = null, tint = c.accent, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Notifications", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            GhostButton(
                                text = "Allow system notifications",
                                onClick = { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                icon = Icons.Filled.Notifications,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        SettingsSwitchRow(
                            title = "Insight notifications",
                            description = "Milestones, view spikes, popular posts and revenue updates.",
                            checked = state.notifications.pushEnabled,
                            onCheckedChange = { enabled -> vm.updateNotifications { it.copy(pushEnabled = enabled) } },
                        )
                        SettingsSwitchRow(
                            title = "Follower & subscriber milestones",
                            checked = state.notifications.milestones,
                            onCheckedChange = { enabled -> vm.updateNotifications { it.copy(milestones = enabled) } },
                        )
                        SettingsSwitchRow(
                            title = "Major view increases",
                            checked = state.notifications.spikes,
                            onCheckedChange = { enabled -> vm.updateNotifications { it.copy(spikes = enabled) } },
                        )
                        SettingsSwitchRow(
                            title = "Popular content",
                            checked = state.notifications.contentPerformance,
                            onCheckedChange = { enabled -> vm.updateNotifications { it.copy(contentPerformance = enabled) } },
                        )
                        SettingsSwitchRow(
                            title = "Revenue updates",
                            checked = state.notifications.revenue,
                            onCheckedChange = { enabled -> vm.updateNotifications { it.copy(revenue = enabled) } },
                        )
                        SettingsSwitchRow(
                            title = "Unusual engagement changes",
                            checked = state.notifications.unusualEngagement,
                            onCheckedChange = { enabled -> vm.updateNotifications { it.copy(unusualEngagement = enabled) } },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DropdownSelector(
                                label = "Milestone step",
                                selected = state.notifications.followerMilestoneStep,
                                options = listOf(100, 500, 1000, 5000, 10000),
                                optionLabel = { "+$it" },
                                onSelect = { step -> vm.updateNotifications { it.copy(followerMilestoneStep = step) } },
                                modifier = Modifier.weight(1f),
                            )
                            DropdownSelector(
                                label = "Spike",
                                selected = state.notifications.viewsSpikePercent,
                                options = listOf(20, 35, 50, 100),
                                optionLabel = { "$it%" },
                                onSelect = { pct -> vm.updateNotifications { it.copy(viewsSpikePercent = pct) } },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        SettingsSwitchRow(
                            title = "Quiet hours",
                            description = "Hold notifications overnight.",
                            checked = state.notifications.quietHoursEnabled,
                            onCheckedChange = { enabled -> vm.updateNotifications { it.copy(quietHoursEnabled = enabled) } },
                        )
                        if (state.notifications.quietHoursEnabled) {
                            HourStepper(
                                label = "From",
                                hour = state.notifications.quietStart,
                                onChange = { hour -> vm.updateNotifications { it.copy(quietStart = hour) } },
                            )
                            HourStepper(
                                label = "Until",
                                hour = state.notifications.quietEnd,
                                onChange = { hour -> vm.updateNotifications { it.copy(quietEnd = hour) } },
                            )
                        }
                    }
                }
            }

            item {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = "Reports & export",
                            subtitle = formatRangeLabel(state.range.fromIso, state.range.toIso),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GhostButton(
                                text = "Export CSV",
                                onClick = vm::exportCsv,
                                icon = Icons.Filled.FileDownload,
                                enabled = !state.exporting,
                                modifier = Modifier.weight(1f),
                            )
                            GhostButton(
                                text = "PDF report",
                                onClick = vm::exportPdf,
                                icon = Icons.Filled.PictureAsPdf,
                                enabled = !state.exporting,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            "Reports include only metrics you actually have access to. Unavailable values are labelled, " +
                                "not filled in.",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textTertiary,
                        )
                        GhostButton(
                            text = "Share analytics report",
                            onClick = vm::exportPdf,
                            icon = Icons.Filled.Share,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = c.accent, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Server & privacy", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        Text(
                            state.serverUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                        )
                        GhostButton(
                            text = "Change server",
                            onClick = {
                                serverDraft = state.serverUrl
                                editingServer = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Platform access tokens live only on this server, encrypted at rest. The app stores a " +
                                "short-lived session token in the Android Keystore.",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textTertiary,
                        )
                    }
                }
            }

            item {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader("Account", subtitle = state.user?.email)
                        GhostButton(
                            text = "Sign out",
                            onClick = { scope.launch { shellVm.logout() } },
                            icon = Icons.Filled.Logout,
                            destructive = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Signing out clears the session on this device. Connected platforms stay authorized until " +
                                "you disconnect them or revoke access at the platform.",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textTertiary,
                        )
                    }
                }
            }

            item {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader("About", subtitle = "Pulseboard ${BuildConfig.VERSION_NAME}")
                        Text(
                            "An independent creator analytics workspace. Pulseboard is not affiliated with, endorsed by, " +
                                "or sponsored by any social platform. All trademarks belong to their owners.",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.textSecondary,
                        )
                        Text(
                            "Source: ${UiConfig.sourceUrl}",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textTertiary,
                        )
                        Text(
                            "Metrics appear exactly as the platform APIs report them, with the last sync time shown on " +
                                "every screen.",
                            style = MaterialTheme.typography.labelSmall,
                            color = c.textTertiary,
                        )
                    }
                }
            }
        }
    }

    if (editingName) {
        AlertDialog(
            onDismissRequest = { editingName = false },
            title = { Text("Display name") },
            text = {
                PulseTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = "Your name",
                    leadingIcon = Icons.Filled.Person,
                    imeAction = ImeAction.Done,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.rename(nameDraft)
                    editingName = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingName = false }) { Text("Cancel") } },
        )
    }

    if (editingServer) {
        AlertDialog(
            onDismissRequest = { editingServer = false },
            title = { Text("Backend server") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PulseTextField(
                        value = serverDraft,
                        onValueChange = { serverDraft = it },
                        label = "Server URL",
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    )
                    Text(
                        "Use the HTTPS URL of your deployed Pulseboard API. Emulators reach a local server at http://10.0.2.2:8787.",
                        style = MaterialTheme.typography.labelSmall,
                        color = c.textSecondary,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.saveServerUrl(serverDraft)
                    editingServer = false
                    vm.load()
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingServer = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun HourStepper(label: String, hour: Int, onChange: (Int) -> Unit) {
    val c = pulseColors()
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, modifier = Modifier.weight(1f))
        IconButton(onClick = { onChange((hour + 23) % 24) }) {
            Icon(Icons.Filled.Remove, contentDescription = "Earlier", tint = c.textSecondary, modifier = Modifier.size(16.dp))
        }
        Text(
            String.format(Locale.US, "%02d:00", hour),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        IconButton(onClick = { onChange((hour + 1) % 24) }) {
            Icon(Icons.Filled.Add, contentDescription = "Later", tint = c.textSecondary, modifier = Modifier.size(16.dp))
        }
    }
}

@Suppress("unused")
private fun defaults(): NotificationSettingsDto = NotificationSettingsDto()
