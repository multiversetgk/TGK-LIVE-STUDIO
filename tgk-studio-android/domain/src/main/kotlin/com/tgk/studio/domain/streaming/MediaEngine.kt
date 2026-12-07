package com.tgk.studio.domain.streaming

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.model.OrientationProfile
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
enum class VideoSourceKind {
    CAMERA_FRONT,
    CAMERA_BACK,
    SCREEN_CAPTURE,
}

@Serializable
data class AudioCaptureSelection(
    val enableMicrophone: Boolean = true,
    val preferredMicDeviceId: Int? = null,
    val enableInternalAudio: Boolean = false,
    val sampleRateHz: Int = 48_000,
    val channelCount: Int = 2,
    val bitrateBps: Int = 128_000,
)

@Serializable
data class VideoEncodeRequest(
    val width: Int = 1280,
    val height: Int = 720,
    val fps: Int = 30,
    val bitrateBps: Int = 4_500_000,
    val keyframeIntervalSeconds: Int = 2,
    val orientation: OrientationProfile = OrientationProfile.LANDSCAPE_16_9,
    val allowSoftwareFallback: Boolean = false,
)

@Serializable
data class BroadcastTargetSpec(
    val destinationId: String,
    val ingestUrl: String,
    val keystoreSecretAlias: String,
    val encryptedStreamKey: String,
)

@Serializable
data class ReconnectPolicy(
    val maxAttempts: Int = 5,
    val initialDelayMs: Long = 1_500L,
    val maxDelayMs: Long = 30_000L,
    val backoffMultiplier: Double = 2.0,
) {
    fun delayForAttempt(attemptNumber: Int): Long {
        if (attemptNumber <= 1) return initialDelayMs
        var delay = initialDelayMs.toDouble()
        repeat(attemptNumber - 1) {
            delay *= backoffMultiplier
        }
        return delay.toLong().coerceAtMost(maxDelayMs)
    }
}

@Serializable
data class StreamSessionConfig(
    val videoSource: VideoSourceKind,
    val videoEncode: VideoEncodeRequest,
    val audioCapture: AudioCaptureSelection,
    val target: BroadcastTargetSpec,
    val reconnectPolicy: ReconnectPolicy = ReconnectPolicy(),
)

sealed interface StreamLifecycleState {
    data object Idle : StreamLifecycleState

    data class AwaitingPermissions(
        val missingPermissions: List<String>,
        val requiresMediaProjectionConsent: Boolean,
    ) : StreamLifecycleState

    data class Preparing(
        val stage: String,
    ) : StreamLifecycleState

    data class Connecting(
        val endpointHost: String,
        val attempt: Int,
    ) : StreamLifecycleState

    data class Live(
        val endpointHost: String,
        val encoderName: String,
        val isHardwareAccelerated: Boolean,
        val startedAtEpochMs: Long,
    ) : StreamLifecycleState

    data class Reconnecting(
        val endpointHost: String,
        val attempt: Int,
        val maxAttempts: Int,
        val nextRetryDelayMs: Long,
        val reason: String,
    ) : StreamLifecycleState

    data object Stopping : StreamLifecycleState

    data class Error(
        val error: TgkError,
        val recoverable: Boolean,
    ) : StreamLifecycleState
}

data class StreamRuntimeTelemetry(
    val encodedVideoFrames: Long = 0L,
    val droppedVideoFrames: Long = 0L,
    val encodedAudioFrames: Long = 0L,
    val bytesTransmitted: Long = 0L,
    val currentBitrateBps: Long = 0L,
    val activeVideoEncoderName: String? = null,
    val activeAudioEncoderName: String? = null,
    val micRmsDbfs: Float = -96f,
    val internalAudioRmsDbfs: Float = -96f,
)

/**
 * Pure domain contract for TGK STUDIO's layered native media & streaming engine.
 * Independent capture, OpenGL ES composition, MediaCodec encoding, and RTMP/RTMPS transport
 * layers sit behind this boundary so Jetpack Compose UI never touches low-level media APIs.
 */
interface MediaEngine {
    val lifecycleState: StateFlow<StreamLifecycleState>
    val telemetry: StateFlow<StreamRuntimeTelemetry>

    suspend fun startSession(config: StreamSessionConfig): TgkResult<Unit>
    suspend fun switchVideoSource(source: VideoSourceKind): TgkResult<Unit>
    suspend fun stopSession(reason: String = "user_requested"): TgkResult<Unit>
    suspend fun release()
}
