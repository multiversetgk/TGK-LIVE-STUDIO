package com.tgk.studio.integrations.youtube

import android.net.Uri
import com.tgk.studio.core.logging.StreamKeyRedactor
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.platform.OAuthTokenBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Official Google / YouTube OAuth 2.0 PKCE (RFC 7636) configuration.
 * Installed Android OAuth clients authenticate via PKCE and Android package/SHA-1 identity:
 * NO client secret is ever embedded in the APK.
 */
data class YouTubeOAuthConfig(
    val clientId: String,
    val redirectUri: String,
    val authorizationEndpoint: String = "https://accounts.google.com/o/oauth2/v2/auth",
    val tokenEndpoint: String = "https://oauth2.googleapis.com/token",
    val revocationEndpoint: String = "https://oauth2.googleapis.com/revoke",
)

interface YouTubeOAuthClient {
    fun buildPkceAuthorizationRequest(loginHintEmail: String? = null): TgkResult<AuthorizationRequest>

    suspend fun exchangeAuthorizationCode(
        accountId: String,
        authorizationCode: String,
        codeVerifier: String,
    ): TgkResult<OAuthTokenBundle>

    suspend fun refreshAccessToken(
        accountId: String,
        refreshToken: String,
    ): TgkResult<OAuthTokenBundle>

    suspend fun revokeToken(token: String): TgkResult<Unit>
}

