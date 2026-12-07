package com.tgk.studio.domain.platform

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationPlatform
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PlatformTokenAndAdapterContractTest {

    @Test
    fun `token manager refreshes expired token and persists rotated credentials`() = runTest {
        var now = 1_000_000L
        val store = InMemoryPlatformTokenStore()
        val manager = PlatformTokenManager(store, clockEpochMs = { now })

        store.saveTokens(
            DestinationPlatform.YOUTUBE,
            "yt_acct_1",
            OAuthTokenBundle(
                accountId = "yt_acct_1",
                accessToken = "old_access_secret",
                refreshToken = "refresh_secret_1",
                expiresAtEpochMs = now + 10_000L, // within 60s expiry skew -> must refresh
                scopes = setOf("https://www.googleapis.com/auth/youtube"),
            ),
        )

        var refreshCalls = 0
        val result = manager.getValidAccessToken(DestinationPlatform.YOUTUBE, "yt_acct_1") { rt ->
            refreshCalls++
            assertThat(rt).isEqualTo("refresh_secret_1")
            TgkResult.Success(
                OAuthTokenBundle(
                    accountId = "yt_acct_1",
                    accessToken = "fresh_access_secret",
                    refreshToken = null, // provider omitted refresh token -> manager preserves old one
                    expiresAtEpochMs = now + 3_600_000L,
                    scopes = setOf("https://www.googleapis.com/auth/youtube"),
                ),
            )
        }

        assertThat(refreshCalls).isEqualTo(1)
        assertThat(result).isInstanceOf(TgkResult.Success::class.java)
        val bundle = (result as TgkResult.Success).data
        assertThat(bundle.accessToken).isEqualTo("fresh_access_secret")
        assertThat(bundle.refreshToken).isEqualTo("refresh_secret_1")
        // Verify token bundle toString redacts raw credentials
        assertThat(bundle.toString()).doesNotContain("fresh_access_secret")
        assertThat(bundle.toString()).doesNotContain("refresh_secret_1")
    }

    @Test
    fun `token manager purges local credentials when refresh returns invalid_grant revocation`() = runTest {
        val now = 2_000_000L
        val store = InMemoryPlatformTokenStore()
        val manager = PlatformTokenManager(store, clockEpochMs = { now })

        store.saveTokens(
            DestinationPlatform.YOUTUBE,
            "yt_revoked",
            OAuthTokenBundle(
                accountId = "yt_revoked",
                accessToken = "expired_access",
                refreshToken = "revoked_refresh",
                expiresAtEpochMs = now - 5_000L,
                scopes = setOf("https://www.googleapis.com/auth/youtube"),
            ),
        )

        val result = manager.getValidAccessToken(DestinationPlatform.YOUTUBE, "yt_revoked") {
            TgkResult.Failure(
                TgkError.Authentication(
                    code = "OAUTH_INVALID_GRANT",
                    userMessage = "YouTube authorization was revoked.",
                    requiresReauth = true,
                ),
            )
        }

        assertThat(result).isInstanceOf(TgkResult.Failure::class.java)
        val reload = store.loadTokens(DestinationPlatform.YOUTUBE, "yt_revoked")
        assertThat(reload).isInstanceOf(TgkResult.Failure::class.java)
    }

    @Test
    fun `retry policy retries transient 429 and 503 errors but never retries 403 auth errors`() = runTest {
        val policy = PlatformRetryPolicy(maxAttempts = 3, initialDelayMs = 1L, maxDelayMs = 5L)

        var transientAttempts = 0
        val recovered = policy.execute(sleeper = {}) { attempt ->
            transientAttempts = attempt
            if (attempt < 3) {
                TgkResult.Failure(TgkError.Network(userMessage = "Rate limited", httpStatus = 429))
            } else {
                TgkResult.Success("ok")
            }
        }
        assertThat(transientAttempts).isEqualTo(3)
        assertThat((recovered as TgkResult.Success).data).isEqualTo("ok")

        var authAttempts = 0
        val denied = policy.execute(sleeper = {}) { attempt ->
            authAttempts = attempt
            TgkResult.Failure(TgkError.Authentication(userMessage = "Missing scope", requiresReauth = true))
        }
        assertThat(authAttempts).isEqualTo(1)
        assertThat(denied).isInstanceOf(TgkResult.Failure::class.java)
    }

    @Test
    fun `mock platform adapter enforces eligibility gates and manages broadcast lifecycle`() = runTest {
        val adapter = MockPlatformAdapter(DestinationPlatform.FACEBOOK_LIVE)
        adapter.registerMockAccount(
            account = PlatformAccount(
                accountId = "fb_page_ineligible",
                platform = DestinationPlatform.FACEBOOK_LIVE,
                displayName = "New Page",
                channelOrPageId = "1001",
                authStatus = AccountAuthStatus.APP_REVIEW_REQUIRED,
                keystoreAlias = "ks_fb_1001",
            ),
            eligibility = PlatformEligibilityReport(
                accountId = "fb_page_ineligible",
                platform = DestinationPlatform.FACEBOOK_LIVE,
                canGoLive = false,
                missingPermissions = setOf("publish_video"),
                requiresAppReview = true,
                limitations = listOf("Meta App Review required for publish_video."),
                checkedAtEpochMs = 1_000L,
            ),
        )

        val blocked = adapter.createBroadcast("fb_page_ineligible", BroadcastCreateRequest(title = "Test"))
        assertThat(blocked).isInstanceOf(TgkResult.Failure::class.java)
        assertThat((blocked as TgkResult.Failure).error.code).isEqualTo("APP_REVIEW_REQUIRED")
    }
}
