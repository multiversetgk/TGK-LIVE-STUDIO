package com.tgk.studio.domain.platform

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationPlatform
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * Common lifecycle & broadcast integration contract implemented by every isolated platform module:
 * - :integrations-youtube (Official YouTube Data API v3 + Live Streaming API, multi-account OAuth PKCE)
 * - :integrations-facebook (Official Meta Graph API for authorized Pages & App Review compliance)
 * - :integrations-rtmp (Custom RTMP / RTMPS encrypted via Android Keystore)
 */
interface PlatformAdapter {
    val platform: DestinationPlatform
    val adapterId: String
    val displayName: String

    /** Finished broadcasts of an account, newest first (Profile > Broadcast history). Platforms without support return none. */
    suspend fun listPastBroadcasts(accountId: String, limit: Int = 50): TgkResult<List<PastBroadcast>> =
        TgkResult.Success(emptyList())

    /** Lists all independently authorized accounts, Pages, or configured RTMP profiles. */
    suspend fun listAuthorizedAccounts(): TgkResult<List<PlatformAccount>>

    /** Evaluates platform permissions, App Review grants, and account live-streaming eligibility. */
    suspend fun checkAccountEligibility(accountId: String): TgkResult<PlatformEligibilityReport>

    /** Refreshes credentials/tokens if expiring or explicitly forced; fails cleanly on revocation. */
    suspend fun refreshAuthorization(
        accountId: String,
        forceRefresh: Boolean = false,
    ): TgkResult<PlatformAccount>

    /** Revokes remote OAuth grants where supported and wipes local Android Keystore secrets. */
    suspend fun revokeAccount(accountId: String): TgkResult<Unit>

    /** Creates a live broadcast / live video session and binds/resolves its ingest target. */
    suspend fun createBroadcast(
        accountId: String,
        request: BroadcastCreateRequest,
    ): TgkResult<PlatformBroadcast>

    /** Updates supported broadcast metadata (title, description, privacy, category/tags). */
    suspend fun updateBroadcastMetadata(
        accountId: String,
        broadcastId: String,
        update: BroadcastMetadataUpdate,
    ): TgkResult<PlatformBroadcast>

    /** Reads authoritative broadcast and stream health status directly from the platform API. */
    suspend fun getBroadcastStatus(
        accountId: String,
        broadcastId: String,
    ): TgkResult<PlatformBroadcastStatusSnapshot>

    /** Transitions broadcast lifecycle (e.g., TESTING -> LIVE -> COMPLETE) where supported. */
    suspend fun transitionBroadcast(
        accountId: String,
        broadcastId: String,
        targetStatus: BroadcastLifecycleStatus,
    ): TgkResult<PlatformBroadcast>

    /** Ends/completes a live broadcast session cleanly. */
    suspend fun endBroadcast(
        accountId: String,
        broadcastId: String,
    ): TgkResult<PlatformBroadcast>
}

enum class AccountAuthStatus {
    AUTHORIZED,
    TOKEN_EXPIRING,
    TOKEN_EXPIRED,
    REVOKED,
    INSUFFICIENT_PERMISSIONS,
    APP_REVIEW_REQUIRED,
}

enum class BroadcastPrivacy {
    PUBLIC,
    UNLISTED,
    PRIVATE,
}

enum class BroadcastLifecycleStatus {
    CREATED,
    READY,
    TESTING,
    LIVE,
    COMPLETE,
    REVOKED,
    ERROR,
}

enum class StreamIngestHealth {
    INACTIVE,
    READY,
    ACTIVE,
    DEGRADED,
    ERROR,
}

/** One finished live shown in the Profile's broadcast history. */
data class PastBroadcast(
    val broadcastId: String,
    val platform: DestinationPlatform,
    val title: String,
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long?,
    val thumbnailUrl: String?,
    val watchUrl: String?,
)

data class PlatformAccount(
    val accountId: String,
    val platform: DestinationPlatform,
    val displayName: String,
    val channelOrPageId: String,
    val handleOrUrl: String? = null,
    val grantedScopes: Set<String> = emptySet(),
    val authStatus: AccountAuthStatus = AccountAuthStatus.AUTHORIZED,
    val tokenExpiresAtEpochMs: Long? = null,
    val keystoreAlias: String,
)

data class PlatformEligibilityReport(
    val accountId: String,
    val platform: DestinationPlatform,
    val canGoLive: Boolean,
    val missingPermissions: Set<String> = emptySet(),
    val requiresAppReview: Boolean = false,
    val limitations: List<String> = emptyList(),
    val checkedAtEpochMs: Long,
)

