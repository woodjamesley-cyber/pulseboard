package com.pulseboard.analytics.data

import com.pulseboard.analytics.data.api.ApiClient
import com.pulseboard.analytics.data.api.ApiErrorDto
import com.pulseboard.analytics.data.api.AuthResponse
import com.pulseboard.analytics.data.api.AvatarRequest
import com.pulseboard.analytics.data.api.ConnectionDto
import com.pulseboard.analytics.data.api.ContentListDto
import com.pulseboard.analytics.data.api.ForgotPasswordRequest
import com.pulseboard.analytics.data.api.InsightsDto
import com.pulseboard.analytics.data.api.LoginRequest
import com.pulseboard.analytics.data.api.MarkReadRequest
import com.pulseboard.analytics.data.api.NotificationSettingsDto
import com.pulseboard.analytics.data.api.NotificationsDto
import com.pulseboard.analytics.data.api.OAuthStartDto
import com.pulseboard.analytics.data.api.OkResponse
import com.pulseboard.analytics.data.api.OverviewDto
import com.pulseboard.analytics.data.api.PlatformAnalyticsDto
import com.pulseboard.analytics.data.api.PlatformInfoDto
import com.pulseboard.analytics.data.api.PulseApi
import com.pulseboard.analytics.data.api.RefreshRequest
import com.pulseboard.analytics.data.api.RegisterRequest
import com.pulseboard.analytics.data.api.ResetPasswordRequest
import com.pulseboard.analytics.data.api.RevenueDto
import com.pulseboard.analytics.data.api.TimeseriesDto
import com.pulseboard.analytics.data.api.UpdateProfileRequest
import com.pulseboard.analytics.data.api.UserDto
import com.pulseboard.analytics.data.model.ContentSort
import com.pulseboard.analytics.data.model.DateRange
import com.pulseboard.analytics.data.model.Platform
import kotlinx.coroutines.flow.StateFlow
import retrofit2.HttpException
import java.io.IOException
import java.net.SocketTimeoutException

sealed interface ApiResult<out T> {
    data class Ok<T>(val data: T) : ApiResult<T>
    data class Err(
        val message: String,
        val code: String? = null,
        val status: Int? = null,
        val requiredEnv: List<String> = emptyList(),
        val docsUrl: String? = null,
    ) : ApiResult<Nothing>
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Ok -> ApiResult.Ok(transform(data))
    is ApiResult.Err -> this
}

/**
 * Single source of truth for every backend interaction. Handles bearer auth, one-shot token
 * refresh on 401, and converts all failures into human-readable [ApiResult.Err]s that the UI can
 * render without guessing.
 */
