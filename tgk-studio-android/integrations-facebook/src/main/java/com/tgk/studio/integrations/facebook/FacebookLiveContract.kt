package com.tgk.studio.integrations.facebook

import com.tgk.studio.core.result.TgkResult

/**
 * Facebook Live Graph API authorization & broadcast contract.
 * Tokens are persisted exclusively in Android Keystore via :core-security.
 */
data class FacebookTargetSummary(
    val targetId: String,
    val displayName: String,
    val keystoreTokenAlias: String,
)

interface FacebookLiveIntegrationContract {
    suspend fun listAuthorizedTargets(): TgkResult<List<FacebookTargetSummary>>
    suspend fun revokeTarget(targetId: String): TgkResult<Unit>
}