@Singleton
class YouTubeOAuthManager(
    private val httpClient: OkHttpClient,
    config: YouTubeOAuthConfig,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) : YouTubeOAuthClient {

    // A Client ID typed in Settings applies immediately, without restarting the app.
    private val baseConfig: YouTubeOAuthConfig = config

    @Volatile
    private var config: YouTubeOAuthConfig = config

    /** Uses [clientId] from now on; blank falls back to the build-time value. */
    fun overrideClientId(clientId: String?) {
        config = if (clientId.isNullOrBlank()) baseConfig else baseConfig.copy(clientId = clientId.trim())
    }

    val currentClientId: String get() = config.clientId

    @Inject
    constructor(
        httpClient: OkHttpClient,
        config: YouTubeOAuthConfig,
    ) : this(httpClient, config, { System.currentTimeMillis() })

    override fun buildPkceAuthorizationRequest(loginHintEmail: String?): TgkResult<AuthorizationRequest> {
        if (config.clientId.isBlank() || config.redirectUri.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_OAUTH_NOT_CONFIGURED",
                    userMessage = "Configure your Google Cloud Android OAuth Client ID and redirect URI before connecting YouTube.",
                    field = "clientId",
                ),
            )
        }
        val serviceConfig = AuthorizationServiceConfiguration(
            Uri.parse(config.authorizationEndpoint),
            Uri.parse(config.tokenEndpoint),
        )
        // "prompt" is a reserved AppAuth parameter (setPrompt below); putting it in additionalParameters crashes.
        val params = mapOf("access_type" to "offline")
        val builder = AuthorizationRequest.Builder(
            serviceConfig,
            config.clientId,
            ResponseTypeValues.CODE,
            Uri.parse(config.redirectUri),
        )
            .setScopes(REQUIRED_SCOPES)
            .setAdditionalParameters(params)
            // Force account picker so users can authorize multiple independent YouTube channels.
            .setPrompt("select_account consent")

        if (!loginHintEmail.isNullOrBlank()) {
            builder.setLoginHint(loginHintEmail.trim())
        }
        return TgkResult.Success(builder.build())
    }

    override suspend fun exchangeAuthorizationCode(
        accountId: String,
        authorizationCode: String,
        codeVerifier: String,
    ): TgkResult<OAuthTokenBundle> {
        if (authorizationCode.isBlank() || codeVerifier.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_PKCE_PARAMS_MISSING",
                    userMessage = "Authorization code and PKCE code verifier are required.",
                    field = "authorizationCode",
                ),
            )
        }
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("client_id", config.clientId)
            .add("code", authorizationCode)
            .add("code_verifier", codeVerifier)
            .add("redirect_uri", config.redirectUri)
            .build()
        return executeTokenRequest(accountId, form)
    }

    override suspend fun refreshAccessToken(
        accountId: String,
        refreshToken: String,
    ): TgkResult<OAuthTokenBundle> {
        if (refreshToken.isBlank()) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "YOUTUBE_REFRESH_TOKEN_MISSING",
                    userMessage = "Refresh token unavailable for YouTube account. Sign in again.",
                    requiresReauth = true,
                ),
            )
        }
        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("client_id", config.clientId)
            .add("refresh_token", refreshToken)
            .build()
        return executeTokenRequest(accountId, form)
    }

    override suspend fun revokeToken(token: String): TgkResult<Unit> = withContext(Dispatchers.IO) {
        if (token.isBlank()) return@withContext TgkResult.Success(Unit)
        val form = FormBody.Builder().add("token", token).build()
        val request = Request.Builder()
            .url(config.revocationEndpoint)
            .post(form)
            .build()
        try {
            httpClient.newCall(request).execute().use { response ->
                when (response.code) {
                    in 200..299, 400 -> TgkResult.Success(Unit) // 400 invalid_token means already revoked
                    else -> TgkResult.Failure(
                        TgkError.Network(
                            code = "YOUTUBE_REVOKE_FAILED",
                            userMessage = "Google OAuth revocation endpoint returned HTTP ${response.code}.",
                            httpStatus = response.code,
                        ),
                    )
                }
            }
        } catch (io: IOException) {
            TgkResult.Failure(
                TgkError.Network(
                    code = "YOUTUBE_REVOKE_IO_ERROR",
                    userMessage = "Network error while revoking YouTube authorization: ${StreamKeyRedactor.redact(io.message.orEmpty())}",
                ),
            )
        }
    }

    private suspend fun executeTokenRequest(
        accountId: String,
        formBody: FormBody,
    ): TgkResult<OAuthTokenBundle> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(config.tokenEndpoint)
            .post(formBody)
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorJson = runCatching { JSONObject(rawBody) }.getOrNull()
                    val errorCode = errorJson?.optString("error").orEmpty()
                    val errorDesc = StreamKeyRedactor.redact(
                        errorJson?.optString("error_description").orEmpty(),
                    )
                    if (errorCode == "invalid_grant" || errorCode == "unauthorized_client" || response.code == 401) {
                        return@withContext TgkResult.Failure(
                            TgkError.Authentication(
                                code = "YOUTUBE_OAUTH_${errorCode.uppercase().ifBlank { "UNAUTHORIZED" }}",
                                userMessage = errorDesc.ifBlank {
                                    "YouTube authorization expired or was revoked. Please sign in again."
                                },
                                requiresReauth = true,
                            ),
                        )
                    }
                    return@withContext TgkResult.Failure(
                        TgkError.Network(
                            code = "YOUTUBE_TOKEN_HTTP_${response.code}",
                            userMessage = "YouTube OAuth token request failed (HTTP ${response.code}).",
                            httpStatus = response.code,
                        ),
                    )
                }

                val json = runCatching { JSONObject(rawBody) }.getOrNull()
                    ?: return@withContext TgkResult.Failure(
                        TgkError.Unexpected(userMessage = "Malformed OAuth token payload from Google."),
                    )

                val accessToken = json.optString("access_token")
                if (accessToken.isBlank()) {
                    return@withContext TgkResult.Failure(
                        TgkError.Authentication(
                            code = "YOUTUBE_EMPTY_ACCESS_TOKEN",
                            userMessage = "Google OAuth response did not include an access token.",
                            requiresReauth = true,
                        ),
                    )
                }
                val expiresInSec = json.optLong("expires_in", 3600L).coerceAtLeast(60L)
                val refreshToken = json.optString("refresh_token").takeIf { it.isNotBlank() }
                val scopes = json.optString("scope")
                    .split(" ")
                    .filter { it.isNotBlank() }
                    .toSet()
                    .ifEmpty { REQUIRED_SCOPES }

                TgkResult.Success(
                    OAuthTokenBundle(
                        accountId = accountId,
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        expiresAtEpochMs = clockEpochMs() + expiresInSec * 1_000L,
                        scopes = scopes,
                        tokenType = json.optString("token_type", "Bearer"),
                    ),
                )
            }
        } catch (io: IOException) {
            TgkResult.Failure(
                TgkError.Network(
                    code = "YOUTUBE_OAUTH_NETWORK_ERROR",
                    userMessage = "Unable to reach Google OAuth servers: ${StreamKeyRedactor.redact(io.message.orEmpty())}",
                ),
            )
        }
    }

    companion object {
        val REQUIRED_SCOPES: Set<String> = setOf(
            "https://www.googleapis.com/auth/youtube",
            "https://www.googleapis.com/auth/youtube.force-ssl",
        )
    }
}
