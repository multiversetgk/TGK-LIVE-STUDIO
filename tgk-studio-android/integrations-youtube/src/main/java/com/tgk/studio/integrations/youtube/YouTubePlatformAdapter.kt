package com.tgk.studio.integrations.youtube

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.platform.AccountAuthStatus
import com.tgk.studio.domain.platform.BroadcastCreateRequest
import com.tgk.studio.domain.platform.BroadcastLifecycleStatus
import com.tgk.studio.domain.platform.BroadcastMetadataUpdate
import com.tgk.studio.domain.platform.PastBroadcast
import com.tgk.studio.domain.platform.PlatformAccount
import com.tgk.studio.domain.platform.PlatformAdapter
import com.tgk.studio.domain.platform.PlatformBroadcast
import com.tgk.studio.domain.platform.PlatformBroadcastStatusSnapshot
import com.tgk.studio.domain.platform.PlatformEligibilityReport
import com.tgk.studio.domain.platform.PlatformRetryPolicy
import com.tgk.studio.domain.platform.PlatformStreamResource
import com.tgk.studio.domain.platform.PlatformTokenManager
import com.tgk.studio.domain.platform.PlatformTokenStore
import com.tgk.studio.domain.platform.StreamIngestHealth
import android.content.Context
import android.content.pm.PackageManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Isolated YouTube PlatformAdapter supporting multiple independently authorized Google/YouTube
 * accounts via official OAuth 2.0 PKCE, YouTube Data API v3, and YouTube Live Streaming API.
 */
