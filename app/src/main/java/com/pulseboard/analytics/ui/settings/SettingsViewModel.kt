package com.pulseboard.analytics.ui.settings

import android.content.Intent
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pulseboard.analytics.AppContainer
import com.pulseboard.analytics.data.ApiResult
import com.pulseboard.analytics.data.api.ContentDto
import com.pulseboard.analytics.data.api.NotificationSettingsDto
import com.pulseboard.analytics.data.api.OverviewDto
import com.pulseboard.analytics.data.api.RevenueDto
import com.pulseboard.analytics.data.api.UserDto
import com.pulseboard.analytics.data.model.ContentSort
import com.pulseboard.analytics.data.model.DateRange
import com.pulseboard.analytics.data.model.Platform
import com.pulseboard.analytics.data.model.RangePreset
import com.pulseboard.analytics.util.ExportManager
import com.pulseboard.analytics.util.PdfReport
import com.pulseboard.analytics.util.PdfRow
import com.pulseboard.analytics.util.PdfSection
import com.pulseboard.analytics.util.formatCompact
import com.pulseboard.analytics.util.formatMoney
import com.pulseboard.analytics.util.formatPercent
import com.pulseboard.analytics.util.formatRangeLabel
import kotlinx.coroutines.launch

data class SettingsUiState(
    val user: UserDto? = null,
    val theme: String = "dark",
    val serverUrl: String = "",
    val notifications: NotificationSettingsDto = NotificationSettingsDto(),
    val range: DateRange = DateRange.of(RangePreset.LAST_30),
    val overview: OverviewDto? = null,
    val revenue: RevenueDto? = null,
    val topContent: List<ContentDto> = emptyList(),
    val loading: Boolean = true,
    val saving: Boolean = false,
    val exporting: Boolean = false,
    val message: String? = null,
    val messageIsError: Boolean = false,
    val pendingShare: Intent? = null,
)

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    private val repo = container.repository
    private val settings = container.settings
    private val exporter = ExportManager(container.appContext)

    var state by mutableStateOf(
        SettingsUiState(
            theme = settings.current().themeMode,
            serverUrl = repo.currentServerUrl(),
            range = DateRange.of(RangePreset.fromKey(settings.current().lastRange)),
        )
    )
        private set

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            state = state.copy(loading = state.user == null)
            val me = repo.me()
            val notifications = repo.notificationSettings()
            val overview = repo.overview(state.range)
            val revenue = repo.revenue(state.range)
            val content = repo.topContent(state.range, ContentSort.VIEWS, limit = 8)
            state = state.copy(
                loading = false,
                user = (me as? ApiResult.Ok)?.data ?: state.user,
                notifications = (notifications as? ApiResult.Ok)?.data ?: state.notifications,
                overview = (overview as? ApiResult.Ok)?.data,
                revenue = (revenue as? ApiResult.Ok)?.data,
                topContent = (content as? ApiResult.Ok)?.data?.items ?: emptyList(),
                serverUrl = repo.currentServerUrl(),
            )
        }
    }

    fun setTheme(mode: String) {
        settings.setThemeMode(mode)
        state = state.copy(theme = mode)
        viewModelScope.launch {
            when (val result = repo.updateProfile(null, mode)) {
                is ApiResult.Ok -> state = state.copy(user = result.data)
                is ApiResult.Err -> Unit
            }
        }
    }

    fun rename(displayName: String) {
        val trimmed = displayName.trim()
        if (trimmed.length < 2) {
            state = state.copy(message = "Names need at least two characters.", messageIsError = true)
            return
        }
        viewModelScope.launch {
            state = state.copy(saving = true, message = null)
            when (val result = repo.updateProfile(trimmed, null)) {
                is ApiResult.Ok -> state = state.copy(
                    saving = false,
                    user = result.data,
                    message = "Profile updated.",
                    messageIsError = false,
                )
                is ApiResult.Err -> state = state.copy(saving = false, message = result.message, messageIsError = true)
            }
        }
    }

    fun uploadAvatar(bytes: ByteArray, mimeType: String) {
        if (bytes.isEmpty()) {
            state = state.copy(message = "That image couldn't be read.", messageIsError = true)
            return
        }
        if (bytes.size > 3 * 1024 * 1024) {
            state = state.copy(message = "Pick an image under 3 MB.", messageIsError = true)
            return
        }
        viewModelScope.launch {
            state = state.copy(saving = true, message = null)
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            when (val result = repo.uploadAvatar(encoded, mimeType)) {
                is ApiResult.Ok -> state = state.copy(
                    saving = false,
                    user = result.data,
                    message = "Profile picture updated.",
                    messageIsError = false,
                )
                is ApiResult.Err -> state = state.copy(saving = false, message = result.message, messageIsError = true)
            }
        }
    }

    fun saveServerUrl(url: String) {
        val trimmed = url.trim()
        if (trimmed.isBlank()) {
            state = state.copy(message = "Enter a server URL first.", messageIsError = true)
            return
        }
        repo.setServerUrl(trimmed)
        state = state.copy(
            serverUrl = repo.currentServerUrl(),
            message = "Now talking to ${repo.currentServerUrl()}",
            messageIsError = false,
        )
    }

    fun updateNotifications(transform: (NotificationSettingsDto) -> NotificationSettingsDto) {
        val previous = state.notifications
        val next = transform(previous)
        state = state.copy(notifications = next)
        viewModelScope.launch {
            when (val result = repo.updateNotificationSettings(next)) {
                is ApiResult.Ok -> state = state.copy(notifications = result.data)
                is ApiResult.Err -> state = state.copy(
                    notifications = previous,
                    message = result.message,
                    messageIsError = true,
                )
            }
        }
    }

    fun exportCsv() {
        viewModelScope.launch {
            state = state.copy(exporting = true, message = null)
            when (val result = repo.exportCsv(state.range)) {
                is ApiResult.Ok -> {
                    val file = exporter.writeCsv(
                        "pulseboard-${state.range.fromIso}-to-${state.range.toIso}.csv",
                        result.data,
                    )
                    state = state.copy(
                        exporting = false,
                        pendingShare = exporter.shareIntent(file, "text/csv", "Pulseboard analytics export"),
                        message = "CSV ready to share.",
                    )
                }
                is ApiResult.Err -> state = state.copy(
                    exporting = false,
                    message = result.message,
                    messageIsError = true,
                )
            }
        }
    }

    fun exportPdf() {
        val overview = state.overview
        if (overview == null) {
            state = state.copy(message = "Load your dashboard once before exporting a report.", messageIsError = true)
            return
        }
        state = state.copy(exporting = true, message = null)
        val report = buildReport(overview, state.revenue, state.topContent, state.user)
        runCatching {
            val file = exporter.writePdf("pulseboard-report-${ExportManager.timestamp()}.pdf", report)
            state = state.copy(
                exporting = false,
                pendingShare = exporter.shareIntent(file, "application/pdf", "Pulseboard monthly report"),
                message = "PDF report ready to share.",
            )
        }.onFailure {
            state = state.copy(
                exporting = false,
                message = "Couldn't build the PDF: ${it.message}",
                messageIsError = true,
            )
        }
    }

    fun consumeShare() {
        state = state.copy(pendingShare = null)
    }

    fun dismissMessage() {
        state = state.copy(message = null)
    }

    private fun buildReport(
        overview: OverviewDto,
        revenue: RevenueDto?,
        content: List<ContentDto>,
        user: UserDto?,
    ): PdfReport {
        val totals = overview.totals
        val meta = listOf(
            PdfRow("Workspace", user?.displayName ?: "Pulseboard creator"),
            PdfRow("Reporting period", formatRangeLabel(overview.from, overview.to)),
            PdfRow("Connected platforms", overview.platforms.size.toString()),
            PdfRow("Last sync", overview.lastSyncedAt ?: "not reported"),
        )
        val totalsSection = PdfSection(
            heading = "Combined totals",
            rows = listOf(
                PdfRow("Views", formatCompact(totals.views)),
                PdfRow("Followers", formatCompact(totals.followers)),
                PdfRow("Subscribers", formatCompact(totals.subscribers)),
                PdfRow("Likes", formatCompact(totals.likes)),
                PdfRow("Comments", formatCompact(totals.comments)),
                PdfRow("Shares", formatCompact(totals.shares)),
                PdfRow("Engagement", formatCompact(totals.engagement)),
                PdfRow("Reported revenue", formatMoney(totals.revenueCents, overview.currency)),
            ),
        )
        val platformSection = PdfSection(
            heading = "Platform breakdown",
            rows = overview.platforms.map { summary ->
                val platform = Platform.fromId(summary.platform)
                PdfRow(
                    platform?.label ?: summary.platform,
                    "${formatCompact(summary.totals.views)} views · ${formatCompact(summary.totals.followers)} followers",
                )
            },
        )
        val revenueSection = revenue?.let {
            PdfSection(
                heading = "Revenue sources",
                rows = it.byPlatform.map { row ->
                    PdfRow(
                        Platform.fromId(row.platform)?.label ?: row.platform,
                        "${formatMoney(row.cents, row.currency)} (${row.source})",
                    )
                },
                note = it.disclosure.ifBlank { "Reported figures come from official platform APIs." },
            )
        }
        val contentSection = PdfSection(
            heading = "Top performing content",
            rows = content.take(8).map { item ->
                PdfRow(
                    item.title.take(60).ifBlank { "Untitled" },
                    "${formatCompact(item.views)} views · ${formatPercent(item.engagementRate, 2)} engagement",
                )
            },
        )
        return PdfReport(
            title = "Pulseboard analytics report",
            subtitle = "Generated ${ExportManager.timestamp()} from official platform APIs",
            meta = meta,
            sections = listOfNotNull(totalsSection, platformSection, revenueSection, contentSection),
            footer = "Pulseboard never fabricates metrics. Values marked unavailable are omitted rather than estimated. " +
                "Revenue labelled 'reported' comes directly from the platform; 'estimated' values are derived from partial data.",
        )
    }
}
