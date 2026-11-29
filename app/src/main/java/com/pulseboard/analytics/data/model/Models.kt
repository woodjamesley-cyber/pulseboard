package com.pulseboard.analytics.data.model

import androidx.compose.ui.graphics.Color
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Platform catalog. The backend is authoritative for capabilities, but this local copy lets the
 * app render platform identity (name, brand colour, glyph) even before the first network call and
 * while offline.
 */
enum class Platform(
    val id: String,
    val label: String,
    val glyph: String,
    val color: Color,
    val accent: Color,
    val revenueAccess: RevenueAccess,
    val revenueNote: String,
    val availability: String = "",
) {
    TIKTOK(
        id = "tiktok",
        label = "TikTok",
        glyph = "TT",
        color = Color(0xFF25F4EE),
        accent = Color(0xFFFE2C55),
        revenueAccess = RevenueAccess.CREATOR_PROGRAM,
        revenueNote = "TikTok Creator Rewards payout totals are only available to accounts enrolled in the programme, through TikTok's Display API with revenue scopes.",
    ),
    YOUTUBE(
        id = "youtube",
        label = "YouTube",
        glyph = "YT",
        color = Color(0xFFFF0033),
        accent = Color(0xFFFF5C5C),
        revenueAccess = RevenueAccess.REPORTED,
        revenueNote = "Estimated revenue comes from the YouTube Analytics API (monetary scope) on channels linked to a YouTube Partner Programme account.",
    ),
    INSTAGRAM(
        id = "instagram",
        label = "Instagram",
        glyph = "IG",
        color = Color(0xFFE1306C),
        accent = Color(0xFFF77737),
        revenueAccess = RevenueAccess.UNAVAILABLE,
        revenueNote = "Instagram does not expose creator earnings through the Instagram Graph API. Revenue is reported as unavailable rather than estimated.",
    ),
    FACEBOOK(
        id = "facebook",
        label = "Facebook",
        glyph = "FB",
        color = Color(0xFF1877F2),
        accent = Color(0xFF4293FF),
        revenueAccess = RevenueAccess.PARTIAL,
        revenueNote = "Page monetisation estimates require the facebook_page_monetization_insights permission, granted only to approved partners.",
    ),
    TWITCH(
        id = "twitch",
        label = "Twitch",
        glyph = "TW",
        color = Color(0xFF9146FF),
        accent = Color(0xFFB98BFF),
        revenueAccess = RevenueAccess.UNAVAILABLE,
        revenueNote = "Twitch does not publish per-creator revenue through the public Helix API. Hours streamed and follower data are available.",
    ),
    X(
        id = "x",
        label = "X (Twitter)",
        glyph = "X",
        color = Color(0xFFE7E9EA),
        accent = Color(0xFF71767B),
        revenueAccess = RevenueAccess.UNAVAILABLE,
        revenueNote = "X Ads revenue sharing is not exposed via the v2 API. Impressions and engagement require a paid API tier.",
    ),
    SNAPCHAT(
        id = "snapchat",
        label = "Snapchat",
        glyph = "SC",
        color = Color(0xFFFFFC00),
        accent = Color(0xFFFFD400),
        revenueAccess = RevenueAccess.PARTIAL,
        revenueNote = "Snapchat Public Profile analytics and Story payouts require Snap's Marketing or Public Profile API access, which is granted per-app after review.",
        availability = "Requires Snap developer approval",
    ),
    PINTEREST(
        id = "pinterest",
        label = "Pinterest",
        glyph = "PT",
        color = Color(0xFFE60023),
        accent = Color(0xFFFF4D67),
        revenueAccess = RevenueAccess.UNAVAILABLE,
        revenueNote = "Pinterest does not expose creator earnings through the v5 API.",
    ),
    THREADS(
        id = "threads",
        label = "Threads",
        glyph = "TH",
        color = Color(0xFFB8BEC9),
        accent = Color(0xFF6E7681),
        revenueAccess = RevenueAccess.UNAVAILABLE,
        revenueNote = "Threads Insights does not include monetisation data.",
    );

    val hasRevenue: Boolean
        get() = revenueAccess == RevenueAccess.REPORTED || revenueAccess == RevenueAccess.CREATOR_PROGRAM || revenueAccess == RevenueAccess.PARTIAL

    companion object {
        fun fromId(id: String?): Platform? = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
    }
}

