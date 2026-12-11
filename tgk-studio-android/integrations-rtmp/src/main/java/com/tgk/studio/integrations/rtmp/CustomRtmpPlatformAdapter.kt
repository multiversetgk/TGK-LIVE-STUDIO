package com.tgk.studio.integrations.rtmp

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.core.security.KeystoreSecretStore
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.platform.AccountAuthStatus
import com.tgk.studio.domain.platform.BroadcastCreateRequest
import com.tgk.studio.domain.platform.BroadcastLifecycleStatus
import com.tgk.studio.domain.platform.BroadcastMetadataUpdate
import com.tgk.studio.domain.platform.PlatformAccount
import com.tgk.studio.domain.platform.PlatformAdapter
import com.tgk.studio.domain.platform.PlatformBroadcast
import com.tgk.studio.domain.platform.PlatformBroadcastStatusSnapshot
import com.tgk.studio.domain.platform.PlatformEligibilityReport
import com.tgk.studio.domain.platform.PlatformStreamResource
import com.tgk.studio.domain.platform.StreamIngestHealth
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stored Custom RTMP / RTMPS profile. Holds ONLY the encrypted Android Keystore ciphertext
 * reference — never the plaintext stream key. [toString] redacts the encrypted payload too.
 */
data class CustomRtmpProfile(
    val profileId: String,
    val displayName: String,
    val serverUrl: String,
    val useTls: Boolean,
    val keystoreAlias: String,
    val encryptedStreamKeyPayload: String,
) {
    override fun toString(): String =
        "CustomRtmpProfile(profileId=$profileId, displayName=$displayName, " +
            "serverUrl=$serverUrl, useTls=$useTls, keystoreAlias=$keystoreAlias, " +
            "encryptedStreamKeyPayload=[REDACTED])"
}

/**
 * Isolated Custom RTMP / RTMPS PlatformAdapter.
 *
 * Security invariants:
 * - Validates server URL strictly against rtmp:// and rtmps:// via [RtmpEndpointParser].
 * - Encrypts stream keys using [KeystoreSecretStore] (AES-256-GCM in Android Keystore).
 * - Never logs or exposes plaintext stream keys in exceptions, models, or toString().
 */
