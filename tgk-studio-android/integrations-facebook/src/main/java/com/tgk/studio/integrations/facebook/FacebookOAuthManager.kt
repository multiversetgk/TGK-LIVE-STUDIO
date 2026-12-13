package com.tgk.studio.integrations.facebook

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import com.tgk.studio.core.logging.StreamKeyRedactor
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Meta "OIDC code flow with PKCE for manually built login flows": a public (secret-less) client can
 * exchange the code with `code_verifier` only, so NO app secret is ever compiled into the APK.
 */
data class FacebookOAuthConfig(
    val appId: String,
    val redirectUri: String,
    val graphVersion: String = "v21.0",
) {
    val authorizationEndpoint: String get() = "https://www.facebook.com/$graphVersion/dialog/oauth"
    val tokenEndpoint: String get() = "https://graph.facebook.com/$graphVersion/oauth/access_token"
}

/** Short-lived Meta user token; page tokens are derived from it by [FacebookPlatformAdapter.syncAuthorizedPages]. */
data class FacebookUserToken(
    val accessToken: String,
    val expiresAtEpochMs: Long,
) {
    override fun toString(): String = "FacebookUserToken(accessToken=[REDACTED], expiresAtEpochMs=$expiresAtEpochMs)"
}

@Singleton
class FacebookOAuthManager @Inject constructor(
    private val httpClient: OkHttpClient,
    config: FacebookOAuthConfig,
) {
    // An App ID typed in Settings applies immediately, without restarting the app.
    private val baseConfig: FacebookOAuthConfig = config

    @Volatile
    private var config: FacebookOAuthConfig = config

    /** Uses [appId] from now on; blank falls back to the build-time value. */
    fun overrideAppId(appId: String?) {
        config = if (appId.isNullOrBlank()) baseConfig else baseConfig.copy(appId = appId.trim().removePrefix("id"))
    }

    val currentAppId: String get() = config.appId

    fun buildPkceAuthorizationRequest(): TgkResult<AuthorizationRequest> {
        if (config.appId.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_OAUTH_NOT_CONFIGURED",
                    userMessage = "Facebook App ID is not configured in this build (set FACEBOOK_APP_ID).",
                    field = "appId",
                ),
            )
        }
        val serviceConfig = AuthorizationServiceConfiguration(
            Uri.parse(config.authorizationEndpoint),
            Uri.parse(config.tokenEndpoint),
        )
        val scopes = listOf("openid") + MetaGraphApiClient.REQUIRED_PAGE_PERMISSIONS.sorted()
        val request = AuthorizationRequest.Builder(
            serviceConfig,
            config.appId,
            ResponseTypeValues.CODE,
            Uri.parse(config.redirectUri),
        )
            .setScopes(scopes)
            .setNonce(UUID.randomUUID().toString().replace("-", ""))
            .build()
        return TgkResult.Success(request)
    }

    suspend fun exchangeCode(
        authorizationCode: String,
        codeVerifier: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): TgkResult<FacebookUserToken> = withContext(Dispatchers.IO) {
        if (authorizationCode.isBlank() || codeVerifier.isBlank()) {
            return@withContext TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_PKCE_PARAMS_MISSING",
                    userMessage = "Authorization code and PKCE code verifier are required.",
                    field = "authorizationCode",
                ),
            )
        }
        val url = config.tokenEndpoint.toHttpUrl().newBuilder()
            .addQueryParameter("client_id", config.appId)
            .addQueryParameter("redirect_uri", config.redirectUri)
            .addQueryParameter("code", authorizationCode)
            .addQueryParameter("code_verifier", codeVerifier)
            .build()
        try {
            httpClient.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (!response.isSuccessful) {
                    val message = StreamKeyRedactor.redact(
                        json?.optJSONObject("error")?.optString("message").orEmpty(),
                    )
                    return@withContext TgkResult.Failure(
                        TgkError.Authentication(
                            code = "FACEBOOK_TOKEN_HTTP_${response.code}",
                            userMessage = message.ifBlank { "Facebook login failed (HTTP ${response.code})." },
                            requiresReauth = true,
                        ),
                    )
                }
                val token = json?.optString("access_token").orEmpty()
                if (token.isBlank()) {
                    return@withContext TgkResult.Failure(
                        TgkError.Authentication(
                            code = "FACEBOOK_EMPTY_ACCESS_TOKEN",
                            userMessage = "Facebook did not return an access token.",
                            requiresReauth = true,
                        ),
                    )
                }
                // Meta omits expires_in for some token types; assume the conservative short-lived 1h.
                val expiresInSec = json?.optLong("expires_in", 3_600L)?.takeIf { it > 0 } ?: 3_600L
                TgkResult.Success(FacebookUserToken(token, nowEpochMs + expiresInSec * 1_000L))
            }
        } catch (io: IOException) {
            TgkResult.Failure(
                TgkError.Network(
                    code = "FACEBOOK_OAUTH_NETWORK_ERROR",
                    userMessage = "Unable to reach Facebook: ${StreamKeyRedactor.redact(io.message.orEmpty())}",
                ),
            )
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object FacebookOAuthProvisionModule {
    @Provides
    @Singleton
    @Suppress("DEPRECATION")
    fun provideFacebookOAuthConfig(@ApplicationContext context: Context): FacebookOAuthConfig = FacebookOAuthConfig(
        // Public app id injected into the manifest at build time (FACEBOOK_APP_ID). Blank => not configured.
        appId = runCatching {
            // An ID typed into Settings > Connected Accounts wins over the build-time value.
            context.getSharedPreferences("tgk_oauth_ids", Context.MODE_PRIVATE)
                .getString("facebook_app_id", null)?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull() ?: runCatching {
            context.packageManager
                .getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
                .metaData?.get("com.tgk.studio.FACEBOOK_APP_ID")?.toString()
        }.getOrNull().orEmpty().trim().removePrefix("id"),
        redirectUri = "com.tgk.studio:/oauth2redirect/facebook",
    )
}
