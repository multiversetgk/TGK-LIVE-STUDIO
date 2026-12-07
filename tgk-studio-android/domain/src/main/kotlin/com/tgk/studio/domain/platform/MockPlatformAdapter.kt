package com.tgk.studio.domain.platform

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationPlatform
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * In-memory token store for deterministic unit tests and offline studio test harnesses.
 * Production builds bind Keystore-backed implementations from :core-security.
 */
class InMemoryPlatformTokenStore : PlatformTokenStore {
    private val storage = ConcurrentHashMap<String, OAuthTokenBundle>()

    override suspend fun saveTokens(
        platform: DestinationPlatform,
        accountId: String,
        bundle: OAuthTokenBundle,
    ): TgkResult<String> {
        val alias = "mock_${platform.name.lowercase()}_$accountId"
        storage[key(platform, accountId)] = bundle
        return TgkResult.Success(alias)
    }

    override suspend fun loadTokens(
        platform: DestinationPlatform,
        accountId: String,
    ): TgkResult<OAuthTokenBundle> {
        val bundle = storage[key(platform, accountId)]
            ?: return TgkResult.Failure(
                TgkError.Authentication(
                    code = "TOKEN_NOT_FOUND",
                    userMessage = "No stored credentials for ${platform.name} account '$accountId'.",
                    requiresReauth = true,
                ),
            )
        return TgkResult.Success(bundle)
    }

    override suspend fun deleteTokens(
        platform: DestinationPlatform,
        accountId: String,
    ): TgkResult<Unit> {
        storage.remove(key(platform, accountId))
        return TgkResult.Success(Unit)
    }

    override suspend fun listAccountIds(platform: DestinationPlatform): List<String> {
        val prefix = "${platform.name}:"
        return storage.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.sorted()
    }

    private fun key(platform: DestinationPlatform, accountId: String) = "${platform.name}:$accountId"
}

/**
 * Deterministic MockPlatformAdapter for test environments.
 * Never fabricates success when configured with failure/permission/eligibility faults;
 * supports testing token expiry, refresh failures, revocation, rate limits, and App Review gates.
 */
