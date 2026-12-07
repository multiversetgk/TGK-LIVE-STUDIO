package com.tgk.studio.integrations.youtube

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.platform.BroadcastCreateRequest
import com.tgk.studio.domain.platform.BroadcastLifecycleStatus
import com.tgk.studio.domain.platform.BroadcastMetadataUpdate
import com.tgk.studio.domain.platform.BroadcastPrivacy
import com.tgk.studio.domain.platform.InMemoryPlatformTokenStore
import com.tgk.studio.domain.platform.OAuthTokenBundle
import com.tgk.studio.domain.platform.PlatformRetryPolicy
import com.tgk.studio.domain.platform.StreamIngestHealth
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class YouTubePlatformAdapterMockWebServerTest {

    private lateinit var server: MockWebServer
    private lateinit var tokenStore: InMemoryPlatformTokenStore
    private lateinit var fakeKeystore: FakeKeystoreSecretStore
    private lateinit var adapter: YouTubePlatformAdapter

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()

        val client = OkHttpClient()
        tokenStore = InMemoryPlatformTokenStore()
        fakeKeystore = FakeKeystoreSecretStore()

        val oauthManager = YouTubeOAuthManager(
            httpClient = client,
            config = YouTubeOAuthConfig(
                clientId = "test-android-client-id.apps.googleusercontent.com",
                redirectUri = "com.tgk.studio:/oauth2redirect/youtube",
                authorizationEndpoint = server.url("/o/oauth2/v2/auth").toString(),
                tokenEndpoint = server.url("/token").toString(),
                revocationEndpoint = server.url("/revoke").toString(),
            ),
            clockEpochMs = { 10_000_000L },
        )
        val apiClient = YouTubeDataApiClient(
            httpClient = client,
            baseUrl = server.url("/youtube/v3/").toString(),
        )
        adapter = YouTubePlatformAdapter(
            oauthClient = oauthManager,
            apiClient = apiClient,
            tokenStore = tokenStore,
            secretStore = fakeKeystore,
            retryPolicy = PlatformRetryPolicy(maxAttempts = 3, initialDelayMs = 1L, maxDelayMs = 5L),
            clockEpochMs = { 10_000_000L },
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `creates broadcast, creates stream, binds stream, encrypts stream key, and polls status`() = runTest {
        seedAccount("yt_ch_primary", "access_primary_1")

        // 1. POST liveBroadcasts
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "bc_101",
                  "snippet": {"title": "TGK Championship", "description": "Finals", "liveChatId": "chat_99"},
                  "status": {"privacyStatus": "unlisted", "lifeCycleStatus": "created"},
                  "contentDetails": {}
                }
                """.trimIndent(),
            ),
        )
        // 2. POST liveStreams
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "st_202",
                  "cdn": {
                    "ingestionInfo": {
                      "rtmpsIngestionAddress": "rtmps://a.rtmps.youtube.com/live2",
                      "streamName": "super-secret-yt-key-9999"
                    }
                  },
                  "status": {"streamStatus": "ready", "healthStatus": {"status": "good"}}
                }
                """.trimIndent(),
            ),
        )
        // 3. POST liveBroadcasts/bind
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "bc_101",
                  "snippet": {"title": "TGK Championship", "description": "Finals", "liveChatId": "chat_99"},
                  "status": {"privacyStatus": "unlisted", "lifeCycleStatus": "ready"},
                  "contentDetails": {"boundStreamId": "st_202"}
                }
                """.trimIndent(),
            ),
        )

        val result = adapter.createBroadcast(
            accountId = "yt_ch_primary",
            request = BroadcastCreateRequest(
                title = "TGK Championship",
                description = "Finals",
                privacy = BroadcastPrivacy.UNLISTED,
            ),
        )

        assertThat(result).isInstanceOf(TgkResult.Success::class.java)
        val broadcast = (result as TgkResult.Success).data
        assertThat(broadcast.broadcastId).isEqualTo("bc_101")
        assertThat(broadcast.lifecycleStatus).isEqualTo(BroadcastLifecycleStatus.READY)
        assertThat(broadcast.boundStream?.streamId).isEqualTo("st_202")
        assertThat(broadcast.boundStream?.useTls).isTrue()
        // Raw YouTube stream key must be encrypted in Keystore and never appear in model toString
        assertThat(broadcast.boundStream?.encryptedStreamKeyRef).startsWith("ENC:")
        assertThat(broadcast.boundStream.toString()).doesNotContain("super-secret-yt-key-9999")

        // Verify metadata update & status read
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "items": [{
                    "id": "bc_101",
                    "snippet": {"title": "TGK Championship", "description": "Finals"},
                    "status": {"privacyStatus": "unlisted", "lifeCycleStatus": "live"},
                    "contentDetails": {"boundStreamId": "st_202"},
                    "statistics": {"concurrentViewers": "412"}
                  }]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "items": [{
                    "id": "st_202",
                    "cdn": {"ingestionInfo": {"rtmpsIngestionAddress": "rtmps://a.rtmps.youtube.com/live2", "streamName": "super-secret-yt-key-9999"}},
                    "status": {"streamStatus": "active", "healthStatus": {"status": "good"}}
                  }]
                }
                """.trimIndent(),
            ),
        )

        val status = adapter.getBroadcastStatus("yt_ch_primary", "bc_101")
        assertThat(status).isInstanceOf(TgkResult.Success::class.java)
        val snap = (status as TgkResult.Success).data
        assertThat(snap.lifecycleStatus).isEqualTo(BroadcastLifecycleStatus.LIVE)
        assertThat(snap.streamHealth).isEqualTo(StreamIngestHealth.ACTIVE)
        assertThat(snap.concurrentViewers).isEqualTo(412L)
    }

    @Test
    fun `recovers automatically from 401 unauthorized by refreshing OAuth token and replaying request`() = runTest {
        seedAccount("yt_ch_second", "stale_access_token")

        // Initial GET returns 401
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"code":401,"message":"Invalid Credentials"}}"""))
        // POST /token returns refreshed access token
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"access_token":"fresh_token_2","expires_in":3600,"token_type":"Bearer","scope":"https://www.googleapis.com/auth/youtube"}""",
            ),
        )
        // Replay GET liveBroadcasts succeeds
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "items": [{
                    "id": "bc_55",
                    "snippet": {"title": "Old", "description": "Desc"},
                    "status": {"privacyStatus": "private", "lifeCycleStatus": "ready"},
                    "contentDetails": {}
                  }]
                }
                """.trimIndent(),
            ),
        )
        // PUT liveBroadcasts updates metadata
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "bc_55",
                  "snippet": {"title": "Updated Title", "description": "Desc"},
                  "status": {"privacyStatus": "public", "lifeCycleStatus": "ready"},
                  "contentDetails": {}
                }
                """.trimIndent(),
            ),
        )

        val updated = adapter.updateBroadcastMetadata(
            accountId = "yt_ch_second",
            broadcastId = "bc_55",
            update = BroadcastMetadataUpdate(title = "Updated Title", privacy = BroadcastPrivacy.PUBLIC),
        )
        assertThat(updated).isInstanceOf(TgkResult.Success::class.java)
        assertThat((updated as TgkResult.Success).data.title).isEqualTo("Updated Title")
    }

    @Test
    fun `maps liveStreamingNotEnabled honestly without inventing success`() = runTest {
        seedAccount("yt_unverified", "valid_token")

        server.enqueue(
            MockResponse().setResponseCode(403).setBody(
                """
                {
                  "error": {
                    "code": 403,
                    "message": "The user is not enabled for live streaming.",
                    "errors": [{"reason": "liveStreamingNotEnabled", "message": "Not enabled"}]
                  }
                }
                """.trimIndent(),
            ),
        )

        val res = adapter.createBroadcast("yt_unverified", BroadcastCreateRequest(title = "Blocked"))
        assertThat(res).isInstanceOf(TgkResult.Failure::class.java)
        val err = (res as TgkResult.Failure).error
        assertThat(err).isInstanceOf(TgkError.Authentication::class.java)
        assertThat(err.code).isEqualTo("YOUTUBE_LIVE_NOT_ENABLED")
    }

    @Test
    fun `retries transient 429 rate limit responses before succeeding`() = runTest {
        seedAccount("yt_retry", "valid_token")

        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"code":429,"message":"Rate limited"}}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "bc_retry",
                  "snippet": {"title": "Live", "description": ""},
                  "status": {"privacyStatus": "public", "lifeCycleStatus": "live"},
                  "contentDetails": {}
                }
                """.trimIndent(),
            ),
        )

        val res = adapter.transitionBroadcast("yt_retry", "bc_retry", BroadcastLifecycleStatus.LIVE)
        assertThat(res).isInstanceOf(TgkResult.Success::class.java)
        assertThat((res as TgkResult.Success).data.lifecycleStatus).isEqualTo(BroadcastLifecycleStatus.LIVE)
    }

    private suspend fun seedAccount(accountId: String, accessToken: String) {
        tokenStore.saveTokens(
            DestinationPlatform.YOUTUBE,
            accountId,
            OAuthTokenBundle(
                accountId = accountId,
                accessToken = accessToken,
                refreshToken = "rt_$accountId",
                expiresAtEpochMs = 15_000_000L,
                scopes = YouTubeOAuthManager.REQUIRED_SCOPES,
            ),
        )
    }

    private class FakeKeystoreSecretStore : KeystoreSecretStore {
        override fun encrypt(alias: String, plaintext: String): TgkResult<String> =
            TgkResult.Success("ENC:$alias:${plaintext.reversed()}")

        override fun decrypt(alias: String, encodedPayload: String): TgkResult<String> =
            TgkResult.Success(encodedPayload.substringAfterLast(':').reversed())

        override fun deleteKey(alias: String): TgkResult<Unit> = TgkResult.Success(Unit)
    }
}
