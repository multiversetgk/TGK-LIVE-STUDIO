package com.tgk.studio.core.security

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkResult
import org.junit.Test

class SecurityValidationAndLoggingTest {

    @Test
    fun `validateRtmpIngestUrl blocks private LAN, loopback, metadata SSRF and enforces RTMPS when required`() {
        val ssrfLoopback = InputAndApiRequestValidator.validateRtmpIngestUrl("rtmp://127.0.0.1/live")
        assertThat(ssrfLoopback).isInstanceOf(TgkResult.Failure::class.java)

        val ssrfMetadata = InputAndApiRequestValidator.validateRtmpIngestUrl("rtmp://169.254.169.254/latest/meta-data")
        assertThat(ssrfMetadata).isInstanceOf(TgkResult.Failure::class.java)

        val ssrfPrivateLan = InputAndApiRequestValidator.validateRtmpIngestUrl("rtmp://192.168.1.10/live")
        assertThat(ssrfPrivateLan).isInstanceOf(TgkResult.Failure::class.java)

        val fbInsecure = InputAndApiRequestValidator.validateRtmpIngestUrl(
            rawUrl = "rtmp://live-api-s.facebook.com:443/rtmp/",
            requireTls = true,
        )
        assertThat(fbInsecure).isInstanceOf(TgkResult.Failure::class.java)

        val fbSecure = InputAndApiRequestValidator.validateRtmpIngestUrl(
            rawUrl = "rtmps://live-api-s.facebook.com:443/rtmp/",
            requireTls = true,
        )
        assertThat(fbSecure).isInstanceOf(TgkResult.Success::class.java)
    }

    @Test
    fun `validateHttpsApiUrl blocks cleartext HTTP and untrusted hosts`() {
        val cleartext = InputAndApiRequestValidator.validateHttpsApiUrl(
            rawUrl = "http://www.googleapis.com/youtube/v3/liveBroadcasts",
            allowedHosts = setOf("googleapis.com"),
        )
        assertThat(cleartext).isInstanceOf(TgkResult.Failure::class.java)

        val untrusted = InputAndApiRequestValidator.validateHttpsApiUrl(
            rawUrl = "https://evil.example.com/steal",
            allowedHosts = setOf("googleapis.com", "graph.facebook.com"),
        )
        assertThat(untrusted).isInstanceOf(TgkResult.Failure::class.java)

        val allowed = InputAndApiRequestValidator.validateHttpsApiUrl(
            rawUrl = "https://www.googleapis.com/youtube/v3/liveBroadcasts",
            allowedHosts = setOf("googleapis.com"),
        )
        assertThat(allowed).isInstanceOf(TgkResult.Success::class.java)
    }

    @Test
    fun `validateOAuthRedirectUri permits only registered TGK PKCE scheme`() {
        val valid = InputAndApiRequestValidator.validateOAuthRedirectUri("com.tgk.studio.oauth:/callback")
        assertThat(valid).isInstanceOf(TgkResult.Success::class.java)

        val hijacked = InputAndApiRequestValidator.validateOAuthRedirectUri("https://attacker.invalid/callback")
        assertThat(hijacked).isInstanceOf(TgkResult.Failure::class.java)
    }

    @Test
    fun `SecureStructuredLogger scrubs RTMP keys, Bearer tokens, and JSON purchase secrets`() {
        val captured = mutableListOf<String>()
        val logger = SecureStructuredLogger { _, _, safeMessage -> captured += safeMessage }

        logger.error(
            tag = "StreamTransport",
            message = "Failed push rtmps://a.rtmp.youtube.com/live2/yt-live-key-999 Authorization: Bearer eyJsecretToken123 {\"refresh_token\":\"rt_secret_777\",\"purchaseToken\":\"gp_tok_555\"}",
        )

        val logged = captured.single()
        assertThat(logged).doesNotContain("yt-live-key-999")
        assertThat(logged).doesNotContain("eyJsecretToken123")
        assertThat(logged).doesNotContain("rt_secret_777")
        assertThat(logged).doesNotContain("gp_tok_555")
        assertThat(logged).contains("[REDACTED")
    }

    @Test
    fun `EntitlementTrustPolicy rejects client-only or expired verdicts`() {
        val now = 1_750_000_000_000L

        val clientOnly = BackendEntitlementVerdict(
            entitled = true,
            planTier = "PRO",
            verifiedByBackend = false,
            expiresAtEpochMs = now + 60_000L,
            serverSignaturePresent = true,
        )
        assertThat(EntitlementTrustPolicy.isVerdictTrustworthy(clientOnly, now)).isFalse()

        val unsigned = clientOnly.copy(verifiedByBackend = true, serverSignaturePresent = false)
        assertThat(EntitlementTrustPolicy.isVerdictTrustworthy(unsigned, now)).isFalse()

        val expired = clientOnly.copy(verifiedByBackend = true, expiresAtEpochMs = now - 1L)
        assertThat(EntitlementTrustPolicy.isVerdictTrustworthy(expired, now)).isFalse()

        val validServerVerdict = BackendEntitlementVerdict(
            entitled = true,
            planTier = "PRO",
            verifiedByBackend = true,
            expiresAtEpochMs = now + 86_400_000L,
            serverSignaturePresent = true,
        )
        assertThat(EntitlementTrustPolicy.isVerdictTrustworthy(validServerVerdict, now)).isTrue()

        val req = PurchaseVerificationRequest("u1", "tgk_pro_monthly", "super-secret-purchase-token")
        assertThat(req.toString()).doesNotContain("super-secret-purchase-token")
    }
}