class MockPlatformAdapter(
    override val platform: DestinationPlatform,
    override val adapterId: String = "mock_${platform.name.lowercase()}",
    override val displayName: String = "Mock ${platform.name}",
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) : PlatformAdapter {

    private val accounts = ConcurrentHashMap<String, PlatformAccount>()
    private val eligibilityByAccount = ConcurrentHashMap<String, PlatformEligibilityReport>()
    private val broadcasts = ConcurrentHashMap<String, PlatformBroadcast>()
    private val idCounter = AtomicInteger(1)

    @Volatile
    var injectedFailure: TgkError? = null

    @Volatile
    var transientFailuresRemaining: Int = 0

    fun registerMockAccount(
        account: PlatformAccount,
        eligibility: PlatformEligibilityReport = PlatformEligibilityReport(
            accountId = account.accountId,
            platform = platform,
            canGoLive = account.authStatus == AccountAuthStatus.AUTHORIZED,
            checkedAtEpochMs = clockEpochMs(),
        ),
    ) {
        accounts[account.accountId] = account
        eligibilityByAccount[account.accountId] = eligibility
    }

    override suspend fun listAuthorizedAccounts(): TgkResult<List<PlatformAccount>> {
        consumeInjectedFailure()?.let { return TgkResult.Failure(it) }
        return TgkResult.Success(accounts.values.sortedBy { it.accountId })
    }

    override suspend fun checkAccountEligibility(accountId: String): TgkResult<PlatformEligibilityReport> {
        consumeInjectedFailure()?.let { return TgkResult.Failure(it) }
        val report = eligibilityByAccount[accountId]
            ?: return TgkResult.Failure(
                TgkError.Authentication(
                    code = "ACCOUNT_NOT_FOUND",
                    userMessage = "Account '$accountId' is not authorized.",
                    requiresReauth = true,
                ),
            )
        return TgkResult.Success(report)
    }

    override suspend fun refreshAuthorization(
        accountId: String,
        forceRefresh: Boolean,
    ): TgkResult<PlatformAccount> {
        consumeInjectedFailure()?.let { return TgkResult.Failure(it) }
        val existing = accounts[accountId]
            ?: return TgkResult.Failure(
                TgkError.Authentication(
                    code = "ACCOUNT_NOT_FOUND",
                    userMessage = "Account '$accountId' is not authorized.",
                    requiresReauth = true,
                ),
            )
        if (existing.authStatus == AccountAuthStatus.REVOKED) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "TOKEN_REVOKED",
                    userMessage = "Authorization for '${existing.displayName}' was revoked.",
                    requiresReauth = true,
                ),
            )
        }
        val refreshed = existing.copy(
            authStatus = AccountAuthStatus.AUTHORIZED,
            tokenExpiresAtEpochMs = clockEpochMs() + 3_600_000L,
        )
        accounts[accountId] = refreshed
        return TgkResult.Success(refreshed)
    }

    override suspend fun revokeAccount(accountId: String): TgkResult<Unit> {
        consumeInjectedFailure()?.let { return TgkResult.Failure(it) }
        accounts.remove(accountId)
        eligibilityByAccount.remove(accountId)
        return TgkResult.Success(Unit)
    }

    override suspend fun createBroadcast(
        accountId: String,
        request: BroadcastCreateRequest,
    ): TgkResult<PlatformBroadcast> {
        consumeInjectedFailure()?.let { return TgkResult.Failure(it) }
        val account = accounts[accountId]
            ?: return TgkResult.Failure(
                TgkError.Authentication(
                    code = "ACCOUNT_NOT_FOUND",
                    userMessage = "Account '$accountId' is not authorized.",
                    requiresReauth = true,
                ),
            )
        val eligibility = eligibilityByAccount[accountId]
        if (eligibility != null && !eligibility.canGoLive) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = if (eligibility.requiresAppReview) "APP_REVIEW_REQUIRED" else "ACCOUNT_INELIGIBLE",
                    userMessage = eligibility.limitations.firstOrNull()
                        ?: "Account '${account.displayName}' is not eligible to create a live broadcast.",
                    requiresReauth = eligibility.missingPermissions.isNotEmpty(),
                ),
            )
        }
        if (request.title.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "TITLE_REQUIRED",
                    userMessage = "Broadcast title must not be blank.",
                    field = "title",
                ),
            )
        }

        val idx = idCounter.getAndIncrement()
        val broadcastId = "mock_bc_${platform.name.lowercase()}_$idx"
        val streamId = request.existingStreamId ?: "mock_stream_$idx"
        val broadcast = PlatformBroadcast(
            broadcastId = broadcastId,
            accountId = accountId,
            platform = platform,
            title = request.title.trim(),
            description = request.description,
            privacy = request.privacy,
            lifecycleStatus = BroadcastLifecycleStatus.READY,
            boundStream = PlatformStreamResource(
                streamId = streamId,
                ingestionAddress = "rtmps://mock-ingest.${platform.name.lowercase()}.test:443/live",
                encryptedStreamKeyRef = "mock_keystore_ref_$streamId",
                useTls = true,
                streamHealth = StreamIngestHealth.READY,
            ),
            watchUrl = "https://mock.${platform.name.lowercase()}.test/watch/$broadcastId",
        )
        broadcasts[broadcastId] = broadcast
        return TgkResult.Success(broadcast)
    }

    override suspend fun updateBroadcastMetadata(
        accountId: String,
        broadcastId: String,
        update: BroadcastMetadataUpdate,
    ): TgkResult<PlatformBroadcast> {
        consumeInjectedFailure()?.let { return TgkResult.Failure(it) }
        val existing = broadcasts[broadcastId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "BROADCAST_NOT_FOUND",
                    userMessage = "Broadcast '$broadcastId' was not found.",
                    field = "broadcastId",
                ),
            )
        val updated = existing.copy(
            title = update.title ?: existing.title,
            description = update.description ?: existing.description,
            privacy = update.privacy ?: existing.privacy,
        )
        broadcasts[broadcastId] = updated
        return TgkResult.Success(updated)
    }

    override suspend fun getBroadcastStatus(
        accountId: String,
        broadcastId: String,
    ): TgkResult<PlatformBroadcastStatusSnapshot> {
        consumeInjectedFailure()?.let { return TgkResult.Failure(it) }
        val existing = broadcasts[broadcastId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "BROADCAST_NOT_FOUND",
                    userMessage = "Broadcast '$broadcastId' was not found.",
                    field = "broadcastId",
                ),
            )
        return TgkResult.Success(
            PlatformBroadcastStatusSnapshot(
                broadcastId = broadcastId,
                lifecycleStatus = existing.lifecycleStatus,
                streamHealth = existing.boundStream?.streamHealth ?: StreamIngestHealth.INACTIVE,
                observedAtEpochMs = clockEpochMs(),
            ),
        )
    }

    override suspend fun transitionBroadcast(
        accountId: String,
        broadcastId: String,
        targetStatus: BroadcastLifecycleStatus,
    ): TgkResult<PlatformBroadcast> {
        consumeInjectedFailure()?.let { return TgkResult.Failure(it) }
        val existing = broadcasts[broadcastId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "BROADCAST_NOT_FOUND",
                    userMessage = "Broadcast '$broadcastId' was not found.",
                    field = "broadcastId",
                ),
            )
        val updated = existing.copy(
            lifecycleStatus = targetStatus,
            boundStream = existing.boundStream?.copy(
                streamHealth = if (targetStatus == BroadcastLifecycleStatus.LIVE) {
                    StreamIngestHealth.ACTIVE
                } else {
                    existing.boundStream.streamHealth
                },
            ),
        )
        broadcasts[broadcastId] = updated
        return TgkResult.Success(updated)
    }

    override suspend fun endBroadcast(
        accountId: String,
        broadcastId: String,
    ): TgkResult<PlatformBroadcast> =
        transitionBroadcast(accountId, broadcastId, BroadcastLifecycleStatus.COMPLETE)

    private fun consumeInjectedFailure(): TgkError? {
        if (transientFailuresRemaining > 0) {
            transientFailuresRemaining--
            return TgkError.Network(
                code = "MOCK_RATE_LIMITED",
                userMessage = "Simulated 429 rate limit.",
                httpStatus = 429,
            )
        }
        return injectedFailure
    }
}