data class BroadcastCreateRequest(
    val title: String,
    val description: String = "",
    val privacy: BroadcastPrivacy = BroadcastPrivacy.UNLISTED,
    val scheduledStartTimeIso: String? = null,
    val resolutionLabel: String = "1080p",
    val frameRateLabel: String = "60fps",
    val lowLatency: Boolean = true,
    val enableDvr: Boolean = true,
    /** YouTube "Made for kids" audience declaration. */
    val madeForKids: Boolean = false,
    val existingStreamId: String? = null,
    /** Local image file used as the live thumbnail (YouTube); optional, uploaded best-effort after creation. */
    val thumbnailPath: String? = null,
)

data class BroadcastMetadataUpdate(
    val title: String? = null,
    val description: String? = null,
    val privacy: BroadcastPrivacy? = null,
)

data class PlatformStreamResource(
    val streamId: String,
    val ingestionAddress: String,
    val encryptedStreamKeyRef: String,
    val useTls: Boolean,
    val streamHealth: StreamIngestHealth = StreamIngestHealth.READY,
) {
    override fun toString(): String =
        "PlatformStreamResource(streamId=$streamId, ingestionAddress=$ingestionAddress, " +
            "encryptedStreamKeyRef=[REDACTED], useTls=$useTls, streamHealth=$streamHealth)"
}

data class PlatformBroadcast(
    val broadcastId: String,
    val accountId: String,
    val platform: DestinationPlatform,
    val title: String,
    val description: String,
    val privacy: BroadcastPrivacy,
    val lifecycleStatus: BroadcastLifecycleStatus,
    val boundStream: PlatformStreamResource?,
    val watchUrl: String? = null,
    val liveChatId: String? = null,
)

data class PlatformBroadcastStatusSnapshot(
    val broadcastId: String,
    val lifecycleStatus: BroadcastLifecycleStatus,
    val streamHealth: StreamIngestHealth,
    val concurrentViewers: Long? = null,
    val healthIssues: List<String> = emptyList(),
    val observedAtEpochMs: Long,
)

/**
 * Sensitive OAuth token envelope. [toString] strictly redacts access and refresh tokens
 * so credentials can never leak into Logcat, stack traces, or crash reports.
 */
data class OAuthTokenBundle(
    val accountId: String,
    val accessToken: String,
    val refreshToken: String?,
    val expiresAtEpochMs: Long,
    val scopes: Set<String>,
    val tokenType: String = "Bearer",
) {
    fun isExpired(nowEpochMs: Long, skewMs: Long = DEFAULT_EXPIRY_SKEW_MS): Boolean =
        nowEpochMs + skewMs >= expiresAtEpochMs

    override fun toString(): String =
        "OAuthTokenBundle(accountId=$accountId, accessToken=[REDACTED], " +
            "refreshToken=${if (refreshToken.isNullOrBlank()) "NONE" else "[REDACTED]"}, " +
            "expiresAtEpochMs=$expiresAtEpochMs, scopes=${scopes.size})"

    companion object {
        const val DEFAULT_EXPIRY_SKEW_MS = 60_000L
    }
}

/**
 * Encrypted credential storage boundary implemented using Android Keystore (:core-security).
 */
interface PlatformTokenStore {
    suspend fun saveTokens(
        platform: DestinationPlatform,
        accountId: String,
        bundle: OAuthTokenBundle,
    ): TgkResult<String>

    suspend fun loadTokens(
        platform: DestinationPlatform,
        accountId: String,
    ): TgkResult<OAuthTokenBundle>

    suspend fun deleteTokens(
        platform: DestinationPlatform,
        accountId: String,
    ): TgkResult<Unit>

    suspend fun listAccountIds(platform: DestinationPlatform): List<String>
}

/**
 * Executes single-flight OAuth token refresh per account, enforcing expiry checks,
 * revocation cleanup, and structured re-authorization errors.
 */
