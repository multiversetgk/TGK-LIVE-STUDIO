package com.tgk.studio.core.media

import com.tgk.studio.domain.model.OrientationProfile
import kotlinx.coroutines.flow.StateFlow

/**
 * UI-independent contract for native Android CameraX, MediaProjection, EGL compositor,
 * and MediaCodec H.264/HEVC pipelines. Concrete implementations will live exclusively in :core-media.
 */
enum class VideoPipelineState {
    IDLE,
    PREPARING,
    RUNNING,
    STOPPING,
    ERROR,
}

data class VideoEncoderProfile(
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrateBps: Int,
    val keyframeIntervalSeconds: Int = 2,
    val orientation: OrientationProfile,
)

interface VideoEngineContract {
    val pipelineState: StateFlow<VideoPipelineState>
}
