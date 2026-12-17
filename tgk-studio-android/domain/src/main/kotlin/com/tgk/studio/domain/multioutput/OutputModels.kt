package com.tgk.studio.domain.multioutput

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.streaming.ReconnectPolicy
import kotlinx.serialization.Serializable

/* ───────────────────── LOW LATENCY MODE TYPES ───────────────────── */

@Serializable
enum class LowLatencyMode {
    OFF,
    LL_HLS,
    SRT,
}

@Serializable
data class SrtConfig(
    val mode: SrtMode = SrtMode.CALLER,
    val host: String = "",
    val port: Int = 5000,
    val latencyMs: Int = 120,
    val passphrase: String? = null,
    val streamId: String? = null,
)

@Serializable
enum class SrtMode {
    CALLER,
    LISTENER,
    RENDEZVOUS,
}

@Serializable
data class LlHlsConfig(
    val segmentDurationSec: Int = 2,
    val targetLatencyMs: Int = 3000,
    val partDurationMs: Int = 200,
    val playlistType: LlHlsPlaylistType = LlHlsPlaylistType.EVENT,
    val hlsVersion: Int = 8,
)

@Serializable
enum class LlHlsPlaylistType {
    EVENT,
    VOD,
}

@Serializable
data class LowLatencyConfig(
    val mode: LowLatencyMode = LowLatencyMode.OFF,
    val srt: SrtConfig? = null,
    val llHls: LlHlsConfig? = null,
    val fallbackToRtmp: Boolean = true,
    val rtmpUrl: String = "",
)

@Serializable
enum class DestinationPlatform {
    YOUTUBE,
    FACEBOOK_LIVE,
    CUSTOM_RTMP,
    CUSTOM_ADAPTER,
}

@Serializable
enum class OutputOrientation {
    LANDSCAPE_16_9,
    PORTRAIT_9_16,
    CUSTOM,
}

@Serializable
data class OutputResolution(
    val width: Int,
    val height: Int,
) {
    val pixelCount: Long
        get() = width.toLong() * height.toLong()

    val aspectRatio: Double
        get() = if (height == 0) 0.0 else width.toDouble() / height.toDouble()

    fun validate(): TgkResult<OutputResolution> {
        if (width < MIN_DIMENSION || height < MIN_DIMENSION) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "RESOLUTION_TOO_SMALL",
                    userMessage = "Resolution ${width}x${height} must be at least ${MIN_DIMENSION}x${MIN_DIMENSION}.",
                    field = "resolution",
                ),
            )
        }
        if (width > MAX_DIMENSION || height > MAX_DIMENSION) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "RESOLUTION_TOO_LARGE",
                    userMessage = "Resolution ${width}x${height} exceeds maximum supported ${MAX_DIMENSION}px dimension.",
                    field = "resolution",
                ),
            )
        }
        if (width % 2 != 0 || height % 2 != 0) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "RESOLUTION_ODD_DIMENSION",
                    userMessage = "Hardware video encoders require even width and height (got ${width}x${height}).",
                    field = "resolution",
                ),
            )
        }
        return TgkResult.Success(this)
    }

    companion object {
        const val MIN_DIMENSION = 256
        const val MAX_DIMENSION = 3840

        val SD_540P_LANDSCAPE = OutputResolution(960, 540)
        val HD_720P_LANDSCAPE = OutputResolution(1280, 720)
        val FHD_1080P_LANDSCAPE = OutputResolution(1920, 1080)

        val SD_540P_PORTRAIT = OutputResolution(540, 960)
        val HD_720P_PORTRAIT = OutputResolution(720, 1280)
        val FHD_1080P_PORTRAIT = OutputResolution(1080, 1920)

        fun defaultFor(orientation: OutputOrientation): OutputResolution = when (orientation) {
            OutputOrientation.LANDSCAPE_16_9 -> HD_720P_LANDSCAPE
            OutputOrientation.PORTRAIT_9_16 -> HD_720P_PORTRAIT
            OutputOrientation.CUSTOM -> HD_720P_LANDSCAPE
        }
    }
}