@Singleton
class YouTubePlatformAdapter(
    private val oauthClient: YouTubeOAuthClient,
    private val apiClient: YouTubeDataApiClient,
    private val tokenStore: PlatformTokenStore,
    private val secretStore: KeystoreSecretStore,
    private val retryPolicy: PlatformRetryPolicy = PlatformRetryPolicy(),
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) : PlatformAdapter, YouTubeIntegrationContract {

    @Inject
    constructor(
        oauthClient: YouTubeOAuthClient,
        apiClient: YouTubeDataApiClient,
        tokenStore: PlatformTokenStore,
        secretStore: KeystoreSecretStore,
    ) : this(oauthClient, apiClient, tokenStore, secretStore, PlatformRetryPolicy())

    override val platform: DestinationPlatform = DestinationPlatform.YOUTUBE
    override val adapterId: String = "youtube_data_v3"
    override val displayName: String = "YouTube Live (Official Data API v3)"

    private val tokenManager = PlatformTokenManager(tokenStore, clockEpochMs)
    private val cachedAccounts = ConcurrentHashMap<String, PlatformAccount>()

    /**
     * Completes an AppAuth PKCE authorization callback, stores encrypted tokens in Android Keystore,
     * and fetches the authorized channel profile from `channels?mine=true`.
     */
    suspend fun completeOAuthAuthorization(
        accountId: String,
        authorizationCode: String,
        codeVerifier: String,
    ): TgkResult<PlatformAccount> {
        val bundle = when (
            val exchanged = oauthClient.exchangeAuthorizationCode(accountId, authorizationCode, codeVerifier)
        ) {
            is TgkResult.Failure -> return exchanged
            is TgkResult.Success -> exchanged.data
        }

        val alias = when (val saved = tokenStore.saveTokens(platform, accountId, bundle)) {
            is TgkResult.Failure -> return saved
            is TgkResult.Success -> saved.data
        }

        val channel = when (val ch = apiClient.fetchAuthenticatedChannel(bundle.accessToken)) {
            is TgkResult.Failure -> return ch
            is TgkResult.Success -> ch.data
        }

        val account = PlatformAccount(
            accountId = accountId,
            platform = platform,
            displayName = channel.title,
            channelOrPageId = channel.channelId,
            handleOrUrl = channel.customUrl,
            grantedScopes = bundle.scopes,
            authStatus = AccountAuthStatus.AUTHORIZED,
            tokenExpiresAtEpochMs = bundle.expiresAtEpochMs,
            keystoreAlias = alias,
        )
        cachedAccounts[accountId] = account
        return TgkResult.Success(account)
    }

    override suspend fun listAuthorizedAccounts(): TgkResult<List<PlatformAccount>> {
        val accountIds = tokenStore.listAccountIds(platform)
        val accounts = mutableListOf<PlatformAccount>()
        for (id in accountIds) {
            val cached = cachedAccounts[id]
            if (cached != null) {
                accounts.add(cached)
            } else {
                when (val refreshed = refreshAuthorization(id, forceRefresh = false)) {
                    is TgkResult.Success -> accounts.add(refreshed.data)
                    is TgkResult.Failure -> accounts.add(
                        PlatformAccount(
                            accountId = id,
                            platform = platform,
                            displayName = "YouTube Account ($id)",
                            channelOrPageId = id,
                            authStatus = if (refreshed.error is TgkError.Authentication) {
                                AccountAuthStatus.REVOKED
                            } else {
                                AccountAuthStatus.TOKEN_EXPIRED
                            },
                            keystoreAlias = "tgk_tok_youtube_$id",
                        ),
                    )
                }
            }
        }
        return TgkResult.Success(accounts)
    }

    override suspend fun listAuthorizedAccountsLegacy(): TgkResult<List<YouTubeAccountSummary>> =
        when (val res = listAuthorizedAccounts()) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> TgkResult.Success(
                res.data.map {
                    YouTubeAccountSummary(
                        accountId = it.accountId,
                        channelTitle = it.displayName,
                        keystoreTokenAlias = it.keystoreAlias,
                    )
                },
            )
        }

    override suspend fun checkAccountEligibility(accountId: String): TgkResult<PlatformEligibilityReport> {
        val loadedTokens = when (val t = tokenStore.loadTokens(platform, accountId)) {
            is TgkResult.Failure -> return t
            is TgkResult.Success -> t.data
        }
        val missingScopes = YouTubeOAuthManager.REQUIRED_SCOPES - loadedTokens.scopes
        if (missingScopes.isNotEmpty()) {
            return TgkResult.Success(
                PlatformEligibilityReport(
                    accountId = accountId,
                    platform = platform,
                    canGoLive = false,
                    missingPermissions = missingScopes,
                    limitations = listOf("Grant required YouTube Live OAuth scopes before broadcasting."),
                    checkedAtEpochMs = clockEpochMs(),
                ),
            )
        }

        return executeWithTokenRecovery(accountId) { token ->
            when (val ch = apiClient.fetchAuthenticatedChannel(token)) {
                is TgkResult.Failure -> ch
                is TgkResult.Success -> {
                    val longUploadsAllowed = ch.data.longUploadsStatus != "disallowed"
                    TgkResult.Success(
                        PlatformEligibilityReport(
                            accountId = accountId,
                            platform = platform,
                            canGoLive = longUploadsAllowed,
                            limitations = if (longUploadsAllowed) {
                                emptyList()
                            } else {
                                listOf("Channel must verify phone number and enable Live Streaming in YouTube Studio.")
                            },
                            checkedAtEpochMs = clockEpochMs(),
                        ),
                    )
                }
            }
        }
    }

    override suspend fun refreshAuthorization(
        accountId: String,
        forceRefresh: Boolean,
    ): TgkResult<PlatformAccount> {
        val tokenBundle = when (
            val valid = tokenManager.getValidAccessToken(platform, accountId, forceRefresh) { rt ->
                oauthClient.refreshAccessToken(accountId, rt)
            }
        ) {
            is TgkResult.Failure -> return valid
            is TgkResult.Success -> valid.data
        }

        val channel = when (val ch = apiClient.fetchAuthenticatedChannel(tokenBundle.accessToken)) {
            is TgkResult.Failure -> return ch
            is TgkResult.Success -> ch.data
        }

        val updated = PlatformAccount(
            accountId = accountId,
            platform = platform,
            displayName = channel.title,
            channelOrPageId = channel.channelId,
            handleOrUrl = channel.customUrl,
            grantedScopes = tokenBundle.scopes,
            authStatus = AccountAuthStatus.AUTHORIZED,
            tokenExpiresAtEpochMs = tokenBundle.expiresAtEpochMs,
            keystoreAlias = "tgk_tok_youtube_$accountId",
        )
        cachedAccounts[accountId] = updated
        return TgkResult.Success(updated)
    }

    override suspend fun revokeAccount(accountId: String): TgkResult<Unit> {
        cachedAccounts.remove(accountId)
        return tokenManager.revokeAndPurge(platform, accountId) { bundle ->
            oauthClient.revokeToken(bundle.refreshToken ?: bundle.accessToken)
        }
    }

    override suspend fun createBroadcast(
        accountId: String,
        request: BroadcastCreateRequest,
    ): TgkResult<PlatformBroadcast> {
        if (request.title.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_TITLE_REQUIRED",
                    userMessage = "Broadcast title is required for YouTube Live.",
                    field = "title",
                ),
            )
        }

        return executeWithTokenRecovery(accountId) { token ->
            val createdBroadcast = when (val bc = apiClient.createLiveBroadcast(token, request)) {
                is TgkResult.Failure -> return@executeWithTokenRecovery bc
                is TgkResult.Success -> bc.data
            }

            val existingStreamId = request.existingStreamId
            val rawStream = if (!existingStreamId.isNullOrBlank()) {
                when (val existing = apiClient.getStream(token, existingStreamId)) {
                    is TgkResult.Failure -> return@executeWithTokenRecovery existing
                    is TgkResult.Success -> existing.data
                }
            } else {
                when (
                    val created = apiClient.createLiveStream(
                        accessToken = token,
                        title = "${request.title.trim()} · TGK Ingest",
                        resolutionLabel = request.resolutionLabel,
                        frameRateLabel = request.frameRateLabel,
                    )
                ) {
                    is TgkResult.Failure -> return@executeWithTokenRecovery created
                    is TgkResult.Success -> created.data
                }
            }

            val boundBroadcast = when (
                val bound = apiClient.bindBroadcastToStream(token, createdBroadcast.broadcastId, rawStream.streamId)
            ) {
                is TgkResult.Failure -> return@executeWithTokenRecovery bound
                is TgkResult.Success -> bound.data
            }

            // Custom thumbnail is a nice-to-have: a failure here must never stop the live.
            request.thumbnailPath?.takeIf { it.isNotBlank() }?.let { path ->
                runCatching {
                    val f = java.io.File(path)
                    if (f.exists() && f.length() in 1..2_000_000L) {
                        apiClient.setThumbnail(token, createdBroadcast.broadcastId, f.readBytes(), "image/jpeg")
                    }
                }
            }

            // Encrypt the YouTube stream key immediately via Android Keystore before returning.
            val streamKeyAlias = "tgk_yt_stream_${accountId}_${rawStream.streamId}"
            val encryptedRef = when (val enc = secretStore.encrypt(streamKeyAlias, rawStream.streamNameKey)) {
                is TgkResult.Failure -> return@executeWithTokenRecovery enc
                is TgkResult.Success -> enc.data
            }

            TgkResult.Success(
                boundBroadcast.toDomainBroadcast(
                    accountId = accountId,
                    boundStream = PlatformStreamResource(
                        streamId = rawStream.streamId,
                        ingestionAddress = rawStream.ingestionAddress,
                        encryptedStreamKeyRef = encryptedRef,
                        useTls = rawStream.ingestionAddress.startsWith("rtmps://", ignoreCase = true),
                        streamHealth = rawStream.streamHealth,
                    ),
                ),
            )
        }
    }

    override suspend fun updateBroadcastMetadata(
        accountId: String,
        broadcastId: String,
        update: BroadcastMetadataUpdate,
    ): TgkResult<PlatformBroadcast> = executeWithTokenRecovery(accountId) { token ->
        val existing = when (val bc = apiClient.getBroadcast(token, broadcastId)) {
            is TgkResult.Failure -> return@executeWithTokenRecovery bc
            is TgkResult.Success -> bc.data
        }
        when (val updated = apiClient.updateBroadcastMetadata(token, existing, update)) {
            is TgkResult.Failure -> updated
            is TgkResult.Success -> TgkResult.Success(updated.data.toDomainBroadcast(accountId, null))
        }
    }

    override suspend fun listPastBroadcasts(accountId: String, limit: Int): TgkResult<List<PastBroadcast>> =
        executeWithTokenRecovery(accountId) { token -> apiClient.listCompletedBroadcasts(token, limit) }

    override suspend fun getBroadcastStatus(
        accountId: String,
        broadcastId: String,
    ): TgkResult<PlatformBroadcastStatusSnapshot> = executeWithTokenRecovery(accountId) { token ->
        val broadcast = when (val bc = apiClient.getBroadcast(token, broadcastId)) {
            is TgkResult.Failure -> return@executeWithTokenRecovery bc
            is TgkResult.Success -> bc.data
        }
        val streamInfo = broadcast.boundStreamId?.let { streamId ->
            (apiClient.getStream(token, streamId) as? TgkResult.Success)?.data
        }
        TgkResult.Success(
            PlatformBroadcastStatusSnapshot(
                broadcastId = broadcast.broadcastId,
                lifecycleStatus = broadcast.lifecycleStatus,
                streamHealth = streamInfo?.streamHealth ?: StreamIngestHealth.INACTIVE,
                concurrentViewers = broadcast.concurrentViewers,
                healthIssues = streamInfo?.healthIssues ?: emptyList(),
                observedAtEpochMs = clockEpochMs(),
            ),
        )
    }

    override suspend fun transitionBroadcast(
        accountId: String,
        broadcastId: String,
        targetStatus: BroadcastLifecycleStatus,
    ): TgkResult<PlatformBroadcast> = executeWithTokenRecovery(accountId) { token ->
        when (val res = apiClient.transitionBroadcast(token, broadcastId, targetStatus)) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> TgkResult.Success(res.data.toDomainBroadcast(accountId, null))
        }
    }

    override suspend fun endBroadcast(
        accountId: String,
        broadcastId: String,
    ): TgkResult<PlatformBroadcast> =
        transitionBroadcast(accountId, broadcastId, BroadcastLifecycleStatus.COMPLETE)

    /**
     * Obtains a valid access token (refreshing proactively if near expiry), runs the API call
     * with bounded exponential retry for transient 429/5xx errors, and performs a single forced
     * token refresh + replay if YouTube returns HTTP 401.
     */
    private suspend fun <T> executeWithTokenRecovery(
        accountId: String,
        block: suspend (accessToken: String) -> TgkResult<T>,
    ): TgkResult<T> {
        val token = when (
            val res = tokenManager.getValidAccessToken(platform, accountId, forceRefresh = false) { rt ->
                oauthClient.refreshAccessToken(accountId, rt)
            }
        ) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }

        val initial = retryPolicy.execute { block(token.accessToken) }
        if (initial is TgkResult.Failure &&
            initial.error is TgkError.Authentication &&
            initial.error.code == "YOUTUBE_UNAUTHORIZED"
        ) {
            val refreshed = when (
                val r = tokenManager.getValidAccessToken(platform, accountId, forceRefresh = true) { rt ->
                    oauthClient.refreshAccessToken(accountId, rt)
                }
            ) {
                is TgkResult.Failure -> return r
                is TgkResult.Success -> r.data
            }
            return retryPolicy.execute { block(refreshed.accessToken) }
        }
        return initial
    }

    private fun YouTubeRawBroadcast.toDomainBroadcast(
        accountId: String,
        boundStream: PlatformStreamResource?,
    ): PlatformBroadcast = PlatformBroadcast(
        broadcastId = broadcastId,
        accountId = accountId,
        platform = DestinationPlatform.YOUTUBE,
        title = title,
        description = description,
        privacy = privacy,
        lifecycleStatus = lifecycleStatus,
        boundStream = boundStream,
        watchUrl = "https://www.youtube.com/watch?v=$broadcastId",
        liveChatId = liveChatId,
    )
}

