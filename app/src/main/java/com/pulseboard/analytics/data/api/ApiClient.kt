package com.pulseboard.analytics.data.api

import com.pulseboard.analytics.BuildConfig
import com.pulseboard.analytics.data.SessionStore
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Builds Retrofit lazily so the server URL can be changed at runtime from Settings without
 * restarting the app. Access tokens are attached here and never stored in plain text on disk.
 */
class ApiClient(
    private val session: SessionStore,
    private val baseUrlProvider: () -> String,
) {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        isLenient = true
    }

    private val logging = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
    }

    private val okHttp: OkHttpClient = OkHttpClient.Builder()
        // Fail fast when no server is listening: a 10 second connect timeout turns "nothing is
        // running at this address" into a clear message instead of a long hang.
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .addInterceptor { chain ->
            val builder = chain.request().newBuilder()
                .header("Accept", "application/json")
                .header("User-Agent", "Pulseboard-Android/${BuildConfig.VERSION_NAME}")
            session.accessToken()?.let { builder.header("Authorization", "Bearer $it") }
            chain.proceed(builder.build())
        }
        .addInterceptor(logging)
        .build()

    private var cachedApi: PulseApi? = null
    private var cachedBaseUrl: String? = null

    fun api(): PulseApi {
        val base = normalise(baseUrlProvider())
        synchronized(this) {
            val existing = cachedApi
            if (existing != null && cachedBaseUrl == base) return existing
            val retrofit = Retrofit.Builder()
                .baseUrl(base)
                .client(okHttp)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
            val created = retrofit.create(PulseApi::class.java)
            cachedApi = created
            cachedBaseUrl = base
            return created
        }
    }

    fun normalise(url: String): String {
        val trimmed = url.trim().ifBlank { BuildConfig.DEFAULT_API_BASE_URL }
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
        return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    }

    fun currentBaseUrl(): String = normalise(baseUrlProvider())
}
