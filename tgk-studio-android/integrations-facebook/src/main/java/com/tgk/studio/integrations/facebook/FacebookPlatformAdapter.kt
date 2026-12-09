package com.tgk.studio.integrations.facebook

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.platform.AccountAuthStatus
import com.tgk.studio.domain.platform.BroadcastCreateRequest
import com.tgk.studio.domain.platform.BroadcastLifecycleStatus
import com.tgk.studio.domain.platform.BroadcastMetadataUpdate
import com.tgk.studio.domain.platform.BroadcastPrivacy
import com.tgk.studio.domain.platform.OAuthTokenBundle
import com.tgk.studio.domain.platform.PlatformAccount
import com.tgk.studio.domain.platform.PlatformAdapter
import com.tgk.studio.domain.platform.PlatformBroadcast
import com.tgk.studio.domain.platform.PlatformBroadcastStatusSnapshot
import com.tgk.studio.domain.platform.PlatformEligibilityReport
import com.tgk.studio.domain.platform.PlatformRetryPolicy
import com.tgk.studio.domain.platform.PlatformStreamResource
import com.tgk.studio.domain.platform.PlatformTokenStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Isolated Facebook Live PlatformAdapter built strictly on the official Meta Graph API (v21.0).
 *
 * Enforces:
 * - Authorized Facebook Pages only (with CREATE_CONTENT task verification).
 * - Explicit App Review & permission checks (`pages_show_list`, `pages_read_engagement`, `publish_video`).
 * - Page eligibility reporting (never bypassing Meta account/Page live restrictions).
 * - Android Keystore encryption for Page access tokens and returned RTMPS stream keys.
 */