@Singleton
class CustomRtmpPlatformAdapter(
    private val secretStore: KeystoreSecretStore,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) : PlatformAdapter {

    @Inject
    constructor(
        secretStore: KeystoreSecretStore,
    ) : this(secretStore, { System.currentTimeMillis() })

    override val platform: DestinationPlatform = DestinationPlatform.CUSTOM_RTMP
    override val adapterId: String = "custom_rtmp_keystore"
    override val displayName: String = "Custom RTMP / RTMPS"

    private val profiles = ConcurrentHashMap<String, CustomRtmpProfile>()
    private val sessions = ConcurrentHashMap<String, PlatformBroadcast>()
    private val sessionSeq = AtomicInteger(1)

    /**
     * Validates server URL (`rtmp://` or `rtmps://`), encrypts [plainStreamKey] using
     * Android Keystore, and registers the profile under [profileId].
     */
    fun configureProfile(
        profileId: String,
        displayName: String,
        serverUrl: String,
        plainStreamKey: String,
    ): TgkResult<PlatformAccount> {
        if (profileId.isBlank() || displayName.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "RTMP_PROFILE_NAME_REQUIRED",
                    userMessage = "Profile ID and display name are required.",
                    field = "displayName",
                ),
            )
        }
        val parsed = when (val p = RtmpEndpointParser.parse(serverUrl)) {
            is TgkResult.Failure -> return p
            is TgkResult.Success -> p.data
        }
        val trimmedKey = plainStreamKey.trim()
        if (trimmedKey.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "RTMP_STREAM_KEY_REQUIRED",
                    userMessage = "Stream key must not be empty.",
                    field = "streamKey",
                ),
            )
        }

        val safeId = profileId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val alias = "tgk_rtmp_key_$safeId"
        val encryptedPayload = when (val enc = secretStore.encrypt(alias, trimmedKey)) {
            is TgkResult.Failure -> return enc
            is TgkResult.Success -> enc.data
        }

        val profile = CustomRtmpProfile(
            profileId = profileId,
            displayName = displayName.trim(),
            serverUrl = serverUrl.trim(),
            useTls = parsed.useTls,
            keystoreAlias = alias,
            encryptedStreamKeyPayload = encryptedPayload,
        )
        profiles[profileId] = profile
        return TgkResult.Success(profile.toPlatformAccount())
    }

    /**
     * Decrypts the stream key just-in-time for [RtmpSocketTransport] handshake.
     * Callers must never log or persist the returned value.
     */
    fun decryptStreamKeyForTransport(profileId: String): TgkResult<String> {
        val profile = profiles[profileId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "RTMP_PROFILE_NOT_FOUND",
                    userMessage = "Custom RTMP profile '$profileId' does not exist.",
                    field = "profileId",
                ),
            )
        return secretStore.decrypt(profile.keystoreAlias, profile.encryptedStreamKeyPayload)
    }

    override suspend fun listAuthorizedAccounts(): TgkResult<List<PlatformAccount>> =
        TgkResult.Success(profiles.values.sortedBy { it.profileId }.map { it.toPlatformAccount() })

    override suspend fun checkAccountEligibility(accountId: String): TgkResult<PlatformEligibilityReport> {
        val profile = profiles[accountId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "RTMP_PROFILE_NOT_FOUND",
                    userMessage = "Custom RTMP profile '$accountId' is not configured.",
                    field = "accountId",
                ),
            )
        val limitations = if (profile.useTls) {
            emptyList()
        } else {
            listOf("Using unencrypted rtmp://. Switch to rtmps:// if your ingest server supports TLS.")
        }
        return TgkResult.Success(
            PlatformEligibilityReport(
                accountId = accountId,
                platform = platform,
                canGoLive = true,
                limitations = limitations,
                checkedAtEpochMs = clockEpochMs(),
            ),
        )
    }

    override suspend fun refreshAuthorization(
        accountId: String,
        forceRefresh: Boolean,
    ): TgkResult<PlatformAccount> {
        val profile = profiles[accountId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "RTMP_PROFILE_NOT_FOUND",
                    userMessage = "Custom RTMP profile '$accountId' is not configured.",
                    field = "accountId",
                ),
            )
        return TgkResult.Success(profile.toPlatformAccount())
    }

    override suspend fun revokeAccount(accountId: String): TgkResult<Unit> {
        val removed = profiles.remove(accountId) ?: return TgkResult.Success(Unit)
        return secretStore.deleteKey(removed.keystoreAlias)
    }

    override suspend fun createBroadcast(
        accountId: String,
        request: BroadcastCreateRequest,
    ): TgkResult<PlatformBroadcast> {
        val profile = profiles[accountId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "RTMP_PROFILE_NOT_FOUND",
                    userMessage = "Configure Custom RTMP profile '$accountId' before creating a session.",
                    field = "accountId",
                ),
            )
        val sessionId = "rtmp_session_${sessionSeq.getAndIncrement()}"
        val broadcast = PlatformBroadcast(
            broadcastId = sessionId,
            accountId = accountId,
            platform = platform,
            title = request.title.ifBlank { profile.displayName },
            description = request.description,
            privacy = request.privacy,
            lifecycleStatus = BroadcastLifecycleStatus.READY,
            boundStream = PlatformStreamResource(
                streamId = profile.profileId,
                ingestionAddress = profile.serverUrl,
                encryptedStreamKeyRef = profile.encryptedStreamKeyPayload,
                useTls = profile.useTls,
                streamHealth = StreamIngestHealth.READY,
            ),
        )
        sessions[sessionId] = broadcast
        return TgkResult.Success(broadcast)
    }

    override suspend fun updateBroadcastMetadata(
        accountId: String,
        broadcastId: String,
        update: BroadcastMetadataUpdate,
    ): TgkResult<PlatformBroadcast> {
        val existing = sessions[broadcastId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "RTMP_SESSION_NOT_FOUND",
                    userMessage = "Custom RTMP session '$broadcastId' was not found.",
                    field = "broadcastId",
                ),
            )
        val updated = existing.copy(
            title = update.title ?: existing.title,
            description = update.description ?: existing.description,
            privacy = update.privacy ?: existing.privacy,
        )
        sessions[broadcastId] = updated
        return TgkResult.Success(updated)
    }

    override suspend fun getBroadcastStatus(
        accountId: String,
        broadcastId: String,
    ): TgkResult<PlatformBroadcastStatusSnapshot> {
        val existing = sessions[broadcastId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "RTMP_SESSION_NOT_FOUND",
                    userMessage = "Custom RTMP session '$broadcastId' was not found.",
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
        val existing = sessions[broadcastId]
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "RTMP_SESSION_NOT_FOUND",
                    userMessage = "Custom RTMP session '$broadcastId' was not found.",
                    field = "broadcastId",
                ),
            )
        val updated = existing.copy(lifecycleStatus = targetStatus)
        sessions[broadcastId] = updated
        return TgkResult.Success(updated)
    }

    override suspend fun endBroadcast(
        accountId: String,
        broadcastId: String,
    ): TgkResult<PlatformBroadcast> =
        transitionBroadcast(accountId, broadcastId, BroadcastLifecycleStatus.COMPLETE)

    private fun CustomRtmpProfile.toPlatformAccount(): PlatformAccount = PlatformAccount(
        accountId = profileId,
        platform = DestinationPlatform.CUSTOM_RTMP,
        displayName = displayName,
        channelOrPageId = profileId,
        handleOrUrl = serverUrl,
        grantedScopes = setOf(if (useTls) "rtmps" else "rtmp"),
        authStatus = AccountAuthStatus.AUTHORIZED,
        keystoreAlias = keystoreAlias,
    )
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CustomRtmpPlatformBindingsModule {
    @Binds
    @IntoSet
    abstract fun bindCustomRtmpPlatformAdapter(
        impl: CustomRtmpPlatformAdapter,
    ): PlatformAdapter
}
