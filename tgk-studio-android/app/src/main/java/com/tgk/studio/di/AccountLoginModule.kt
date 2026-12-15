package com.tgk.studio.di

import com.tgk.studio.core.i18n.TgkI18n
import android.content.Context
import android.content.Intent
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.platform.AccountAuthStatus
import com.tgk.studio.domain.platform.PlatformAccount
import com.tgk.studio.domain.platform.PlatformTokenStore
import com.tgk.studio.feature.settings.accounts.AccountLoginGateway
import com.tgk.studio.feature.settings.accounts.ConnectedAccountUi
import com.tgk.studio.feature.settings.accounts.LoginPlatform
import com.tgk.studio.integrations.facebook.FacebookOAuthConfig
import com.tgk.studio.integrations.facebook.FacebookOAuthManager
import com.tgk.studio.integrations.facebook.FacebookPlatformAdapter
import com.tgk.studio.integrations.youtube.YouTubeOAuthConfig
import com.tgk.studio.integrations.youtube.YouTubeOAuthManager
import com.tgk.studio.integrations.youtube.YouTubePlatformAdapter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Bridges the Settings "Accounts" screen to AppAuth + the YouTube / Facebook platform adapters. */
@Singleton
class AppAccountLoginGateway @Inject constructor(
    @ApplicationContext private val context: Context,
    private val youTubeConfig: YouTubeOAuthConfig,
    private val facebookConfig: FacebookOAuthConfig,
    private val youTubeOAuth: YouTubeOAuthManager,
    private val facebookOAuth: FacebookOAuthManager,
    private val youTube: YouTubePlatformAdapter,
    private val facebook: FacebookPlatformAdapter,
    private val tokenStore: PlatformTokenStore,
) : AccountLoginGateway {

    private var authService: AuthorizationService? = null

    override fun loginIssue(platform: LoginPlatform): String? = when (platform) {
        LoginPlatform.YOUTUBE ->
            if (youTubeOAuth.currentClientId.isBlank()) TgkI18n.t("Google Client ID is not set yet. Paste it in 'Login setup' below.", "Google Client ID abhi set nahi hai. Neeche 'Login setup' me paste karo.") else null
        LoginPlatform.FACEBOOK ->
            if (facebookOAuth.currentAppId.isBlank()) TgkI18n.t("Facebook App ID is not set yet. Paste it in 'Login setup' below.", "Facebook App ID abhi set nahi hai. Neeche 'Login setup' me paste karo.") else null
    }

    override suspend fun accounts(): List<ConnectedAccountUi> {
        val yt = (youTube.listAuthorizedAccounts() as? TgkResult.Success)?.data.orEmpty()
        val fb = (facebook.listAuthorizedAccounts() as? TgkResult.Success)?.data.orEmpty()
        return yt.map { it.toUi(LoginPlatform.YOUTUBE) } + fb.map { it.toUi(LoginPlatform.FACEBOOK) }
    }

    override suspend fun disconnect(account: ConnectedAccountUi): TgkResult<Unit> {
        val result = when (account.platform) {
            LoginPlatform.YOUTUBE -> youTube.revokeAccount(account.accountId)
            LoginPlatform.FACEBOOK -> facebook.revokeAccount(account.accountId)
        }
        if (result is TgkResult.Failure) {
            // The remote revoke can fail offline; the local credentials must still go away.
            tokenStore.deleteTokens(account.platform.destination(), account.accountId)
        }
        return TgkResult.Success(Unit)
    }

    override fun createLoginIntent(platform: LoginPlatform): TgkResult<Intent> {
        val request: AuthorizationRequest = when (platform) {
            LoginPlatform.YOUTUBE -> when (val r = youTubeOAuth.buildPkceAuthorizationRequest()) {
                is TgkResult.Failure -> return r
                is TgkResult.Success -> r.data
            }
            LoginPlatform.FACEBOOK -> when (val r = facebookOAuth.buildPkceAuthorizationRequest()) {
                is TgkResult.Failure -> return r
                is TgkResult.Success -> r.data
            }
        }
        return runCatching {
            authService?.dispose()
            val service = AuthorizationService(context)
            authService = service
            TgkResult.Success(service.getAuthorizationRequestIntent(request))
        }.getOrElse {
            TgkResult.Failure(TgkError.Unexpected(userMessage = TgkI18n.t("Could not start the browser login. Is Chrome installed and enabled?", "Browser login start nahi ho paaya. Chrome install/enabled hai?")))
        }
    }

    private val idPrefs get() = context.getSharedPreferences("tgk_oauth_ids", Context.MODE_PRIVATE)

    override fun savedClientIds(): Pair<String, String> =
        idPrefs.getString("youtube_client_id", "").orEmpty() to idPrefs.getString("facebook_app_id", "").orEmpty()

    override fun saveClientIds(youTubeClientId: String, facebookAppId: String) {
        idPrefs.edit()
            .putString("youtube_client_id", youTubeClientId.trim())
            .putString("facebook_app_id", facebookAppId.trim())
            .apply()
        // Applies right away: no app restart needed.
        youTubeOAuth.overrideClientId(youTubeClientId)
        facebookOAuth.overrideAppId(facebookAppId)
    }

    override suspend fun handleLoginResult(platform: LoginPlatform, data: Intent?): TgkResult<String> {
        authService?.dispose()
        authService = null
        if (data == null) return failure("LOGIN_CANCELLED", TgkI18n.t("Login was cancelled.", "Login cancel ho gaya."))
        val response = AuthorizationResponse.fromIntent(data)
        val error = AuthorizationException.fromIntent(data)
        if (response == null) {
            val reason = error?.errorDescription ?: error?.error ?: TgkI18n.t("login was cancelled", "login cancel ho gaya")
            return failure("LOGIN_FAILED", TgkI18n.t("Login did not complete: $reason", "Login complete nahi hua: $reason"))
        }
        val code = response.authorizationCode
        val verifier = response.request.codeVerifier
        if (code.isNullOrBlank() || verifier.isNullOrBlank()) {
            return failure("LOGIN_NO_CODE", TgkI18n.t("The login did not return an authorization code.", "Login se authorization code nahi mila."))
        }
        return when (platform) {
            LoginPlatform.YOUTUBE -> completeYouTube(code, verifier)
            LoginPlatform.FACEBOOK -> completeFacebook(code, verifier)
        }
    }

    private suspend fun completeYouTube(code: String, verifier: String): TgkResult<String> {
        val newId = "yt_" + UUID.randomUUID().toString().take(8)
        val account = when (val r = youTube.completeOAuthAuthorization(newId, code, verifier)) {
            is TgkResult.Failure -> return r
            is TgkResult.Success -> r.data
        }
        // Logging into the same channel again must not leave a stale duplicate behind.
        val all = (youTube.listAuthorizedAccounts() as? TgkResult.Success)?.data.orEmpty()
        all.filter { it.channelOrPageId == account.channelOrPageId && it.accountId != account.accountId }
            .forEach { tokenStore.deleteTokens(DestinationPlatform.YOUTUBE, it.accountId) }
        return TgkResult.Success(TgkI18n.t("YouTube channel \"${account.displayName}\" connected.", "YouTube channel \"${account.displayName}\" connect ho gaya."))
    }

    private suspend fun completeFacebook(code: String, verifier: String): TgkResult<String> {
        val token = when (val r = facebookOAuth.exchangeCode(code, verifier)) {
            is TgkResult.Failure -> return r
            is TgkResult.Success -> r.data
        }
        val pages = when (val r = facebook.syncAuthorizedPages(token.accessToken, token.expiresAtEpochMs)) {
            is TgkResult.Failure -> return r
            is TgkResult.Success -> r.data
        }
        if (pages.isEmpty()) {
            return failure(
                "FACEBOOK_NO_PAGES",
                TgkI18n.t("No Facebook Page found. Select a Page during login (you must be an admin of that Page).", "Koi Facebook Page nahi mili. Login me Page select karo (aap us Page ke admin hone chahiye)."),
            )
        }
        return TgkResult.Success("${pages.size} Facebook Page connect ho gaye.")
    }

    private fun failure(code: String, message: String): TgkResult.Failure =
        TgkResult.Failure(TgkError.Validation(code = code, userMessage = message, field = "login"))

    private fun LoginPlatform.destination(): DestinationPlatform = when (this) {
        LoginPlatform.YOUTUBE -> DestinationPlatform.YOUTUBE
        LoginPlatform.FACEBOOK -> DestinationPlatform.FACEBOOK_LIVE
    }

    private fun PlatformAccount.toUi(platform: LoginPlatform): ConnectedAccountUi {
        val status = when (authStatus) {
            AccountAuthStatus.AUTHORIZED -> "Connected"
            AccountAuthStatus.TOKEN_EXPIRING -> TgkI18n.t("Token will expire soon", "Token jaldi expire hoga")
            AccountAuthStatus.TOKEN_EXPIRED -> TgkI18n.t("Token expired, please log in again", "Token expire, dobara login karo")
            AccountAuthStatus.REVOKED -> TgkI18n.t("Access was removed, please log in again", "Access hata diya gaya, dobara login karo")
            AccountAuthStatus.INSUFFICIENT_PERMISSIONS -> TgkI18n.t("Some permissions are missing", "Permissions kam hain")
            AccountAuthStatus.APP_REVIEW_REQUIRED -> "Meta App Review pending"
        }
        return ConnectedAccountUi(
            platform = platform,
            accountId = accountId,
            name = displayName,
            detail = handleOrUrl.orEmpty(),
            statusLabel = status,
            needsAttention = authStatus != AccountAuthStatus.AUTHORIZED,
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
object AccountLoginModule {
    @Provides
    @Singleton
    fun provideAccountLoginGateway(impl: AppAccountLoginGateway): AccountLoginGateway = impl
}
