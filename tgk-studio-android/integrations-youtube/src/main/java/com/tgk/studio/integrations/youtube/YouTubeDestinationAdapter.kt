package com.tgk.studio.integrations.youtube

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
 * Multi-channel YouTube Live DestinationAdapter.
 *
 * Supports simultaneous streaming to multiple independent YouTube channels (each identified
 * by its own OAuth account / channel ID and Android Keystore secret alias), in both
 * 16:9 Landscape and 9:16 Portrait (YouTube Shorts Live) formats.
 */
@Singleton
class YouTubeDestinationAdapter @Inject constructor() : DestinationAdapter {

    override val adapterKey: String = ADAPTER_KEY
    override val platform: DestinationPlatform = DestinationPlatform.YOUTUBE
    override val displayName: String = "YouTube Live"

    override fun supportsOrientation(orientation: OutputOrientation): Boolean =
        orientation == OutputOrientation.LANDSCAPE_16_9 ||
            orientation == OutputOrientation.PORTRAIT_9_16 ||
            orientation == OutputOrientation.CUSTOM

    override fun recommendedMaxBitrateBps(): Int = MAX_BITRATE_BPS
    override fun recommendedMaxFps(): Int = MAX_FPS

    override fun validateConfiguration(config: OutputDestinationConfig): TgkResult<Unit> {
        if (config.accountOrPageId.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_CHANNEL_REQUIRED",
                    userMessage = "Select a YouTube channel account for '${config.displayName}'.",
                    field = "accountOrPageId",
                ),
            )
        }
        val uri = runCatching { URI(config.ingestUrl.trim()) }.getOrNull()
            ?: return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_INVALID_INGEST_URL",
                    userMessage = "Invalid YouTube RTMP/RTMPS ingest URL.",
                    field = "ingestUrl",
                ),
            )
        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        if (scheme != "rtmp" && scheme != "rtmps") {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_INVALID_SCHEME",
                    userMessage = "YouTube Live ingest URL must use rtmp:// or rtmps://.",
                    field = "ingestUrl",
                ),
            )
        }
        if (!host.endsWith("youtube.com")) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_HOST_MISMATCH",
                    userMessage = "YouTube destination host must belong to youtube.com (got '$host').",
                    field = "ingestUrl",
                ),
            )
        }
        if (config.profile.videoBitrateBps > MAX_BITRATE_BPS) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_BITRATE_EXCEEDED",
                    userMessage = "YouTube Live supports up to ${MAX_BITRATE_BPS / 1000} kbps.",
                    field = "videoBitrateBps",
                ),
            )
        }
        if (config.profile.fps > MAX_FPS) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "YOUTUBE_FPS_EXCEEDED",
                    userMessage = "YouTube Live supports up to $MAX_FPS FPS.",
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
                    code = "YOUTUBE_EMPTY_STREAM_KEY",
                    userMessage = "YouTube stream key for '${config.displayName}' is empty.",
                    field = "streamKey",
                ),
            )
        }

        val uri = URI(config.ingestUrl.trim())
        val useTls = uri.scheme.equals("rtmps", ignoreCase = true)
        val port = if (uri.port > 0) uri.port else if (useTls) 443 else 1935
        return TgkResult.Success(
            ResolvedIngestTarget(
                ingestUrl = config.ingestUrl.trim(),
                streamKey = trimmedKey,
                host = uri.host,
                port = port,
                useTls = useTls,
                platformMetadata = mapOf(
                    "platform" to "youtube",
                    "channelId" to config.accountOrPageId,
                    "orientation" to config.profile.orientation.name,
                ),
            ),
        )
    }

    companion object {
        const val ADAPTER_KEY = "youtube_live"
        const val DEFAULT_PRIMARY_RTMPS_INGEST = "rtmps://a.rtmps.youtube.com:443/live2"
        const val DEFAULT_BACKUP_RTMPS_INGEST = "rtmps://b.rtmps.youtube.com:443/live2?backup=1"
        const val MAX_BITRATE_BPS = 51_000_000
        const val MAX_FPS = 60
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class YouTubeAdapterModule {
    @Binds
    @IntoSet
    abstract fun bindYouTubeDestinationAdapter(
        impl: YouTubeDestinationAdapter,
    ): DestinationAdapter
}
