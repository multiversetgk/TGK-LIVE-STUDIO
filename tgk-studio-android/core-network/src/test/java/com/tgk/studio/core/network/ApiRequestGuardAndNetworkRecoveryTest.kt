package com.tgk.studio.core.network

import com.google.common.truth.Truth.assertThat
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

class ApiRequestGuardAndNetworkRecoveryTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `rate limiter enforces per-host capacity and returns HTTP 429 on burst exhaustion`() {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(200).setBody("ok")) }

        var fakeClockNanos = 1_000_000_000L
        val limiter = HostTokenBucketRateLimiter(
            config = RateLimiterConfig(capacityPerHost = 2, refillTokensPerSecond = 0.0),
            clockNanos = { fakeClockNanos },
        )
        val client = OkHttpClient.Builder()
            .addInterceptor(
                ApiRequestGuardInterceptor(
                    rateLimiter = limiter,
                    allowLoopbackForTesting = true,
                ),
            )
            .build()

        val url = server.url("/v1/health")
        val r1 = client.newCall(Request.Builder().url(url).build()).execute()
        val r2 = client.newCall(Request.Builder().url(url).build()).execute()
        val r3 = client.newCall(Request.Builder().url(url).build()).execute()

        assertThat(r1.code).isEqualTo(200)
        assertThat(r2.code).isEqualTo(200)
        assertThat(r3.code).isEqualTo(429)
        assertThat(r3.header("Retry-After")).isEqualTo("1")
        r1.close()
        r2.close()
        r3.close()
    }

    @Test
    fun `ApiRequestGuardInterceptor blocks oversized payloads and production loopback requests`() {
        val strictClient = OkHttpClient.Builder()
            .addInterceptor(
                ApiRequestGuardInterceptor(
                    maxRequestBodyBytes = 64L,
                    allowLoopbackForTesting = false,
                ),
            )
            .build()

        var loopbackBlocked = false
        try {
            strictClient.newCall(Request.Builder().url(server.url("/secret")).build()).execute()
        } catch (e: IOException) {
            loopbackBlocked = e.message?.contains("HTTPS_REQUIRED") == true ||
                e.message?.contains("SSRF") == true
        }
        assertThat(loopbackBlocked).isTrue()

        val testPayloadClient = OkHttpClient.Builder()
            .addInterceptor(
                ApiRequestGuardInterceptor(
                    maxRequestBodyBytes = 16L,
                    allowLoopbackForTesting = true,
                ),
            )
            .build()

        var payloadBlocked = false
        try {
            val oversized = "x".repeat(64).toRequestBody("application/json".toMediaType())
            testPayloadClient.newCall(
                Request.Builder().url(server.url("/upload")).post(oversized).build(),
            ).execute()
        } catch (e: IOException) {
            payloadBlocked = e.message?.contains("exceeds 16 byte") == true
        }
        assertThat(payloadBlocked).isTrue()
    }

    @Test
    fun `BackendAuthorizationInterceptor attaches token only to backend host and handles 401 revocation`() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"token_revoked"}"""))

        var revokedCount = 0
        val provider = object : BackendSessionTokenProvider {
            override fun currentBearerToken(): String = "backend-jwt-session-token"
            override fun onUnauthorizedRevoked() {
                revokedCount++
            }
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(
                BackendAuthorizationInterceptor(
                    backendHost = server.hostName,
                    tokenProvider = provider,
                ),
            )
            .build()

        val response = client.newCall(
            Request.Builder().url(server.url("/api/v1/billing/verify-entitlement")).build(),
        ).execute()
        val recorded = server.takeRequest()

        assertThat(recorded.getHeader("Authorization")).isEqualTo("Bearer backend-jwt-session-token")
        assertThat(recorded.getHeader("X-Client-Platform")).isEqualTo("android-native")
        assertThat(response.code).isEqualTo(401)
        assertThat(revokedCount).isEqualTo(1)
        response.close()
    }
}
