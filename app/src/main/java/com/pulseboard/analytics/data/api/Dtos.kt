package com.pulseboard.analytics.data.api

import kotlinx.serialization.Serializable

@Serializable
data class RegisterRequest(val email: String, val password: String, val displayName: String)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class ForgotPasswordRequest(val email: String)

@Serializable
data class ResetPasswordRequest(val token: String, val password: String)

@Serializable
data class AvatarRequest(val imageBase64: String, val mimeType: String)

@Serializable
data class UpdateProfileRequest(
    val displayName: String? = null,
    val theme: String? = null,
)

@Serializable
data class MarkReadRequest(val ids: List<String> = emptyList(), val all: Boolean = false)

@Serializable
data class UserDto(
    val id: String = "",
    val email: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val theme: String = "dark",
    val createdAt: String = "",
)

@Serializable
data class AuthResponse(
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresIn: Long = 0,
    val user: UserDto = UserDto(),
)

@Serializable
data class OkResponse(val ok: Boolean = true, val message: String? = null)

@Serializable
data class ApiErrorDto(
    val error: String = "",
    val message: String = "",
    val requiredEnv: List<String> = emptyList(),
    val setupDocsUrl: String = "",
)

@Serializable
data class MetricLimitDto(val metric: String = "", val reason: String = "")

@Serializable
data class PlatformInfoDto(
    val id: String = "",
    val name: String = "",
    val glyph: String = "",
    val color: String = "#7C5CFF",
    val oauthConfigured: Boolean = false,
    val capabilities: List<String> = emptyList(),
    val unavailable: List<MetricLimitDto> = emptyList(),
    val revenueAccess: String = "unavailable",
    val revenueNote: String = "",
    val notes: String = "",
    val setupDocsUrl: String = "",
    val requiredEnv: List<String> = emptyList(),
    val accessTier: String = "self-serve",
)

@Serializable
data class ConnectionDto(
    val id: String = "",
    val platform: String = "",
    val handle: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val status: String = "CONNECTED",
    val scopes: List<String> = emptyList(),
    val lastSyncedAt: String? = null,
    val connectedAt: String? = null,
    val tokenExpiresAt: String? = null,
    val lastError: String? = null,
    val metricDays: Int = 0,
    val capabilities: List<String> = emptyList(),
    val unavailable: List<MetricLimitDto> = emptyList(),
    val followerCount: Long? = null,
)

@Serializable
data class OAuthStartDto(
    val authorizeUrl: String = "",
    val state: String = "",
    val expiresAt: String = "",
)

@Serializable
data class TotalsDto(
    val views: Long = 0,
    val videoViews: Long = 0,
    val likes: Long = 0,
    val comments: Long = 0,
    val shares: Long = 0,
    val followers: Long = 0,
    val subscribers: Long = 0,
    val profileViews: Long = 0,
    val engagement: Long = 0,
    val reach: Long = 0,
    val impressions: Long = 0,
    val saves: Long = 0,
    val watchMinutes: Long = 0,
    val revenueCents: Long = 0,
)

@Serializable
data class PlatformSummaryDto(
    val platform: String = "",
    val totals: TotalsDto = TotalsDto(),
    val previous: TotalsDto = TotalsDto(),
    val connectionCount: Int = 0,
    val lastSyncedAt: String? = null,
    val status: String = "CONNECTED",
)

@Serializable
data class OverviewDto(
    val from: String = "",
    val to: String = "",
    val totals: TotalsDto = TotalsDto(),
    val previous: TotalsDto = TotalsDto(),
    val platforms: List<PlatformSummaryDto> = emptyList(),
    val lastSyncedAt: String? = null,
    val hasData: Boolean = false,
    val currency: String = "USD",
    val revenueAvailablePlatforms: List<String> = emptyList(),
    val dataQuality: String = "empty",
)

@Serializable
data class PointDto(val date: String = "", val value: Double = 0.0)

