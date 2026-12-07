package com.tgk.studio.core.network

import com.tgk.studio.core.security.InputAndApiRequestValidator
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class RateLimiterConfig(
    val capacityPerHost: Int = 30,
    val refillTokensPerSecond: Double = 10.0,
    val maxRequestBodyBytes: Long = 2L * 1024L * 1024L, // 2 MB cap
)

/**
 * Thread-safe token bucket rate limiter keyed per destination host.
 */
class HostTokenBucketRateLimiter(
    private val config: RateLimiterConfig = RateLimiterConfig(),
    private val clockNanos: () -> Long = { System.nanoTime() },
) {
    private data class Bucket(
        var tokens: Double,
        var lastRefillNanos: Long,
    )

    private val buckets = ConcurrentHashMap<String, Bucket>()
    private val lock = ReentrantLock()

    fun tryAcquire(host: String): Boolean = lock.withLock {
        val now = clockNanos()
        val key = host.lowercase()
        val bucket = buckets.getOrPut(key) {
            Bucket(tokens = config.capacityPerHost.toDouble(), lastRefillNanos = now)
        }
        val elapsedSeconds = ((now - bucket.lastRefillNanos).coerceAtLeast(0L)) / 1_000_000_000.0
        if (elapsedSeconds > 0.0) {
            bucket.tokens = (bucket.tokens + elapsedSeconds * config.refillTokensPerSecond)
                .coerceAtMost(config.capacityPerHost.toDouble())
            bucket.lastRefillNanos = now
        }
        return if (bucket.tokens >= 1.0) {
            bucket.tokens -= 1.0
            true
        } else {
            false
        }
    }
}

/**
 * OkHttp production guard enforcing:
 * 1. HTTPS-only API requests & SSRF private host blocking (loopback permitted only in explicit test mode).
 * 2. Request payload size ceiling to prevent memory exhaustion.
 * 3. Per-host token-bucket rate limiting (returns synthetic 429 before saturating upstream quotas).
 */
class ApiRequestGuardInterceptor(
    private val rateLimiter: HostTokenBucketRateLimiter = HostTokenBucketRateLimiter(),
    private val allowedHosts: Set<String> = emptySet(),
    private val maxRequestBodyBytes: Long = 2L * 1024L * 1024L,
    private val allowLoopbackForTesting: Boolean = false,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val urlValidation = InputAndApiRequestValidator.validateHttpsApiUrl(
            rawUrl = request.url.toString(),
            allowedHosts = allowedHosts,
            allowLoopbackForTesting = allowLoopbackForTesting,
        )
        if (urlValidation is com.tgk.studio.core.result.TgkResult.Failure) {
            throw IOException("API request blocked [${urlValidation.error.code}]: ${urlValidation.error.userMessage}")
        }

        val contentLength = request.body?.contentLength() ?: 0L
        if (contentLength > maxRequestBodyBytes) {
            throw IOException("API request payload ($contentLength bytes) exceeds $maxRequestBodyBytes byte safety limit.")
        }

        val host = request.url.host
        if (!rateLimiter.tryAcquire(host)) {
            return Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(429)
                .message("Client Rate Limit Exceeded")
                .header("Retry-After", "1")
                .body("""{"error":"rate_limit_exceeded","host":"$host"}""".toResponseBody())
                .build()
        }

        return chain.proceed(request)
    }
}

interface BackendSessionTokenProvider {
    fun currentBearerToken(): String?
    fun onUnauthorizedRevoked()
}

/**
 * Attaches authenticated backend Bearer tokens strictly to authorized backend hosts,
 * never leaking backend session tokens to third-party APIs.
 */
class BackendAuthorizationInterceptor(
    private val backendHost: String,
    private val tokenProvider: BackendSessionTokenProvider,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val request = if (original.url.host.equals(backendHost, ignoreCase = true)) {
            val token = tokenProvider.currentBearerToken()
            if (!token.isNullOrBlank()) {
                original.newBuilder()
                    .header("Authorization", "Bearer $token")
                    .header("X-Client-Platform", "android-native")
                    .build()
            } else {
                original
            }
        } else {
            original
        }

        val response = chain.proceed(request)
        if (response.code == 401 && original.url.host.equals(backendHost, ignoreCase = true)) {
            tokenProvider.onUnauthorizedRevoked()
        }
        return response
    }
}