@Singleton
class FacebookPlatformAdapter(
    private val graphClient: MetaGraphApiClient,
    private val tokenStore: PlatformTokenStore,
    private val secretStore: KeystoreSecretStore,
    private val retryPolicy: PlatformRetryPolicy = PlatformRetryPolicy(),
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) : PlatformAdapter, FacebookLiveIntegrationContract {

    @Inject
    constructor(
        graphClient: MetaGraphApiClient,
        tokenStore: PlatformTokenStore,
        secretStore: KeystoreSecretStore,
    ) : this(graphClient, tokenStore, secretStore, PlatformRetryPolicy())

    override val platform: DestinationPlatform = DestinationPlatform.FACEBOOK_LIVE
    override val adapterId: String = "meta_graph_v21_pages"
    override val displayName: String = "Facebook Live Pages (Meta Graph API)"

    private val pageCache = ConcurrentHashMap<String, PlatformAccount>()
    private val pageMetaCache = ConcurrentHashMap<String, FacebookAuthorizedPage>()

    /**
     * Imports all Pages granted to an authorized Meta user OAuth token, verifies granted
     * permissions, and stores each Page access token encrypted inside Android Keystore.
     */
    suspend fun syncAuthorizedPages(
        userAccessToken: String,
        expiresAtEpochMs: Long,
    ): TgkResult<List<PlatformAccount>> {
        val grantedPermissions = when (val perms = retryPolicy.execute { graphClient.fetchGrantedPermissions(userAccessToken) }) {
            is TgkResult.Failure -> return perms
            is TgkResult.Success -> perms.data
        }
        val missing = MetaGraphApiClient.REQUIRED_PAGE_PERMISSIONS - grantedPermissions

        val pages = when (val p = retryPolicy.execute { graphClient.fetchAuthorizedPages(userAccessToken) }) {
            is TgkResult.Failure -> return p
            is TgkResult.Success -> p.data
        }

        val resultAccounts = mutableListOf<PlatformAccount>()
        for (page in pages) {
            val bundle = OAuthTokenBundle(
                accountId = page.pageId,
                accessToken = page.pageAccessToken,
                refreshToken = null, // Meta Page tokens are long-lived; re-auth required on expiry/revocation
                expiresAtEpochMs = expiresAtEpochMs,
                scopes = grantedPermissions,
            )
            val alias = when (val saved = tokenStore.saveTokens(platform, page.pageId, bundle)) {
                is TgkResult.Failure -> return saved
                is TgkResult.Success -> saved.data
            }

            val authStatus = when {
                missing.isNotEmpty() -> AccountAuthStatus.APP_REVIEW_REQUIRED
                !page.tasks.contains("CREATE_CONTENT") && page.tasks.isNotEmpty() ->
                    AccountAuthStatus.INSUFFICIENT_PERMISSIONS
                else -> AccountAuthStatus.AUTHORIZED
            }

            val account = PlatformAccount(
                accountId = page.pageId,
                platform = platform,
                displayName = page.name,
                channelOrPageId = page.pageId,
                handleOrUrl = "https://www.facebook.com/${page.pageId}",
                grantedScopes = grantedPermissions,
                authStatus = authStatus,
                tokenExpiresAtEpochMs = expiresAtEpochMs,
                keystoreAlias = alias,
            )
            pageCache[page.pageId] = account
            pageMetaCache[page.pageId] = page
            resultAccounts.add(account)
        }
        return TgkResult.Success(resultAccounts)
    }

    override suspend fun listAuthorizedAccounts(): TgkResult<List<PlatformAccount>> {
        val storedIds = tokenStore.listAccountIds(platform)
        val accounts = storedIds.map { id ->
            pageCache[id] ?: PlatformAccount(
                accountId = id,
                platform = platform,
                displayName = "Facebook Page ($id)",
                channelOrPageId = id,
                authStatus = AccountAuthStatus.AUTHORIZED,
                keystoreAlias = "tgk_tok_facebook_live_$id",
            )
        }
        return TgkResult.Success(accounts)
    }

    override suspend fun listAuthorizedTargets(): TgkResult<List<FacebookTargetSummary>> =
        when (val res = listAuthorizedAccounts()) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> TgkResult.Success(
                res.data.map {
                    FacebookTargetSummary(
                        targetId = it.accountId,
                        displayName = it.displayName,
                        keystoreTokenAlias = it.keystoreAlias,
                    )
                },
            )
        }

    override suspend fun checkAccountEligibility(accountId: String): TgkResult<PlatformEligibilityReport> {
        val bundle = when (val loaded = loadValidPageToken(accountId)) {
            is TgkResult.Failure -> return loaded
            is TgkResult.Success -> loaded.data
        }
        val granted = when (val perms = retryPolicy.execute { graphClient.fetchGrantedPermissions(bundle.accessToken) }) {
            is TgkResult.Failure -> return perms
            is TgkResult.Success -> perms.data
        }
        val missing = MetaGraphApiClient.REQUIRED_PAGE_PERMISSIONS - granted
        val cachedPage = pageMetaCache[accountId]
        val limitations = mutableListOf<String>()
        var canGoLive = true

        if (missing.isNotEmpty()) {
            canGoLive = false
            limitations.add(
                "Missing Meta permissions (${missing.joinToString()}). Live video publishing requires Meta App Review approval.",
            )
        }
        if (cachedPage != null && cachedPage.tasks.isNotEmpty() && !cachedPage.tasks.contains("CREATE_CONTENT")) {
            canGoLive = false
            limitations.add("Your Page role lacks the CREATE_CONTENT task required to publish Live Video.")
        }
        val followers = cachedPage?.followersCount
        if (followers != null && followers < MetaGraphApiClient.MINIMUM_PAGE_FOLLOWERS_GUIDANCE) {
            canGoLive = false
            limitations.add(
                "Meta Live API requires eligible Pages (currently $followers followers; Meta enforces minimum Page age & 100-follower threshold).",
            )
        }

        return TgkResult.Success(
            PlatformEligibilityReport(
                accountId = accountId,
                platform = platform,
                canGoLive = canGoLive,
                missingPermissions = missing,
                requiresAppReview = missing.contains("publish_video"),
                limitations = limitations,
                checkedAtEpochMs = clockEpochMs(),
            ),
        )
    }

    override suspend fun refreshAuthorization(
        accountId: String,
        forceRefresh: Boolean,
    ): TgkResult<PlatformAccount> {
        val bundle = when (val loaded = loadValidPageToken(accountId)) {
            is TgkResult.Failure -> return loaded
            is TgkResult.Success -> loaded.data
        }
        val granted = when (val perms = retryPolicy.execute { graphClient.fetchGrantedPermissions(bundle.accessToken) }) {
            is TgkResult.Failure -> {
                val error = perms.error
                if (error is TgkError.Authentication && error.requiresReauth) {
                    tokenStore.deleteTokens(platform, accountId)
                    pageCache.remove(accountId)
                }
                return perms
            }
            is TgkResult.Success -> perms.data
        }
        val missing = MetaGraphApiClient.REQUIRED_PAGE_PERMISSIONS - granted
        val existing = pageCache[accountId]
        val updated = (existing ?: PlatformAccount(
            accountId = accountId,
            platform = platform,
            displayName = "Facebook Page ($accountId)",
            channelOrPageId = accountId,
            keystoreAlias = "tgk_tok_facebook_live_$accountId",
        )).copy(
            grantedScopes = granted,
            authStatus = if (missing.isEmpty()) AccountAuthStatus.AUTHORIZED else AccountAuthStatus.APP_REVIEW_REQUIRED,
            tokenExpiresAtEpochMs = bundle.expiresAtEpochMs,
        )
        pageCache[accountId] = updated
        return TgkResult.Success(updated)
    }

    override suspend fun revokeAccount(accountId: String): TgkResult<Unit> {
        val existing = (tokenStore.loadTokens(platform, accountId) as? TgkResult.Success)?.data
        val remoteRes = if (existing != null) {
            graphClient.revokePermissions(existing.accessToken)
        } else {
            TgkResult.Success(Unit)
        }
        pageCache.remove(accountId)
        pageMetaCache.remove(accountId)
        val localDelete = tokenStore.deleteTokens(platform, accountId)
        if (localDelete is TgkResult.Failure) return localDelete
        return remoteRes
    }

    override suspend fun revokeTarget(targetId: String): TgkResult<Unit> = revokeAccount(targetId)

    override suspend fun createBroadcast(
        accountId: String,
        request: BroadcastCreateRequest,
    ): TgkResult<PlatformBroadcast> {
        val bundle = when (val loaded = loadValidPageToken(accountId)) {
            is TgkResult.Failure -> return loaded
            is TgkResult.Success -> loaded.data
        }
        val eligibility = when (val e = checkAccountEligibility(accountId)) {
            is TgkResult.Failure -> return e
            is TgkResult.Success -> e.data
        }
        if (!eligibility.canGoLive) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = if (eligibility.requiresAppReview) {
                        "FACEBOOK_APP_REVIEW_REQUIRED"
                    } else {
                        "FACEBOOK_PAGE_INELIGIBLE"
                    },
                    userMessage = eligibility.limitations.firstOrNull()
                        ?: "Facebook Page is not eligible to start a Live Video session.",
                    requiresReauth = eligibility.missingPermissions.isNotEmpty(),
                ),
            )
        }

        val created = when (
            val res = retryPolicy.execute {
                graphClient.createPageLiveVideo(bundle.accessToken, accountId, request)
            }
        ) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }

        val (ingestBase, streamKey) = splitRtmpsStreamUrl(created.secureStreamUrl.orEmpty())
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_INVALID_STREAM_URL",
                    userMessage = "Could not separate RTMPS ingest URL and stream key from Meta response.",
                    field = "secure_stream_url",
                ),
            )

        val keyAlias = "tgk_fb_stream_${accountId}_${created.liveVideoId}"
        val encryptedKeyRef = when (val enc = secretStore.encrypt(keyAlias, streamKey)) {
            is TgkResult.Failure -> return enc
            is TgkResult.Success -> enc.data
        }

        return TgkResult.Success(
            PlatformBroadcast(
                broadcastId = created.liveVideoId,
                accountId = accountId,
                platform = platform,
                title = created.title,
                description = created.description,
                privacy = request.privacy,
                lifecycleStatus = created.status,
                boundStream = PlatformStreamResource(
                    streamId = created.liveVideoId,
                    ingestionAddress = ingestBase,
                    encryptedStreamKeyRef = encryptedKeyRef,
                    useTls = true,
                    streamHealth = created.streamHealth,
                ),
                watchUrl = created.permalinkUrl?.let { "https://www.facebook.com$it" },
            ),
        )
    }

    override suspend fun updateBroadcastMetadata(
        accountId: String,
        broadcastId: String,
        update: BroadcastMetadataUpdate,
    ): TgkResult<PlatformBroadcast> {
        val bundle = when (val loaded = loadValidPageToken(accountId)) {
            is TgkResult.Failure -> return loaded
            is TgkResult.Success -> loaded.data
        }
        val upd = retryPolicy.execute {
            graphClient.updateLiveVideo(bundle.accessToken, broadcastId, update = update)
        }
        if (upd is TgkResult.Failure) return upd
        return when (val current = retryPolicy.execute { graphClient.getLiveVideoStatus(bundle.accessToken, broadcastId) }) {
            is TgkResult.Failure -> current
            is TgkResult.Success -> TgkResult.Success(
                PlatformBroadcast(
                    broadcastId = current.data.liveVideoId,
                    accountId = accountId,
                    platform = platform,
                    title = current.data.title,
                    description = current.data.description,
                    privacy = BroadcastPrivacy.PUBLIC,
                    lifecycleStatus = current.data.status,
                    boundStream = null,
                    watchUrl = current.data.permalinkUrl?.let { "https://www.facebook.com$it" },
                ),
            )
        }
    }

    override suspend fun getBroadcastStatus(
        accountId: String,
        broadcastId: String,
    ): TgkResult<PlatformBroadcastStatusSnapshot> {
        val bundle = when (val loaded = loadValidPageToken(accountId)) {
            is TgkResult.Failure -> return loaded
            is TgkResult.Success -> loaded.data
        }
        return when (val res = retryPolicy.execute { graphClient.getLiveVideoStatus(bundle.accessToken, broadcastId) }) {
            is TgkResult.Failure -> res
            is TgkResult.Success -> TgkResult.Success(
                PlatformBroadcastStatusSnapshot(
                    broadcastId = res.data.liveVideoId,
                    lifecycleStatus = res.data.status,
                    streamHealth = res.data.streamHealth,
                    concurrentViewers = res.data.liveViews,
                    observedAtEpochMs = clockEpochMs(),
                ),
            )
        }
    }

    override suspend fun transitionBroadcast(
        accountId: String,
        broadcastId: String,
        targetStatus: BroadcastLifecycleStatus,
    ): TgkResult<PlatformBroadcast> {
        val bundle = when (val loaded = loadValidPageToken(accountId)) {
            is TgkResult.Failure -> return loaded
            is TgkResult.Success -> loaded.data
        }
        val updateRes = when (targetStatus) {
            BroadcastLifecycleStatus.LIVE -> retryPolicy.execute {
                graphClient.updateLiveVideo(bundle.accessToken, broadcastId, transitionStatus = "LIVE_NOW")
            }
            BroadcastLifecycleStatus.COMPLETE -> retryPolicy.execute {
                graphClient.updateLiveVideo(bundle.accessToken, broadcastId, endLiveVideo = true)
            }
            else -> return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_UNSUPPORTED_TRANSITION",
                    userMessage = "Meta Graph Live API supports transitions to LIVE or COMPLETE.",
                    field = "targetStatus",
                ),
            )
        }
        if (updateRes is TgkResult.Failure) return updateRes
        return when (val snap = getBroadcastStatus(accountId, broadcastId)) {
            is TgkResult.Failure -> snap
            is TgkResult.Success -> TgkResult.Success(
                PlatformBroadcast(
                    broadcastId = broadcastId,
                    accountId = accountId,
                    platform = platform,
                    title = "",
                    description = "",
                    privacy = BroadcastPrivacy.PUBLIC,
                    lifecycleStatus = snap.data.lifecycleStatus,
                    boundStream = null,
                ),
            )
        }
    }

    override suspend fun endBroadcast(
        accountId: String,
        broadcastId: String,
    ): TgkResult<PlatformBroadcast> =
        transitionBroadcast(accountId, broadcastId, BroadcastLifecycleStatus.COMPLETE)

    private suspend fun loadValidPageToken(accountId: String): TgkResult<OAuthTokenBundle> {
        val loaded = when (val res = tokenStore.loadTokens(platform, accountId)) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }
        if (loaded.isExpired(clockEpochMs())) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "FACEBOOK_TOKEN_EXPIRED",
                    userMessage = "Facebook Page token expired. Re-authorize your Facebook Page to continue.",
                    requiresReauth = true,
                ),
            )
        }
        return TgkResult.Success(loaded)
    }

    companion object {
        fun splitRtmpsStreamUrl(secureStreamUrl: String): Pair<String, String>? {
            val trimmed = secureStreamUrl.trim()
            if (!trimmed.startsWith("rtmps://", ignoreCase = true)) return null
            val lastSlash = trimmed.lastIndexOf('/')
            if (lastSlash <= "rtmps://".length || lastSlash >= trimmed.length - 1) return null
            val base = trimmed.substring(0, lastSlash)
            val key = trimmed.substring(lastSlash + 1)
            return base to key
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object FacebookPlatformProvisionModule {
    @Provides
    @Singleton
    fun provideMetaGraphApiClient(httpClient: OkHttpClient): MetaGraphApiClient =
        MetaGraphApiClient(httpClient)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class FacebookPlatformBindingsModule {
    @Binds
    @Singleton
    abstract fun bindFacebookLiveIntegrationContract(
        impl: FacebookPlatformAdapter,
    ): FacebookLiveIntegrationContract

    @Binds
    @IntoSet
    abstract fun bindFacebookPlatformAdapter(
        impl: FacebookPlatformAdapter,
    ): PlatformAdapter
}