@Serializable
data class OutputEncodingProfile(
    val orientation: OutputOrientation = OutputOrientation.LANDSCAPE_16_9,
    val resolution: OutputResolution = OutputResolution.defaultFor(orientation),
    val fps: Int = 30,
    val videoBitrateBps: Int = 4_500_000,
    val audioBitrateBps: Int = 128_000,
    val keyframeIntervalSeconds: Int = 2,
    val allowSoftwareFallback: Boolean = false,
) {
    val totalBitrateBps: Long
        get() = videoBitrateBps.toLong() + audioBitrateBps.toLong()

    /**
     * Canonical compatibility key used by EncoderProfileManager.
     * Any destinations producing the identical signature share ONE MediaCodec video encoder
     * and receive fanned-out encoded packets with zero duplicate video encoding.
     */
    fun compatibilitySignature(): String =
        "${orientation.name}:${resolution.width}x${resolution.height}@${fps}fps:" +
            "v${videoBitrateBps}:a${audioBitrateBps}:kf${keyframeIntervalSeconds}"

    fun validate(): TgkResult<OutputEncodingProfile> {
        val resCheck = resolution.validate()
        if (resCheck is TgkResult.Failure) return resCheck

        if (orientation == OutputOrientation.LANDSCAPE_16_9 && resolution.width <= resolution.height) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "ORIENTATION_MISMATCH",
                    userMessage = "Landscape 16:9 requires width > height (got ${resolution.width}x${resolution.height}).",
                    field = "orientation",
                ),
            )
        }
        if (orientation == OutputOrientation.PORTRAIT_9_16 && resolution.height <= resolution.width) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "ORIENTATION_MISMATCH",
                    userMessage = "Portrait 9:16 requires height > width (got ${resolution.width}x${resolution.height}).",
                    field = "orientation",
                ),
            )
        }
        if (fps !in 15..60) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "INVALID_FPS",
                    userMessage = "Frame rate must be between 15 and 60 FPS (got $fps).",
                    field = "fps",
                ),
            )
        }
        if (videoBitrateBps !in 500_000..51_000_000) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "INVALID_VIDEO_BITRATE",
                    userMessage = "Video bitrate must be between 500 kbps and 51,000 kbps.",
                    field = "videoBitrateBps",
                ),
            )
        }
        if (audioBitrateBps !in 64_000..320_000) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "INVALID_AUDIO_BITRATE",
                    userMessage = "Audio bitrate must be between 64 kbps and 320 kbps.",
                    field = "audioBitrateBps",
                ),
            )
        }
        if (keyframeIntervalSeconds !in 1..4) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "INVALID_KEYFRAME_INTERVAL",
                    userMessage = "Keyframe interval must be between 1 and 4 seconds.",
                    field = "keyframeIntervalSeconds",
                ),
            )
        }
        return TgkResult.Success(this)
    }
}

@Serializable
data class OutputDestinationConfig(
    val id: String,
    val displayName: String,
    val platform: DestinationPlatform,
    val adapterKey: String,
    val accountOrPageId: String,
    val ingestUrl: String,
    val keystoreSecretAlias: String,
    val encryptedStreamKey: String,
    val profile: OutputEncodingProfile = OutputEncodingProfile(),
    val selectedForBatchStart: Boolean = true,
    val reconnectPolicy: ReconnectPolicy = ReconnectPolicy(),
    val lowLatencyConfig: LowLatencyConfig = LowLatencyConfig(),
)

sealed interface OutputConnectionStatus {
    data object Idle : OutputConnectionStatus
    data class Starting(val sharedPipelineId: String) : OutputConnectionStatus
    data class Connecting(
        val endpointHost: String,
        val attempt: Int,
        val sharedPipelineId: String,
    ) : OutputConnectionStatus

    data class Live(
        val endpointHost: String,
        val sharedPipelineId: String,
        val encoderName: String,
        val isHardwareAccelerated: Boolean,
        val startedAtEpochMs: Long,
    ) : OutputConnectionStatus

    data class Reconnecting(
        val endpointHost: String,
        val sharedPipelineId: String,
        val attempt: Int,
        val maxAttempts: Int,
        val nextRetryDelayMs: Long,
        val reason: String,
    ) : OutputConnectionStatus

    data object Stopping : OutputConnectionStatus

    data class Failed(
        val error: TgkError,
        val canRetry: Boolean,
        val consecutiveFailures: Int,
    ) : OutputConnectionStatus

    data class Ended(
        val endedAtEpochMs: Long,
        val reason: String,
    ) : OutputConnectionStatus
}