enum class RevenueAccess { REPORTED, CREATOR_PROGRAM, PARTIAL, UNAVAILABLE }

enum class RangePreset(val key: String, val label: String, val shortLabel: String) {
    TODAY("today", "Today", "Today"),
    LAST_7("7d", "Last 7 days", "7D"),
    LAST_30("30d", "Last 30 days", "30D"),
    LAST_90("90d", "Last 90 days", "90D"),
    LAST_12M("12m", "Last 12 months", "12M"),
    ALL("all", "All time", "All"),
    CUSTOM("custom", "Custom range", "Custom");

    companion object {
        fun fromKey(key: String?): RangePreset = entries.firstOrNull { it.key == key } ?: LAST_30
    }
}

data class DateRange(
    val from: LocalDate,
    val to: LocalDate,
    val preset: RangePreset,
) {
    val fromIso: String get() = from.toString()
    val toIso: String get() = to.toString()
    val days: Long get() = ChronoUnit.DAYS.between(from, to) + 1

    /** Automatically picks a sensible chart bucket for the window length. */
    val granularity: String
        get() = when {
            days <= 31 -> "day"
            days <= 120 -> "week"
            else -> "month"
        }

    companion object {
        fun of(preset: RangePreset, today: LocalDate = LocalDate.now()): DateRange = when (preset) {
            RangePreset.TODAY -> DateRange(today, today, preset)
            RangePreset.LAST_7 -> DateRange(today.minusDays(6), today, preset)
            RangePreset.LAST_30 -> DateRange(today.minusDays(29), today, preset)
            RangePreset.LAST_90 -> DateRange(today.minusDays(89), today, preset)
            RangePreset.LAST_12M -> DateRange(today.minusDays(364), today, preset)
            RangePreset.ALL -> DateRange(today.minusDays(729), today, preset)
            RangePreset.CUSTOM -> DateRange(today.minusDays(29), today, preset)
        }

        fun custom(from: LocalDate, to: LocalDate): DateRange = DateRange(
            from = if (from.isAfter(to)) to else from,
            to = if (from.isAfter(to)) from else to,
            preset = RangePreset.CUSTOM,
        )
    }
}

enum class Metric(val key: String, val label: String, val plural: String) {
    VIEWS("views", "Views", "views"),
    LIKES("likes", "Likes", "likes"),
    FOLLOWERS("followers", "Followers", "followers"),
    SUBSCRIBERS("subscribers", "Subscribers", "subscribers"),
    COMMENTS("comments", "Comments", "comments"),
    SHARES("shares", "Shares", "shares"),
    ENGAGEMENT("engagement", "Engagement", "engagements"),
    REVENUE("revenue", "Revenue", "revenue"),
    PROFILE_VIEWS("profileViews", "Profile visits", "profile visits");

    companion object {
        fun fromKey(key: String?): Metric = entries.firstOrNull { it.key == key } ?: VIEWS
    }
}

enum class ContentSort(val key: String, val label: String) {
    VIEWS("views", "Most views"),
    LIKES("likes", "Most likes"),
    COMMENTS("comments", "Most comments"),
    SHARES("shares", "Most shares"),
    ENGAGEMENT("engagement", "Best engagement"),
}

data class TrendPoint(val date: LocalDate?, val label: String, val value: Double)

data class ContentFilter(val sort: ContentSort = ContentSort.VIEWS, val platform: Platform? = null)

fun DayOfWeek.shortLabel(): String = name.take(3).lowercase().replaceFirstChar { it.uppercase() }
