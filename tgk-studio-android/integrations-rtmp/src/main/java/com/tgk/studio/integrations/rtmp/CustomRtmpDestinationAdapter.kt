package com.tgk.studio.integrations.rtmp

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
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Custom RTMP / RTMPS DestinationAdapter supporting arbitrary self-hosted or third-party
 * ingest servers in Landscape 16:9, Portrait 9:16, or custom resolutions.
 */
@Singleton
class CustomRtmpDestinationAdapter @Inject constructor() : DestinationAdapter {

    override val adapterKey: String = ADAPTER_KEY
    override val platform: DestinationPlatform = DestinationPlatform.CUSTOM_RTMP
    override val displayName: String = "Custom RTMP / RTMPS"

    override fun supportsOrientation(orientation: OutputOrientation): Boolean = true
    override fun recommendedMaxBitrateBps(): Int = MAX_BITRATE_BPS
    override fun recommendedMaxFps(): Int = MAX_FPS

    override fun validateConfiguration(config: OutputDestinationConfig): TgkResult<Unit> {
        return when (val parsed = RtmpEndpointParser.parse(config.ingestUrl)) {
            is TgkResult.Failure -> parsed
            is TgkResult.Success -> TgkResult.Success(Unit)
        }
    }

    override suspend fun resolveIngestTarget(
        config: OutputDestinationConfig,
        decryptedStreamKey: String,
    ): TgkResult<ResolvedIngestTarget> {
        val parsed = when (val res = RtmpEndpointParser.parse(config.ingestUrl)) {
            is TgkResult.Failure -> return res
            is TgkResult.Success -> res.data
        }

        val trimmedKey = decryptedStreamKey.trim()
        if (trimmedKey.isBlank()) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "RTMP_EMPTY_STREAM_KEY",
                    userMessage = "Stream key for '${config.displayName}' must not be empty.",
                    field = "streamKey",
                ),
            )
        }

        return TgkResult.Success(
            ResolvedIngestTarget(
                ingestUrl = config.ingestUrl.trim(),
                streamKey = trimmedKey,
                host = parsed.host,
                port = parsed.port,
                useTls = parsed.useTls,
                platformMetadata = mapOf(
                    "platform" to "custom_rtmp",
                    "appPath" to parsed.appPath,
                ),
            ),
        )
    }

    companion object {
        const val ADAPTER_KEY = "custom_rtmp"
        const val MAX_BITRATE_BPS = 35_000_000
        const val MAX_FPS = 60
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CustomRtmpAdapterModule {
    @Binds
    @IntoSet
    abstract fun bindCustomRtmpDestinationAdapter(
        impl: CustomRtmpDestinationAdapter,
    ): DestinationAdapter
}
