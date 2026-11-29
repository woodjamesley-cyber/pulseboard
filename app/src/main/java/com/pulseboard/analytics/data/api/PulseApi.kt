package com.pulseboard.analytics.data.api

import okhttp3.ResponseBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

interface PulseApi {

    // ---- Account ----
    @POST("v1/auth/register")
    suspend fun register(@Body body: RegisterRequest): AuthResponse

    @POST("v1/auth/login")
    suspend fun login(@Body body: LoginRequest): AuthResponse

    @POST("v1/auth/refresh")
    suspend fun refresh(@Body body: RefreshRequest): AuthResponse

    @POST("v1/auth/logout")
    suspend fun logout(): OkResponse

    @POST("v1/auth/password/forgot")
    suspend fun forgotPassword(@Body body: ForgotPasswordRequest): OkResponse

    @POST("v1/auth/password/reset")
    suspend fun resetPassword(@Body body: ResetPasswordRequest): OkResponse

    @GET("v1/me")
    suspend fun me(): UserDto

    @PATCH("v1/me")
    suspend fun updateProfile(@Body body: UpdateProfileRequest): UserDto

    @POST("v1/me/avatar")
    suspend fun uploadAvatar(@Body body: AvatarRequest): UserDto

    // ---- Platforms & connections ----
    @GET("v1/platforms")
    suspend fun platforms(): List<PlatformInfoDto>

    @GET("v1/connections")
    suspend fun connections(): List<ConnectionDto>

    @POST("v1/connections/{id}/sync")
    suspend fun syncConnection(@Path("id") id: String): ConnectionDto

    @DELETE("v1/connections/{id}")
    suspend fun deleteConnection(@Path("id") id: String): OkResponse

    @GET("v1/oauth/{platform}/start")
    suspend fun oauthStart(
        @Path("platform") platform: String,
        @Query("redirect_uri") redirectUri: String? = null,
    ): OAuthStartDto

    // ---- Analytics ----
    @GET("v1/analytics/overview")
    suspend fun overview(
        @Query("from") from: String,
        @Query("to") to: String,
        @Query("platforms") platforms: String? = null,
    ): OverviewDto

    @GET("v1/analytics/timeseries")
    suspend fun timeseries(
        @Query("metric") metric: String,
        @Query("from") from: String,
        @Query("to") to: String,
        @Query("granularity") granularity: String,
        @Query("platforms") platforms: String? = null,
        @Query("split") split: String? = null,
    ): TimeseriesDto

    @GET("v1/analytics/platforms/{platform}")
    suspend fun platformAnalytics(
        @Path("platform") platform: String,
        @Query("from") from: String,
        @Query("to") to: String,
    ): PlatformAnalyticsDto

    @GET("v1/content/top")
    suspend fun topContent(
        @Query("from") from: String,
        @Query("to") to: String,
        @Query("sort") sort: String,
        @Query("platform") platform: String? = null,
        @Query("limit") limit: Int = 20,
    ): ContentListDto

    @GET("v1/revenue")
    suspend fun revenue(
        @Query("from") from: String,
        @Query("to") to: String,
    ): RevenueDto

    @GET("v1/insights")
    suspend fun insights(
        @Query("from") from: String,
        @Query("to") to: String,
    ): InsightsDto

    // ---- Notifications ----
    @GET("v1/notifications")
    suspend fun notifications(@Query("limit") limit: Int = 30): NotificationsDto

    @POST("v1/notifications/read")
    suspend fun markNotificationsRead(@Body body: MarkReadRequest): OkResponse

    @GET("v1/notifications/settings")
    suspend fun notificationSettings(): NotificationSettingsDto

    @PUT("v1/notifications/settings")
    suspend fun updateNotificationSettings(@Body body: NotificationSettingsDto): NotificationSettingsDto

    // ---- Export ----
    @GET("v1/export/csv")
    suspend fun exportCsv(
        @Query("from") from: String,
        @Query("to") to: String,
    ): ResponseBody
}
