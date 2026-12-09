package com.tgk.studio.domain.ux

import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.studio.BroadcastEncoderChoice
import com.tgk.studio.domain.studio.BroadcastOrientationMode
import com.tgk.studio.domain.studio.BroadcastStreamingMode

/**
 * Progressive-disclosure UX mode:
 * - EASY: Streamlined mobile live flow with automatic bitrate, automatic encoder selection,
 *   automatic resolution recommendation, simple microphone picker, ready-made scenes,
 *   and one-tap stream setup.
 * - PRO: Full manual bitrate, manual FPS, custom resolution, multi-output destinations,
 *   independent portrait/landscape pipelines, advanced 4-channel audio mixer, and custom overlays.
 */
enum class StudioExperienceMode(
    val displayName: String,
    val subtitle: String,
) {
    EASY(
        displayName = "Easy Mode",
        subtitle = "Auto video quality, ready-made scenes, and one-tap live setup",
    ),
    PRO(
        displayName = "Pro Mode",
        subtitle = "Manual bitrate, custom FPS, multi-platform, and advanced mixer",
    ),
}

/**
 * Streamlined 6-step TGK Studio stream setup flow.
 */
enum class EasyStreamSetupStep(
    val stepNumber: Int,
    val title: String,
    val shortLabel: String,
    val helperText: String,
) {
    CHOOSE_SOURCE(
        stepNumber = 1,
        title = "Choose Camera or Screen",
        shortLabel = "Source",
        helperText = "Pick whether viewers watch your camera or your phone screen.",
    ),
    CHOOSE_DESTINATION(
        stepNumber = 2,
        title = "Choose Streaming Destination",
        shortLabel = "Platform",
        helperText = "Select YouTube, Facebook Live, or a Custom RTMP server.",
    ),
    SELECT_MICROPHONE(
        stepNumber = 3,
        title = "Select Microphone",
        shortLabel = "Mic",
        helperText = "Pick your microphone and check that your voice is clear.",
    ),
    SELECT_QUALITY(
        stepNumber = 4,
        title = "Select Video Quality",
        shortLabel = "Quality",
        helperText = "Auto selects the smoothest resolution and bitrate for your connection.",
    ),
    PREVIEW(
        stepNumber = 5,
        title = "Preview Your Stream",
        shortLabel = "Preview",
        helperText = "Check your camera or screen, pick a ready-made scene, and enter a title.",
    ),
    START_LIVE(
        stepNumber = 6,
        title = "Start Live",
        shortLabel = "Go Live",
        helperText = "Everything is ready. Tap Start Live to begin streaming.",
    );

    fun next(): EasyStreamSetupStep = entries.getOrElse(ordinal + 1) { START_LIVE }
    fun previous(): EasyStreamSetupStep = entries.getOrElse(ordinal - 1) { CHOOSE_SOURCE }
}

enum class EasyQualityPreset(val label: String) {
    AUTO("Auto (Recommended)"),
    FULL_HD_1080("Full HD 1080p"),
    HD_720("HD 720p"),
    DATA_SAVER_540("Data Saver 540p"),
}

data class EasyQualityRecommendation(
    val preset: EasyQualityPreset,
    val resolution: OutputResolution,
    val fps: Int,
    val bitrateKbps: Int,
    val encoder: BroadcastEncoderChoice,
    val summaryLabel: String,
    val explanation: String,
)

data class OneTapSetupPlan(
    val streamingMode: BroadcastStreamingMode,
    val orientationMode: BroadcastOrientationMode,
    val recommendation: EasyQualityRecommendation,
    val enableMicrophone: Boolean,
    val enableInternalAudio: Boolean,
    val readySceneName: String,
    val targetStep: EasyStreamSetupStep,
)

object EasyAutoRecommendationEngine {

