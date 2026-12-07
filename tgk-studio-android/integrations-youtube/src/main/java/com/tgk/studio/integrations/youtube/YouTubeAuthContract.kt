package com.tgk.studio.integrations.youtube

import com.tgk.studio.core.result.TgkResult

/**
 * Multi-account YouTube Live OAuth 2.0 PKCE authorization contract.
 * Uses AppAuth installed-app PKCE flow with zero client secrets compiled into the APK.
 */
data class YouTubeAccountSummary(
    val accountId: String,
    val channelTitle: String,
    val keystoreTokenAlias: String,
)

interface YouTubeIntegrationContract {
    suspend fun listAuthorizedAccountsLegacy(): TgkResult<List<YouTubeAccountSummary>>
    suspend fun revokeAccount(accountId: String): TgkResult<Unit>
}
