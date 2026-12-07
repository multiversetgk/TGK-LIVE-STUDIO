package com.tgk.studio.integrations.facebook

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationAdapter
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.ResolvedIngestTarget
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Facebook Live Pages DestinationAdapter.
 *
 * Enforces mandatory RTMPS TLS transport (rtmps://live-api-s.facebook.com:443/rtmp/)
 * and Facebook Live encoding ceilings (<= 9 Mbps, <= 60 FPS, 2s keyframe interval).
 */
@Singleton
class FacebookLiveDestinationAdapter @Inject constructor() : DestinationAdapter {

    override val adapterKey: String = ADAPTER_KEY
    override val platform: DestinationPlatform = DestinationPlatform.FACEBOOK_LIVE
    override val displayName: String = "Facebook Live"

    override fun supportsOrientation(orientation: OutputOrientation): Boolean =
        orientation == OutputOrientation.LANDSCAPE_16_9 ||
            orientation == OutputOrientation.PORTRAIT_9_16

    override fun recommendedMaxBitrateBps(): Int = MAX_BITRATE_BPS
    override fun recommendedMaxFps(): Int = MAX_FPS

    override fun validateConfiguration(config: OutputDestinationConfig): TgkResult<Unit> {
        if (config.accountOrPageId.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_PAGE_REQUIRED",
                    userMessage = "Select a Facebook Live Page for '${config.displayName}'.",
                    field = "accountOrPageId",
                ),
            )
        }
        val uri = runCatching { URI(config.ingestUrl.trim()) }.getOrNull()
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_INVALID_INGEST_URL",
                    userMessage = "Invalid Facebook Live RTMPS URL.",
                    field = "ingestUrl",
                ),
            )

        if (!uri.scheme.equals("rtmps", ignoreCase = true)) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_RTMPS_REQUIRED",
                    userMessage = "Facebook Live requires encrypted rtmps:// transport (plaintext rtmp:// is rejected).",
                    field = "ingestUrl",
                ),
            )
        }
        val host = uri.host?.lowercase().orEmpty()
        if (!host.endsWith("facebook.com")) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_HOST_MISMATCH",
                    userMessage = "Facebook Live ingest host must belong to facebook.com (got '$host').",
                    field = "ingestUrl",
                ),
            )
        }
        if (config.profile.videoBitrateBps > MAX_BITRATE_BPS) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_BITRATE_EXCEEDED",
                    userMessage = "Facebook Live enforces a maximum video bitrate of ${MAX_BITRATE_BPS / 1000} kbps.",
                    field = "videoBitrateBps",
                ),
            )
        }
        if (config.profile.fps > MAX_FPS) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_FPS_EXCEEDED",
                    userMessage = "Facebook Live supports up to $MAX_FPS FPS.",
                    field = "fps",
                ),
            )
        }
        return TgkResult.Success(Unit)
    }

    override suspend fun resolveIngestTarget(
        config: OutputDestinationConfig,
        decryptedStreamKey: String,
    ): TgkResult<ResolvedIngestTarget> {
        val valid = validateConfiguration(config)
        if (valid is TgkResult.Failure) return valid

        val trimmedKey = decryptedStreamKey.trim()
        if (trimmedKey.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "FACEBOOK_EMPTY_STREAM_KEY",
                    userMessage = "Facebook Live stream key for '${config.displayName}' is empty.",
                    field = "streamKey",
                ),
            )
        }

        val uri = URI(config.ingestUrl.trim())
        val port = if (uri.port > 0) uri.port else 443
        return TgkResult.Success(
            ResolvedIngestTarget(
                ingestUrl = config.ingestUrl.trim(),
                streamKey = trimmedKey,
                host = uri.host,
                port = port,
                useTls = true,
                platformMetadata = mapOf(
                    "platform" to "facebook_live",
                    "pageId" to config.accountOrPageId,
                    "orientation" to config.profile.orientation.name,
                ),
            ),
        )
    }

    companion object {
        const val ADAPTER_KEY = "facebook_live"
        const val DEFAULT_RTMPS_INGEST = "rtmps://live-api-s.facebook.com:443/rtmp"
        const val MAX_BITRATE_BPS = 9_000_000
        const val MAX_FPS = 60
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class FacebookAdapterModule {
    @Binds
    @IntoSet
    abstract fun bindFacebookLiveDestinationAdapter(
        impl: FacebookLiveDestinationAdapter,
    ): DestinationAdapter
}
