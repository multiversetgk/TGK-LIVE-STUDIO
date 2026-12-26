package com.tgk.studio.domain.multioutput

import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Pure domain contract for TGK STUDIO's Dynamic Multi-Output Engine.
 * Consumed by :feature-multistream Jetpack Compose UI without coupling UI to
 * MediaCodec, OpenGL ES, or RTMP transport internals.
 */
interface MultiOutputEngine {
    val snapshot: StateFlow<MultiOutputEngineSnapshot>

    suspend fun addDestination(config: OutputDestinationConfig): TgkResult<OutputDestinationConfig>
    suspend fun removeDestination(outputId: String): TgkResult<Unit>
    suspend fun updateDestinationProfile(
        outputId: String,
        profile: OutputEncodingProfile,
    ): TgkResult<OutputDestinationConfig>

    suspend fun setDestinationSelected(outputId: String, selected: Boolean): TgkResult<Unit>

    suspend fun startOutput(outputId: String): TgkResult<Unit>
    suspend fun stopOutput(outputId: String, reason: String = "user_requested"): TgkResult<Unit>
    suspend fun startAllSelected(): Map<String, TgkResult<Unit>>
    suspend fun stopAllOutputs(reason: String = "user_requested"): TgkResult<Unit>
    suspend fun retryFailedOutput(outputId: String): TgkResult<Unit>

    /** Chooses camera/screen for the shared master capture (applies live if already streaming). */
    suspend fun selectVideoSource(
        source: com.tgk.studio.domain.streaming.VideoSourceKind,
    ): TgkResult<Unit> = TgkResult.Success(Unit)

    suspend fun assignOrientationScenes(
        landscapeSceneId: String?,
        portraitSceneId: String?,
    ) {}

    suspend fun applyAdaptiveSuggestion(suggestion: AdaptiveQualitySuggestion): TgkResult<Unit>

    /** Scales the video bitrate of every running encoder to [percent] (20..100) of its profile, without restarting. */
    suspend fun setLiveBitrateScalePercent(percent: Int) {}

    /** Upper limit (percent of the chosen bitrate) set by heat / low-battery protection; the lower of this and the live scale wins. */
    suspend fun setProtectionBitrateCapPercent(percent: Int) {}
    suspend fun release()
}