class PlatformTokenManager(
    private val tokenStore: PlatformTokenStore,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
    private val expirySkewMs: Long = OAuthTokenBundle.DEFAULT_EXPIRY_SKEW_MS,
) {
    private val accountLocks = ConcurrentHashMap<String, Mutex>()

    suspend fun getValidAccessToken(
        platform: DestinationPlatform,
        accountId: String,
        forceRefresh: Boolean = false,
        refresher: suspend (refreshToken: String) -> TgkResult<OAuthTokenBundle>,
    ): TgkResult<OAuthTokenBundle> {
        val lock = accountLocks.computeIfAbsent("${platform.name}:$accountId") { Mutex() }
        return lock.withLock {
            val loaded = when (val res = tokenStore.loadTokens(platform, accountId)) {
                is TgkResult.Failure -> return@withLock res
                is TgkResult.Success -> res.data
            }

            if (!forceRefresh && !loaded.isExpired(clockEpochMs(), expirySkewMs)) {
                return@withLock TgkResult.Success(loaded)
            }

            val refreshToken = loaded.refreshToken
            if (refreshToken.isNullOrBlank()) {
                return@withLock TgkResult.Failure(
                    TgkError.Authentication(
                        code = "OAUTH_TOKEN_EXPIRED_NO_REFRESH",
                        userMessage = "Authorization expired for account '$accountId'. Please sign in again.",
                        requiresReauth = true,
                    ),
                )
            }

            when (val refreshed = refresher(refreshToken)) {
                is TgkResult.Success -> {
                    val merged = refreshed.data.copy(
                        refreshToken = refreshed.data.refreshToken ?: refreshToken,
                    )
                    when (val saved = tokenStore.saveTokens(platform, accountId, merged)) {
                        is TgkResult.Failure -> saved
                        is TgkResult.Success -> TgkResult.Success(merged)
                    }
                }
                is TgkResult.Failure -> {
                    val error = refreshed.error
                    if (error is TgkError.Authentication && error.requiresReauth) {
                        tokenStore.deleteTokens(platform, accountId)
                    }
                    refreshed
                }
            }
        }
    }

    suspend fun revokeAndPurge(
        platform: DestinationPlatform,
        accountId: String,
        remoteRevoke: suspend (OAuthTokenBundle) -> TgkResult<Unit>,
    ): TgkResult<Unit> {
        val lock = accountLocks.computeIfAbsent("${platform.name}:$accountId") { Mutex() }
        return lock.withLock {
            val existing = (tokenStore.loadTokens(platform, accountId) as? TgkResult.Success)?.data
            val remoteResult = if (existing != null) remoteRevoke(existing) else TgkResult.Success(Unit)
            // Always remove local encrypted credentials even if remote revocation returned already-revoked.
            val deleteResult = tokenStore.deleteTokens(platform, accountId)
            if (deleteResult is TgkResult.Failure) return@withLock deleteResult
            remoteResult
        }
    }
}

/**
 * Bounded exponential backoff retry policy for transient platform API errors (429 / 5xx / IO).
 * Never retries 400 validation, 401/403 authorization, or security errors.
 */
data class PlatformRetryPolicy(
    val maxAttempts: Int = 3,
    val initialDelayMs: Long = 350L,
    val maxDelayMs: Long = 5_000L,
    val multiplier: Double = 2.0,
) {
    fun isRetryable(error: TgkError): Boolean = when (error) {
        is TgkError.Network -> {
            val status = error.httpStatus
            status == null || status == 408 || status == 429 || status in 500..599
        }
        else -> false
    }

    suspend fun <T> execute(
        sleeper: suspend (Long) -> Unit = { delay(it) },
        block: suspend (attempt: Int) -> TgkResult<T>,
    ): TgkResult<T> {
        var currentDelay = initialDelayMs
        var lastFailure: TgkResult.Failure? = null
        val attempts = maxAttempts.coerceAtLeast(1)

        for (attempt in 1..attempts) {
            when (val result = block(attempt)) {
                is TgkResult.Success -> return result
                is TgkResult.Failure -> {
                    lastFailure = result
                    if (attempt >= attempts || !isRetryable(result.error)) {
                        return result
                    }
                    sleeper(currentDelay)
                    currentDelay = (currentDelay * multiplier).toLong().coerceAtMost(maxDelayMs)
                }
            }
        }
        return lastFailure ?: TgkResult.Failure(
            TgkError.Unexpected(userMessage = "Platform request failed after $attempts attempts."),
        )
    }
}

/**
 * Registry resolving isolated PlatformAdapter implementations by DestinationPlatform.
 */
class PlatformAdapterRegistry(
    adapters: Set<PlatformAdapter>,
) {
    private val byPlatform: Map<DestinationPlatform, PlatformAdapter> =
        adapters.associateBy { it.platform }

    fun requireAdapter(platform: DestinationPlatform): TgkResult<PlatformAdapter> =
        byPlatform[platform]?.let { TgkResult.Success(it) }
            ?: TgkResult.Failure(
                TgkError.Validation(
                    code = "PLATFORM_ADAPTER_NOT_REGISTERED",
                    userMessage = "No platform integration adapter is registered for ${platform.name}.",
                    field = "platform",
                ),
            )

    fun registeredPlatforms(): Set<DestinationPlatform> = byPlatform.keys
}