@Serializable
data class SeriesDto(
    val key: String = "",
    val platform: String? = null,
    val label: String = "",
    val points: List<PointDto> = emptyList(),
)

@Serializable
data class TimeseriesDto(
    val metric: String = "views",
    val granularity: String = "day",
    val series: List<SeriesDto> = emptyList(),
    val hasData: Boolean = false,
    val unit: String = "count",
)

@Serializable
data class PlatformAnalyticsDto(
    val platform: String = "",
    val totals: TotalsDto = TotalsDto(),
    val previous: TotalsDto = TotalsDto(),
    val series: List<SeriesDto> = emptyList(),
    val unavailable: List<MetricLimitDto> = emptyList(),
    val extras: Map<String, Double> = emptyMap(),
    val content: List<ContentDto> = emptyList(),
    val lastSyncedAt: String? = null,
    val hasData: Boolean = false,
    val currency: String = "USD",
    val notes: String = "",
)

@Serializable
data class ContentDto(
    val id: String = "",
    val platform: String = "",
    val title: String = "",
    val thumbnailUrl: String? = null,
    val permalink: String? = null,
    val publishedAt: String = "",
    val views: Long = 0,
    val likes: Long = 0,
    val comments: Long = 0,
    val shares: Long = 0,
    val saves: Long = 0,
    val engagementRate: Double = 0.0,
    val durationSeconds: Int? = null,
    val revenueCents: Long? = null,
    val kind: String = "post",
)

@Serializable
data class ContentListDto(
    val items: List<ContentDto> = emptyList(),
    val sort: String = "views",
    val hasData: Boolean = false,
)

@Serializable
data class RevenuePlatformDto(
    val platform: String = "",
    val cents: Long = 0,
    val source: String = "unavailable",
    val note: String = "",
    val currency: String = "USD",
)

@Serializable
data class RevenueDto(
    val currency: String = "USD",
    val totalCents: Long = 0,
    val byPlatform: List<RevenuePlatformDto> = emptyList(),
    val series: List<SeriesDto> = emptyList(),
    val periods: Map<String, Long> = emptyMap(),
    val hasData: Boolean = false,
    val disclosure: String = "",
    val lastSyncedAt: String? = null,
)

@Serializable
data class ScoreDto(
    val score: Int = 0,
    val grade: String = "",
    val components: Map<String, Int> = emptyMap(),
)

@Serializable
data class PredictionDto(
    val metric: String = "views",
    val next30Days: Long = 0,
    val confidence: String = "low",
    val points: List<PointDto> = emptyList(),
    val method: String = "",
)

@Serializable
data class PostingTimeDto(
    val dayOfWeek: String = "Mon",
    val hour: Int = 18,
    val score: Double = 0.0,
)

@Serializable
data class InsightsDto(
    val performanceScore: ScoreDto = ScoreDto(),
    val prediction: PredictionDto? = null,
    val bestPostingTimes: List<PostingTimeDto> = emptyList(),
    val engagementRate: Double? = null,
    val followerGrowthWeeks: List<PointDto> = emptyList(),
    val notes: String = "",
    val hasData: Boolean = false,
)

@Serializable
data class NotificationSettingsDto(
    val pushEnabled: Boolean = true,
    val milestones: Boolean = true,
    val spikes: Boolean = true,
    val revenue: Boolean = true,
    val contentPerformance: Boolean = true,
    val unusualEngagement: Boolean = true,
    val quietHoursEnabled: Boolean = false,
    val quietStart: Int = 22,
    val quietEnd: Int = 8,
    val followerMilestoneStep: Int = 1000,
    val viewsSpikePercent: Int = 50,
)

@Serializable
data class NotificationDto(
    val id: String = "",
    val type: String = "milestone",
    val title: String = "",
    val body: String = "",
    val createdAt: String = "",
    val read: Boolean = false,
)

@Serializable
data class NotificationsDto(
    val items: List<NotificationDto> = emptyList(),
    val unread: Int = 0,
)
