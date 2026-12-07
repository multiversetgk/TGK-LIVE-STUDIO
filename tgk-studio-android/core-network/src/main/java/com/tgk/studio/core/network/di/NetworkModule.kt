package com.tgk.studio.core.network.di

import com.tgk.studio.core.logging.StreamKeyRedactor
import com.tgk.studio.core.network.ApiRequestGuardInterceptor
import com.tgk.studio.core.network.HostTokenBucketRateLimiter
import com.tgk.studio.core.network.RateLimiterConfig
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private val OFFICIAL_API_ALLOWLIST = setOf(
        "googleapis.com",
        "oauth2.googleapis.com",
        "graph.facebook.com",
    )

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun provideRateLimiter(): HostTokenBucketRateLimiter = HostTokenBucketRateLimiter(
        RateLimiterConfig(capacityPerHost = 30, refillTokensPerSecond = 10.0),
    )

    @Provides
    @Singleton
    fun provideApiRequestGuardInterceptor(
        rateLimiter: HostTokenBucketRateLimiter,
    ): ApiRequestGuardInterceptor = ApiRequestGuardInterceptor(
        rateLimiter = rateLimiter,
        allowedHosts = OFFICIAL_API_ALLOWLIST,
        allowLoopbackForTesting = false,
    )

    @Provides
    @Singleton
    fun provideRedactingLogger(): HttpLoggingInterceptor = HttpLoggingInterceptor { message ->
        // Every network log line passes through StreamKeyRedactor before emission
        val sanitized = StreamKeyRedactor.redact(message)
        if (sanitized.isNotBlank()) {
            android.util.Log.d("TgkHttp", sanitized)
        }
    }.apply {
        level = HttpLoggingInterceptor.Level.BASIC
        redactHeader("Authorization")
        redactHeader("Cookie")
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(
        apiRequestGuardInterceptor: ApiRequestGuardInterceptor,
        loggingInterceptor: HttpLoggingInterceptor,
    ): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .addInterceptor(apiRequestGuardInterceptor)
        .addInterceptor(loggingInterceptor)
        .build()
}