class Repository(
    private val client: ApiClient,
    private val session: SessionStore,
    private val settings: SettingsStore,
) {
    private val api: PulseApi get() = client.api()

    val sessionFlow: StateFlow<SessionState> = session.state
    val appSettings: StateFlow<AppSettings> = settings.settings

    fun isSignedIn(): Boolean = session.state.value.authenticated
    fun currentServerUrl(): String = client.currentBaseUrl()
    fun setServerUrl(url: String) = settings.setServerUrl(url)

    // ---------------------------------------------------------------- auth

    suspend fun register(email: String, password: String, displayName: String): ApiResult<UserDto> =
        applyAuth(call(auth = false) {
            it.register(RegisterRequest(email.trim().lowercase(), password, displayName.trim()))
        })

    suspend fun login(email: String, password: String): ApiResult<UserDto> =
        applyAuth(call(auth = false) {
            it.login(LoginRequest(email.trim().lowercase(), password))
        })

    suspend fun forgotPassword(email: String): ApiResult<OkResponse> =
        call(auth = false) { it.forgotPassword(ForgotPasswordRequest(email.trim().lowercase())) }

    suspend fun resetPassword(token: String, password: String): ApiResult<OkResponse> =
        call(auth = false) { it.resetPassword(ResetPasswordRequest(token, password)) }

    suspend fun logout() {
        runCatching { call { it.logout() } }
        session.clear()
    }

    suspend fun me(): ApiResult<UserDto> = call { it.me() }

    suspend fun updateProfile(displayName: String?, theme: String?): ApiResult<UserDto> =
        call { it.updateProfile(UpdateProfileRequest(displayName = displayName, theme = theme)) }

    suspend fun uploadAvatar(imageBase64: String, mimeType: String): ApiResult<UserDto> =
        call { it.uploadAvatar(AvatarRequest(imageBase64, mimeType)) }

    // --------------------------------------------------------- platforms

    suspend fun platforms(): ApiResult<List<PlatformInfoDto>> = call { it.platforms() }

    suspend fun connections(): ApiResult<List<ConnectionDto>> = call { it.connections() }

    suspend fun syncConnection(id: String): ApiResult<ConnectionDto> = call { it.syncConnection(id) }

    suspend fun disconnect(id: String): ApiResult<OkResponse> = call { it.deleteConnection(id) }

    suspend fun startOAuth(platform: Platform, redirectUri: String): ApiResult<OAuthStartDto> =
        call { it.oauthStart(platform.id, redirectUri) }

    /** Pulls fresh data for every healthy connection. Returns how many were refreshed. */
    suspend fun syncAllConnections(): ApiResult<Int> {
        val list = when (val res = connections()) {
            is ApiResult.Ok -> res.data
            is ApiResult.Err -> return res
        }
        if (list.isEmpty()) return ApiResult.Ok(0)
        var synced = 0
        var lastError: ApiResult.Err? = null
        list.filter { it.status != "EXPIRED" }.forEach { connection ->
            when (val res = syncConnection(connection.id)) {
                is ApiResult.Ok -> synced++
                is ApiResult.Err -> lastError = res
            }
        }
        return if (synced == 0 && lastError != null) lastError else ApiResult.Ok(synced)
    }

    // --------------------------------------------------------- analytics

    suspend fun overview(range: DateRange, platforms: List<Platform> = emptyList()): ApiResult<OverviewDto> =
        call { it.overview(range.fromIso, range.toIso, platforms.joinToString(",") { p -> p.id }.ifBlank { null }) }

    suspend fun timeseries(
        metric: String,
        range: DateRange,
        splitByPlatform: Boolean,
        platforms: List<Platform> = emptyList(),
    ): ApiResult<TimeseriesDto> = call {
        it.timeseries(
            metric = metric,
            from = range.fromIso,
            to = range.toIso,
            granularity = range.granularity,
            platforms = platforms.joinToString(",") { p -> p.id }.ifBlank { null },
            split = if (splitByPlatform) "platform" else null,
        )
    }

    suspend fun platformAnalytics(platform: Platform, range: DateRange): ApiResult<PlatformAnalyticsDto> =
        call { it.platformAnalytics(platform.id, range.fromIso, range.toIso) }

    suspend fun topContent(
        range: DateRange,
        sort: ContentSort,
        platform: Platform? = null,
        limit: Int = 25,
    ): ApiResult<ContentListDto> =
        call { it.topContent(range.fromIso, range.toIso, sort.key, platform?.id, limit) }

    suspend fun revenue(range: DateRange): ApiResult<RevenueDto> = call { it.revenue(range.fromIso, range.toIso) }

    suspend fun insights(range: DateRange): ApiResult<InsightsDto> = call { it.insights(range.fromIso, range.toIso) }

    // ------------------------------------------------------- notifications

    suspend fun notifications(limit: Int = 30): ApiResult<NotificationsDto> = call { it.notifications(limit) }

    suspend fun markNotificationsRead(ids: List<String>, all: Boolean = false): ApiResult<OkResponse> =
        call { it.markNotificationsRead(MarkReadRequest(ids, all)) }

    suspend fun notificationSettings(): ApiResult<NotificationSettingsDto> = call { it.notificationSettings() }

    suspend fun updateNotificationSettings(body: NotificationSettingsDto): ApiResult<NotificationSettingsDto> =
        call { it.updateNotificationSettings(body) }

    // ------------------------------------------------------------- export

    suspend fun exportCsv(range: DateRange): ApiResult<String> = call {
        val body = it.exportCsv(range.fromIso, range.toIso)
        body.use { response -> response.string() }
    }

    // ------------------------------------------------------------ internal

    private fun applyAuth(result: ApiResult<AuthResponse>): ApiResult<UserDto> = when (result) {
        is ApiResult.Ok -> {
            val payload = result.data
            if (payload.accessToken.isBlank() || payload.refreshToken.isBlank()) {
                ApiResult.Err("The server returned an incomplete session.", "EMPTY_SESSION")
            } else {
                session.save(payload.accessToken, payload.refreshToken)
                ApiResult.Ok(payload.user)
            }
        }
        is ApiResult.Err -> result
    }

    private suspend fun refreshSession(): Boolean {
        val refreshToken = session.refreshToken() ?: return false
        return try {
            val response = client.api().refresh(RefreshRequest(refreshToken))
            if (response.accessToken.isBlank()) false
            else {
                session.save(response.accessToken, response.refreshToken)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun <T> call(auth: Boolean = true, block: suspend (PulseApi) -> T): ApiResult<T> {
        val first = attempt { block(api) }
        if (first is ApiResult.Err && first.status == 401 && auth) {
            if (refreshSession()) return attempt { block(api) }
            session.clear()
            return ApiResult.Err(
                message = "Your session expired. Please sign in again.",
                code = "SESSION_EXPIRED",
                status = 401,
            )
        }
        return first
    }

    private suspend fun <T> attempt(block: suspend () -> T): ApiResult<T> = try {
        ApiResult.Ok(block())
    } catch (e: HttpException) {
        val raw = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
        val parsed = raw?.takeIf { it.isNotBlank() }?.let {
            runCatching { client.json.decodeFromString<ApiErrorDto>(it) }.getOrNull()
        }
        ApiResult.Err(
            message = parsed?.message?.takeIf { it.isNotBlank() } ?: httpMessage(e.code()),
            code = parsed?.error?.takeIf { it.isNotBlank() },
            status = e.code(),
            requiredEnv = parsed?.requiredEnv ?: emptyList(),
            docsUrl = parsed?.setupDocsUrl?.takeIf { it.isNotBlank() },
        )
    } catch (e: SocketTimeoutException) {
        ApiResult.Err(
            message = "No Pulseboard server answered at ${client.currentBaseUrl()} (timed out after 10 seconds). " +
                connectionHint(client.currentBaseUrl()),
            code = "TIMEOUT",
        )
    } catch (e: IOException) {
        ApiResult.Err(
            message = "Can't reach the Pulseboard server at ${client.currentBaseUrl()}. " +
                connectionHint(client.currentBaseUrl()),
            code = "NETWORK",
        )
    } catch (e: Exception) {
        ApiResult.Err(e.message ?: "Something went wrong.", "UNKNOWN")
    }

    /**
     * Turns a transport failure into the next action the user can actually take. `10.0.2.2` is the
     * emulator's alias for the host machine, and `localhost` on a phone means the phone itself —
     * both are the most common reasons a self-hosted backend looks "down".
     */
    private fun connectionHint(url: String): String {
        val host = runCatching { java.net.URI(url).host }.getOrNull().orEmpty()
        return when {
            host == "10.0.2.2" ->
                "That address is your computer as seen from the Android emulator, so the backend must be " +
                    "running on the computer that hosts the emulator (docker compose up -d, then keep port 8787 free)."
            host.isBlank() || host == "localhost" || host == "127.0.0.1" ->
                "On a phone or tablet this points at the device itself. Enter your computer's LAN address " +
                    "(for example http://192.168.1.20:8787/) or a public HTTPS address."
            else ->
                "Check that the backend is running, reachable from this network, and that the address " +
                    "(including the port) is correct. Tap \"Server\" below to change it."
        }
    }

    private fun httpMessage(status: Int): String = when (status) {
        400 -> "That request was not valid."
        401 -> "Those credentials were not accepted."
        403 -> "You don't have access to that resource."
        404 -> "We couldn't find what you were looking for."
        409 -> "That action conflicts with the current state."
        422 -> "Please check the values you entered."
        429 -> "Too many requests — please slow down."
        in 500..599 -> "The Pulseboard server ran into a problem. Try again shortly."
        else -> "Request failed ($status)."
    }
}
