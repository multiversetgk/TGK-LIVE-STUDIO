package com.tgk.studio.integrations.facebook

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.domain.platform.AccountAuthStatus
import com.tgk.studio.domain.platform.BroadcastCreateRequest
import com.tgk.studio.domain.platform.BroadcastLifecycleStatus
import com.tgk.studio.domain.platform.InMemoryPlatformTokenStore
import com.tgk.studio.domain.platform.PlatformRetryPolicy
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class FacebookPlatformAdapterMockWebServerTest {

    private lateinit var server: MockWebServer
    private lateinit var tokenStore: InMemoryPlatformTokenStore
    private lateinit var adapter: FacebookPlatformAdapter

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tokenStore = InMemoryPlatformTokenStore()
        val graphClient = MetaGraphApiClient(
            httpClient = OkHttpClient(),
            baseUrl = server.url("/v21.0/").toString(),
        )
        adapter = FacebookPlatformAdapter(
            graphClient = graphClient,
            tokenStore = tokenStore,
            secretStore = FakeKeystoreSecretStore(),
            retryPolicy = PlatformRetryPolicy(maxAttempts = 3, initialDelayMs = 1L, maxDelayMs = 5L),
            clockEpochMs = { 10_000_000L },
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `syncs eligible authorized Page, creates RTMPS live video, and encrypts stream key`() = runTest {
        // 1. me/permissions
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [
                    {"permission": "pages_show_list", "status": "granted"},
                    {"permission": "pages_read_engagement", "status": "granted"},
                    {"permission": "publish_video", "status": "granted"}
                  ]
                }
                """.trimIndent(),
            ),
        )
        // 2. me/accounts
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [{
                    "id": "page_9001",
                    "name": "TGK Gaming Official",
                    "access_token": "page_secret_token_abc",
                    "tasks": ["CREATE_CONTENT", "MODERATE"],
                    "followers_count": 2400
                  }]
                }
                """.trimIndent(),
            ),
        )

        val synced = adapter.syncAuthorizedPages("user_secret_token", expiresAtEpochMs = 20_000_000L)
        assertThat(synced).isInstanceOf(TgkResult.Success::class.java)
        val pages = (synced as TgkResult.Success).data
        assertThat(pages).hasSize(1)
        assertThat(pages[0].authStatus).isEqualTo(AccountAuthStatus.AUTHORIZED)

        // 3. checkAccountEligibility -> me/permissions
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [
                    {"permission": "pages_show_list", "status": "granted"},
                    {"permission": "pages_read_engagement", "status": "granted"},
                    {"permission": "publish_video", "status": "granted"}
                  ]
                }
                """.trimIndent(),
            ),
        )
        // 4. POST /page_9001/live_videos
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "lv_777",
                  "secure_stream_url": "rtmps://live-api-s.facebook.com:443/rtmp/FB-777-secret-key",
                  "permalink_url": "/page_9001/videos/lv_777"
                }
                """.trimIndent(),
            ),
        )

        val broadcastRes = adapter.createBroadcast(
            accountId = "page_9001",
            request = BroadcastCreateRequest(title = "TGK Live Session"),
        )
        assertThat(broadcastRes).isInstanceOf(TgkResult.Success::class.java)
        val broadcast = (broadcastRes as TgkResult.Success).data
        assertThat(broadcast.broadcastId).isEqualTo("lv_777")
        assertThat(broadcast.boundStream?.ingestionAddress).isEqualTo("rtmps://live-api-s.facebook.com:443/rtmp")
        assertThat(broadcast.boundStream?.useTls).isTrue()
        assertThat(broadcast.boundStream?.encryptedStreamKeyRef).startsWith("ENC:")
        assertThat(broadcast.boundStream.toString()).doesNotContain("FB-777-secret-key")

        // Verify Authorization header was used and token was NEVER placed in query string
        val firstReq = server.takeRequest()
        assertThat(firstReq.path).doesNotContain("access_token")
        assertThat(firstReq.getHeader("Authorization")).isEqualTo("Bearer user_secret_token")
    }

    @Test
    fun `blocks live video creation honestly when publish_video App Review permission is missing`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [
                    {"permission": "pages_show_list", "status": "granted"}
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [{
                    "id": "page_unreviewed",
                    "name": "Pending Review Page",
                    "access_token": "page_tok_2",
                    "tasks": ["CREATE_CONTENT"],
                    "followers_count": 500
                  }]
                }
                """.trimIndent(),
            ),
        )
        val synced = adapter.syncAuthorizedPages("user_tok", expiresAtEpochMs = 20_000_000L)
        assertThat((synced as TgkResult.Success).data[0].authStatus)
            .isEqualTo(AccountAuthStatus.APP_REVIEW_REQUIRED)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":[{"permission":"pages_show_list","status":"granted"}]}""",
            ),
        )

        val blocked = adapter.createBroadcast("page_unreviewed", BroadcastCreateRequest(title = "Blocked"))
        assertThat(blocked).isInstanceOf(TgkResult.Failure::class.java)
        assertThat((blocked as TgkResult.Failure).error.code).isEqualTo("FACEBOOK_APP_REVIEW_REQUIRED")
    }

    @Test
    fun `enforces Page follower eligibility threshold honestly`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [
                    {"permission": "pages_show_list", "status": "granted"},
                    {"permission": "pages_read_engagement", "status": "granted"},
                    {"permission": "publish_video", "status": "granted"}
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [{
                    "id": "page_small",
                    "name": "Small Page",
                    "access_token": "page_tok_small",
                    "tasks": ["CREATE_CONTENT"],
                    "followers_count": 42
                  }]
                }
                """.trimIndent(),
            ),
        )
        adapter.syncAuthorizedPages("user_tok", expiresAtEpochMs = 20_000_000L)

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": [
                    {"permission": "pages_show_list", "status": "granted"},
                    {"permission": "pages_read_engagement", "status": "granted"},
                    {"permission": "publish_video", "status": "granted"}
                  ]
                }
                """.trimIndent(),
            ),
        )

        val report = adapter.checkAccountEligibility("page_small")
        assertThat(report).isInstanceOf(TgkResult.Success::class.java)
        val eligibility = (report as TgkResult.Success).data
        assertThat(eligibility.canGoLive).isFalse()
        assertThat(eligibility.limitations.first()).contains("100-follower")
    }

    @Test
    fun `handles Meta Graph error code 190 revoked token and purges local Keystore entry`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":[{"permission":"pages_show_list","status":"granted"},{"permission":"pages_read_engagement","status":"granted"},{"permission":"publish_video","status":"granted"}]}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":[{"id":"page_rev","name":"Revoked Page","access_token":"revoked_tok","tasks":["CREATE_CONTENT"],"followers_count":300}]}""",
            ),
        )
        adapter.syncAuthorizedPages("user_tok", expiresAtEpochMs = 20_000_000L)

        server.enqueue(
            MockResponse().setResponseCode(400).setBody(
                """{"error":{"message":"Error validating access token: Session has been invalidated.","type":"OAuthException","code":190}}""",
            ),
        )

        val refreshRes = adapter.refreshAuthorization("page_rev")
        assertThat(refreshRes).isInstanceOf(TgkResult.Failure::class.java)
        val err = (refreshRes as TgkResult.Failure).error
        assertThat(err).isInstanceOf(TgkError.Authentication::class.java)
        assertThat(err.code).isEqualTo("FACEBOOK_TOKEN_EXPIRED_OR_REVOKED")
        assertThat((err as TgkError.Authentication).requiresReauth).isTrue()
        assertThat(tokenStore.listAccountIds(com.tgk.studio.domain.multioutput.DestinationPlatform.FACEBOOK_LIVE)).isEmpty()
    }

    @Test
    fun `ends live video session cleanly via Graph API`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":[{"permission":"pages_show_list","status":"granted"},{"permission":"pages_read_engagement","status":"granted"},{"permission":"publish_video","status":"granted"}]}""",
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"data":[{"id":"page_end","name":"End Test Page","access_token":"tok_end","tasks":["CREATE_CONTENT"],"followers_count":500}]}""",
            ),
        )
        adapter.syncAuthorizedPages("user_tok", expiresAtEpochMs = 20_000_000L)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"lv_999"}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"id":"lv_999","status":"VOD","title":"Done","description":""}""",
            ),
        )

        val ended = adapter.endBroadcast("page_end", "lv_999")
        assertThat(ended).isInstanceOf(TgkResult.Success::class.java)
        assertThat((ended as TgkResult.Success).data.lifecycleStatus).isEqualTo(BroadcastLifecycleStatus.COMPLETE)
    }

    private class FakeKeystoreSecretStore : KeystoreSecretStore {
        override fun encrypt(alias: String, plaintext: String): TgkResult<String> =
            TgkResult.Success("ENC:$alias:${plaintext.reversed()}")

        override fun decrypt(alias: String, encodedPayload: String): TgkResult<String> =
            TgkResult.Success(encodedPayload.substringAfterLast(':').reversed())

        override fun deleteKey(alias: String): TgkResult<Unit> = TgkResult.Success(Unit)
    }
}