data class OutputTelemetrySnapshot(
    val outputId: String,
    val sharedPipelineId: String? = null,
    val encoderName: String? = null,
    val isHardwareAccelerated: Boolean = false,
    val framesSent: Long = 0L,
    val videoPacketsSent: Long = 0L,
    val audioPacketsSent: Long = 0L,
    val droppedFrames: Long = 0L,
    val totalBytesSent: Long = 0L,
    val currentBandwidthBps: Long = 0L,
    val targetBitrateBps: Long = 0L,
    val lastPacketAtEpochMs: Long = 0L,
) {
    val dropRatePercent: Double
        get() {
            val total = framesSent + droppedFrames
            if (total <= 0L) return 0.0
            return (droppedFrames.toDouble() / total.toDouble()) * 100.0
        }
}

data class SharedEncoderPipelineInfo(
    val pipelineId: String,
    val profile: OutputEncodingProfile,
    val encoderName: String,
    val isHardwareAccelerated: Boolean,
    val subscriberOutputIds: Set<String>,
)

@Serializable
enum class SuggestionSeverity {
    INFO,
    WARNING,
    CRITICAL,
}

data class AdaptiveQualitySuggestion(
    val id: String,
    val severity: SuggestionSeverity,
    val reasonCode: String,
    val message: String,
    val targetOutputId: String? = null,
    val targetPipelineId: String? = null,
    val recommendedProfile: OutputEncodingProfile? = null,
    val mergeIntoPipelineId: String? = null,
)

@Serializable
enum class DynamicCapacityLevel {
    OPTIMAL,
    MODERATE,
    HIGH_LOAD,
    OVERLOADED,
}

data class HardwareCapacitySnapshot(
    val maxHardwareVideoEncoders: Int,
    val activeHardwareVideoEncoders: Int,
    val maxSupportedWidth: Int,
    val maxSupportedHeight: Int,
    val maxSupportedBitrateBps: Int,
    val estimatedUploadBandwidthBps: Long,
    val aggregateTargetBitrateBps: Long,
    val aggregateMeasuredBandwidthBps: Long,
    val thermalHeadroomPercent: Int = 100,
    val totalDroppedFrames: Long = 0L,
    val encoderUtilizationPercent: Int = 0,
    val bandwidthUtilizationPercent: Int = 0,
    val capacityLevel: DynamicCapacityLevel = DynamicCapacityLevel.OPTIMAL,
    val overloadWarning: String? = null,
) {
    val availableHardwareVideoEncoders: Int
        get() = (maxHardwareVideoEncoders - activeHardwareVideoEncoders).coerceAtLeast(0)

    val isHardwareEncoderLimitReached: Boolean
        get() = activeHardwareVideoEncoders >= maxHardwareVideoEncoders
}

data class MultiOutputEngineSnapshot(
    val isMasterCaptureActive: Boolean = false,
    val landscapeSceneId: String? = null,
    val portraitSceneId: String? = null,
    val destinations: List<OutputDestinationConfig> = emptyList(),
    val statuses: Map<String, OutputConnectionStatus> = emptyMap(),
    val telemetry: Map<String, OutputTelemetrySnapshot> = emptyMap(),
    val activePipelines: List<SharedEncoderPipelineInfo> = emptyList(),
    val capacity: HardwareCapacitySnapshot = HardwareCapacitySnapshot(
        maxHardwareVideoEncoders = 1,
        activeHardwareVideoEncoders = 0,
        maxSupportedWidth = 1920,
        maxSupportedHeight = 1080,
        maxSupportedBitrateBps = 20_000_000,
        estimatedUploadBandwidthBps = 20_000_000L,
        aggregateTargetBitrateBps = 0L,
        aggregateMeasuredBandwidthBps = 0L,
    ),
    val suggestions: List<AdaptiveQualitySuggestion> = emptyList(),
)

/**
 * Pure domain media packet representation shared across encoding and transport boundaries
 * without coupling :domain to Android MediaCodec classes.
 */
data class EncodedMediaPacket(
    val mediaType: PacketMediaType,
    val data: ByteArray,
    val presentationTimeUs: Long,
    val isKeyFrame: Boolean,
    val isCodecConfig: Boolean,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncodedMediaPacket) return false
        return mediaType == other.mediaType &&
            presentationTimeUs == other.presentationTimeUs &&
            isKeyFrame == other.isKeyFrame &&
            isCodecConfig == other.isCodecConfig &&
            data.contentEquals(other.data)
    }

    override fun hashCode(): Int {
        var result = mediaType.hashCode()
        result = 31 * result + data.contentHashCode()
        result = 31 * result + presentationTimeUs.hashCode()
        result = 31 * result + isKeyFrame.hashCode()
        result = 31 * result + isCodecConfig.hashCode()
        return result
    }
}

enum class PacketMediaType {
    VIDEO_AVC,
    AUDIO_AAC,
}
