package com.tgk.studio.feature.settings.accounts

import android.content.Intent
import com.tgk.studio.core.result.TgkResult

enum class LoginPlatform(val label: String) {
    YOUTUBE("YouTube"),
    FACEBOOK("Facebook"),
}

data class ConnectedAccountUi(
    val platform: LoginPlatform,
    val accountId: String,
    val name: String,
    val detail: String,
    val statusLabel: String,
    val needsAttention: Boolean,
)

/**
 * What the Settings "Accounts" screen needs from the platform integrations. Implemented in the app
 * module (which owns AppAuth + the YouTube/Facebook adapters) so this feature stays integration-free.
 */
interface AccountLoginGateway {
    /** Null when login can start; otherwise a user-readable reason (e.g. missing client id in this build). */
    fun loginIssue(platform: LoginPlatform): String?

    suspend fun accounts(): List<ConnectedAccountUi>

    suspend fun disconnect(account: ConnectedAccountUi): TgkResult<Unit>

    /** Intent to launch (browser sign-in); the result Intent goes to [handleLoginResult]. */
    fun createLoginIntent(platform: LoginPlatform): TgkResult<Intent>

    /** Client IDs currently typed in by the user (empty when the build-time value is used). */
    fun savedClientIds(): Pair<String, String>

    /** Saves the public YouTube client id and Facebook app id; they apply after an app restart. */
    fun saveClientIds(youTubeClientId: String, facebookAppId: String)

    /** Finishes sign-in; success carries a short message for the user. */
    suspend fun handleLoginResult(platform: LoginPlatform, data: Intent?): TgkResult<String>
}