    fun recommendQuality(
        sourceMode: BroadcastStreamingMode,
        estimatedUploadMbps: Double?,
        preset: EasyQualityPreset = EasyQualityPreset.AUTO,
    ): EasyQualityRecommendation {
        val prefers60Fps = sourceMode == BroadcastStreamingMode.SCREEN_GAME

        return when (preset) {
            EasyQualityPreset.FULL_HD_1080 -> {
                val fps = if (prefers60Fps) 60 else 30
                EasyQualityRecommendation(
                    preset = preset,
                    resolution = OutputResolution.FHD_1080P_LANDSCAPE,
                    fps = fps,
                    bitrateKbps = if (fps == 60) 6000 else 4500,
                    encoder = BroadcastEncoderChoice.HARDWARE_H264_AVC,
                    summaryLabel = "Full HD 1080p · $fps FPS",
                    explanation = "Sharp 1080p clarity with universal hardware H.264 encoding.",
                )
            }
            EasyQualityPreset.HD_720 -> {
                val fps = if (prefers60Fps) 60 else 30
                EasyQualityRecommendation(
                    preset = preset,
                    resolution = OutputResolution.HD_720P_LANDSCAPE,
                    fps = fps,
                    bitrateKbps = if (fps == 60) 3500 else 2800,
                    encoder = BroadcastEncoderChoice.HARDWARE_H264_AVC,
                    summaryLabel = "HD 720p · $fps FPS",
                    explanation = "Balanced HD quality for reliable streaming on everyday Wi-Fi or 4G/5G.",
                )
            }
            EasyQualityPreset.DATA_SAVER_540 -> EasyQualityRecommendation(
                preset = preset,
                resolution = OutputResolution.SD_540P_LANDSCAPE,
                fps = 30,
                bitrateKbps = 1800,
                encoder = BroadcastEncoderChoice.HARDWARE_H264_AVC,
                summaryLabel = "Data Saver 540p · 30 FPS",
                explanation = "Saves data and prevents buffering on weak mobile networks.",
            )
            EasyQualityPreset.AUTO -> {
                val uplink = estimatedUploadMbps?.takeIf { it > 0.0 } ?: 8.0
                when {
                    uplink >= 8.0 -> {
                        val fps = if (prefers60Fps) 60 else 30
                        EasyQualityRecommendation(
                            preset = EasyQualityPreset.AUTO,
                            resolution = OutputResolution.FHD_1080P_LANDSCAPE,
                            fps = fps,
                            bitrateKbps = if (fps == 60) 5500 else 4500,
                            encoder = BroadcastEncoderChoice.HARDWARE_H264_AVC,
                            summaryLabel = "Auto · 1080p $fps FPS",
                            explanation = "Auto picked 1080p with hardware H.264 for crisp, smooth video.",
                        )
                    }
                    uplink >= 4.0 -> EasyQualityRecommendation(
                        preset = EasyQualityPreset.AUTO,
                        resolution = OutputResolution.HD_720P_LANDSCAPE,
                        fps = 30,
                        bitrateKbps = 3000,
                        encoder = BroadcastEncoderChoice.HARDWARE_H264_AVC,
                        summaryLabel = "Auto · 720p 30 FPS",
                        explanation = "Auto balanced sharpness and smoothness for your current upload speed.",
                    )
                    else -> EasyQualityRecommendation(
                        preset = EasyQualityPreset.AUTO,
                        resolution = OutputResolution.SD_540P_LANDSCAPE,
                        fps = 30,
                        bitrateKbps = 1800,
                        encoder = BroadcastEncoderChoice.HARDWARE_H264_AVC,
                        summaryLabel = "Auto · 540p 30 FPS",
                        explanation = "Auto reduced bandwidth to keep your stream online without drops.",
                    )
                }
            }
        }
    }

    fun buildOneTapPlan(
        sourceMode: BroadcastStreamingMode,
        estimatedUploadMbps: Double?,
        verticalTarget: Boolean = false,
    ): OneTapSetupPlan {
        val recommendation = recommendQuality(
            sourceMode = sourceMode,
            estimatedUploadMbps = estimatedUploadMbps,
            preset = EasyQualityPreset.AUTO,
        )
        return OneTapSetupPlan(
            streamingMode = sourceMode,
            orientationMode = if (verticalTarget) {
                BroadcastOrientationMode.PORTRAIT_9_16
            } else {
                BroadcastOrientationMode.LANDSCAPE_16_9
            },
            recommendation = recommendation,
            enableMicrophone = true,
            enableInternalAudio = sourceMode == BroadcastStreamingMode.SCREEN_GAME,
            readySceneName = when (sourceMode) {
                BroadcastStreamingMode.SCREEN_GAME -> "Screen & Gaming"
                BroadcastStreamingMode.VTUBER -> "Vertical Live (9:16)"
                else -> "Clean Camera"
            },
            targetStep = EasyStreamSetupStep.PREVIEW,
        )
    }
}