@Module
@InstallIn(SingletonComponent::class)
object YouTubePlatformProvisionModule {
    @Provides
    @Singleton
    @Suppress("DEPRECATION")
    fun provideYouTubeOAuthConfig(@ApplicationContext context: Context): YouTubeOAuthConfig = YouTubeOAuthConfig(
        // Public client id injected at build time into the manifest (YOUTUBE_ANDROID_CLIENT_ID);
        // no client secret ever ships in the APK. Blank => the UI reports "not configured".
        clientId = runCatching {
            // An ID typed into Settings > Connected Accounts wins over the build-time value.
            context.getSharedPreferences("tgk_oauth_ids", Context.MODE_PRIVATE)
                .getString("youtube_client_id", null)?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull() ?: runCatching {
            context.packageManager
                .getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
                .metaData?.getString("com.tgk.studio.YOUTUBE_CLIENT_ID")
        }.getOrNull().orEmpty().trim(),
        redirectUri = "com.tgk.studio:/oauth2redirect/youtube",
    )

    @Provides
    @Singleton
    fun provideYouTubeDataApiClient(httpClient: OkHttpClient): YouTubeDataApiClient =
        YouTubeDataApiClient(httpClient)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class YouTubePlatformBindingsModule {
    @Binds
    @Singleton
    abstract fun bindYouTubeOAuthClient(impl: YouTubeOAuthManager): YouTubeOAuthClient

    @Binds
    @Singleton
    abstract fun bindYouTubeIntegrationContract(impl: YouTubePlatformAdapter): YouTubeIntegrationContract

    @Binds
    @IntoSet
    abstract fun bindYouTubePlatformAdapter(impl: YouTubePlatformAdapter): PlatformAdapter
}
