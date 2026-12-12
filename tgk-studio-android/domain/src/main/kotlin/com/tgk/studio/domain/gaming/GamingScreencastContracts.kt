package com.tgk.studio.domain.gaming

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

enum class ScreencastCaptureMode {
    FULL_SCREEN,
    SELECTED_APP,
}

enum class ScreencastCompositionLayout {
    LANDSCAPE_16_9,
    PORTRAIT_9_16,
    DUAL_INDEPENDENT_9_16_AND_16_9,
}

enum class GamingPerformancePreset(
    val displayName: String,
    val targetWidth: Int,
    val targetHeight: Int,
    val targetFps: Int,
    val targetBitrateKbps: Int,
    val requiredEncoders: Int,
    val lowLatencyMode: Boolean,
) {
    BATTERY_SAVER(
        displayName = "Battery Saver",
        targetWidth = 1280,
        targetHeight = 720,
        targetFps = 30,
        targetBitrateKbps = 3000,
        requiredEncoders = 1,
        lowLatencyMode = false,
    ),
    BALANCED_60FPS(
        displayName = "Balanced 60fps",
        targetWidth = 1920,
        targetHeight = 1080,
        targetFps = 60,
        targetBitrateKbps = 6000,
        requiredEncoders = 1,
        lowLatencyMode = false,
    ),
    COMPETITIVE_ESPORTS(
        displayName = "Competitive Esports",
        targetWidth = 1920,
        targetHeight = 1080,
        targetFps = 60,
        targetBitrateKbps = 8500,
        requiredEncoders = 1,
        lowLatencyMode = true,
    ),
    DUAL_ORIENTATION_PRO(
        displayName = "Dual 16:9 + 9:16 Pro",
        targetWidth = 1920,
        targetHeight = 1080,
        targetFps = 60,
        targetBitrateKbps = 6000,
        requiredEncoders = 2,
        lowLatencyMode = true,
    ),
}

enum class StreamHealthGrade {
    STANDBY,
    EXCELLENT,
    GOOD,
    DEGRADED,
    CRITICAL,
}

enum class GamingThermalStatus {
    NOMINAL,
    MODERATE,
    SEVERE,
    CRITICAL,
}

enum class FloatingPanelTab {
    CONTROLS,
    AUDIO,
    SCENES,
    CHAT,
    OVERLAYS,
    STATS,
}

enum class FloatingPanelSnapEdge {
    LEFT,
    RIGHT,
}

enum class ScreencastFrameOutputMode {
    STANDBY,
    LIVE_GAMEPLAY,
    PRIVACY_SCENE,
    PROTECTED_CONTENT_SLATE,
}

data class PrivacyScreenConfig(
    val enabled: Boolean = false,
    val title: String = "PRIVACY SCREEN ACTIVE",
    val subtitle: String = "Captured gameplay paused · Stream stays live",
    val muteMicDuringPrivacy: Boolean = false,
    val muteInternalAudioDuringPrivacy: Boolean = true,
    val autoEngageOnProtectedContent: Boolean = true,
)

data class ScreencastAudioMixState(
    val micEnabled: Boolean = true,
    val micMuted: Boolean = false,
    val micVolume: Float = 0.85f,
    val internalAudioEnabled: Boolean = true,
    val internalAudioMuted: Boolean = false,
    val internalAudioVolume: Float = 0.78f,
    val internalAudioPolicyPermitted: Boolean = true,
    val internalAudioNotice: String? = null,
)

data class FloatingControlPanelState(
    val visible: Boolean = false,
    val expanded: Boolean = false,
    val activeTab: FloatingPanelTab = FloatingPanelTab.CONTROLS,
    val normalizedX: Float = 0.94f,
    val normalizedY: Float = 0.32f,
    val snappedEdge: FloatingPanelSnapEdge = FloatingPanelSnapEdge.RIGHT,
)

data class AndroidCaptureComplianceState(
    val apiLevel: Int = 34,
    val hasMediaProjectionConsent: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasMicrophonePermission: Boolean = false,
    val isProtectedContentDetected: Boolean = false,
    val isCapturedContentVisible: Boolean = true,
    val lastSystemNotice: String? = null,
) {
    val selectedAppCaptureSupported: Boolean
        get() = apiLevel >= ANDROID_14_API_LEVEL

    val internalAudioCaptureSupported: Boolean
        get() = apiLevel >= ANDROID_10_API_LEVEL

    companion object {
        const val ANDROID_10_API_LEVEL = 29
        const val ANDROID_14_API_LEVEL = 34
    }
}

data class GamingTelemetrySnapshot(
    val gameplayFps: Float = 0f,
    val streamFps: Float = 0f,
    val bitrateKbps: Int = 0,
    val droppedFrames: Long = 0L,
    val totalFrames: Long = 0L,
    val networkLatencyMs: Int = 0,
    val micDbfs: Float = -60f,
    val internalAudioDbfs: Float = -60f,
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val thermalStatus: GamingThermalStatus = GamingThermalStatus.NOMINAL,
    val streamHealth: StreamHealthGrade = StreamHealthGrade.STANDBY,
) {
    val droppedFramePercent: Float
        get() = if (totalFrames <= 0L) 0f else (droppedFrames.toFloat() / totalFrames.toFloat()) * 100f
}

data class GamingScreencastState(
    val isScreencastActive: Boolean = false,
    val isRecording: Boolean = false,
    val captureMode: ScreencastCaptureMode = ScreencastCaptureMode.FULL_SCREEN,
    val compositionLayout: ScreencastCompositionLayout = ScreencastCompositionLayout.LANDSCAPE_16_9,
    val preset: GamingPerformancePreset = GamingPerformancePreset.BALANCED_60FPS,
    val activeSceneId: String = "scene-gaming-main",
    val activeSceneName: String = "Gameplay Main",
    val capturedWidth: Int = 1920,
    val capturedHeight: Int = 1080,
    val privacyScreen: PrivacyScreenConfig = PrivacyScreenConfig(),
    val audioMix: ScreencastAudioMixState = ScreencastAudioMixState(),
    val floatingPanel: FloatingControlPanelState = FloatingControlPanelState(),
    val compliance: AndroidCaptureComplianceState = AndroidCaptureComplianceState(),
    val telemetry: GamingTelemetrySnapshot = GamingTelemetrySnapshot(),
) {
    val frameOutputMode: ScreencastFrameOutputMode
        get() = when {
            privacyScreen.enabled -> ScreencastFrameOutputMode.PRIVACY_SCENE
            compliance.isProtectedContentDetected && privacyScreen.autoEngageOnProtectedContent ->
                ScreencastFrameOutputMode.PROTECTED_CONTENT_SLATE
            !isScreencastActive -> ScreencastFrameOutputMode.STANDBY
            else -> ScreencastFrameOutputMode.LIVE_GAMEPLAY
        }

    val isMicEffectivelyMuted: Boolean
        get() = !audioMix.micEnabled ||
            audioMix.micMuted ||
            !compliance.hasMicrophonePermission ||
            (frameOutputMode == ScreencastFrameOutputMode.PRIVACY_SCENE && privacyScreen.muteMicDuringPrivacy)

    val isInternalAudioEffectivelyMuted: Boolean
        get() = !audioMix.internalAudioEnabled ||
            audioMix.internalAudioMuted ||
            !compliance.internalAudioCaptureSupported ||
            !audioMix.internalAudioPolicyPermitted ||
            (
                (frameOutputMode == ScreencastFrameOutputMode.PRIVACY_SCENE ||
                    frameOutputMode == ScreencastFrameOutputMode.PROTECTED_CONTENT_SLATE) &&
                    privacyScreen.muteInternalAudioDuringPrivacy
                )
}

/**
 * Pure JVM stateful coordinator for TGK STUDIO Advanced Gaming Screencast.
 *
 * Enforces Android MediaProjection consent & revocation rules, API 34+ selected-app capture
 * discovery, API 29+ internal audio capture policy, independent 9:16 + 16:9 encoder limits,
 * instant Privacy Screen frame/audio gating, movable floating control panel state, and
 * deterministic gaming telemetry stream health grading.
 */
class GamingScreencastController(
    initialApiLevel: Int = AndroidCaptureComplianceState.ANDROID_14_API_LEVEL,
) {
    private val _state = MutableStateFlow(
        GamingScreencastState(
            compliance = AndroidCaptureComplianceState(apiLevel = initialApiLevel),
            audioMix = ScreencastAudioMixState(
                internalAudioEnabled = initialApiLevel >= AndroidCaptureComplianceState.ANDROID_10_API_LEVEL,
                internalAudioPolicyPermitted = initialApiLevel >= AndroidCaptureComplianceState.ANDROID_10_API_LEVEL,
                internalAudioNotice = if (initialApiLevel < AndroidCaptureComplianceState.ANDROID_10_API_LEVEL) {
                    "Internal device audio requires Android 10 (API 29) or higher."
                } else {
                    null
                },
            ),
        ),
    )
    val state: StateFlow<GamingScreencastState> = _state.asStateFlow()

    fun selectCaptureMode(mode: ScreencastCaptureMode): TgkResult<Unit> {
        val current = _state.value
        if (mode == ScreencastCaptureMode.SELECTED_APP && !current.compliance.selectedAppCaptureSupported) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "SELECTED_APP_CAPTURE_REQUIRES_API_34",
                    userMessage = "Single-app screen capture requires Android 14 (API 34) or higher. Using Full Screen mode instead.",
                ),
            )
        }
        _state.update { it.copy(captureMode = mode) }
        return TgkResult.Success(Unit)
    }

    fun selectCompositionLayout(
        layout: ScreencastCompositionLayout,
        maxHardwareEncoders: Int,
    ): TgkResult<Unit> {
        if (layout == ScreencastCompositionLayout.DUAL_INDEPENDENT_9_16_AND_16_9 && maxHardwareEncoders < 2) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "DUAL_COMPOSITION_ENCODER_LIMIT",
                    userMessage = "Independent 9:16 and 16:9 simultaneous composition requires at least 2 hardware video encoders (available: $maxHardwareEncoders).",
                ),
            )
        }
        _state.update { it.copy(compositionLayout = layout) }
        return TgkResult.Success(Unit)
    }

    fun applyPerformancePreset(
        preset: GamingPerformancePreset,
        maxHardwareEncoders: Int,
    ): TgkResult<Unit> {
        if (preset.requiredEncoders > maxHardwareEncoders) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "PRESET_EXCEEDS_HARDWARE_ENCODERS",
                    userMessage = "${preset.displayName} requires ${preset.requiredEncoders} hardware video encoders (device supports $maxHardwareEncoders).",
                ),
            )
        }
        _state.update { current ->
            val updatedLayout = if (preset == GamingPerformancePreset.DUAL_ORIENTATION_PRO) {
                ScreencastCompositionLayout.DUAL_INDEPENDENT_9_16_AND_16_9
            } else if (current.compositionLayout == ScreencastCompositionLayout.DUAL_INDEPENDENT_9_16_AND_16_9) {
                ScreencastCompositionLayout.LANDSCAPE_16_9
            } else {
                current.compositionLayout
            }
            current.copy(
                preset = preset,
                compositionLayout = updatedLayout,
            )
        }
        return TgkResult.Success(Unit)
    }

    fun startScreencast(): TgkResult<Unit> {
        val current = _state.value
        if (!current.compliance.hasMediaProjectionConsent) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "MEDIA_PROJECTION_CONSENT_REQUIRED",
                    userMessage = "Explicit Android MediaProjection user consent is required before starting screen capture.",
                ),
            )
        }
        _state.update {
            it.copy(
                isScreencastActive = true,
                floatingPanel = it.floatingPanel.copy(
                    visible = it.compliance.hasOverlayPermission,
                ),
                compliance = it.compliance.copy(lastSystemNotice = null),
            )
        }
        return TgkResult.Success(Unit)
    }

    fun stopScreencast(reason: String = "user_stopped") {
        _state.update {
            it.copy(
                isScreencastActive = false,
                isRecording = false,
                floatingPanel = it.floatingPanel.copy(visible = false, expanded = false),
                telemetry = it.telemetry.copy(
                    gameplayFps = 0f,
                    streamFps = 0f,
                    bitrateKbps = 0,
                    streamHealth = StreamHealthGrade.STANDBY,
                ),
                compliance = it.compliance.copy(
                    hasMediaProjectionConsent = false,
                    isProtectedContentDetected = false,
                    lastSystemNotice = if (reason == "user_stopped") null else reason,
                ),
            )
        }
    }

    fun setPrivacyScreenEnabled(enabled: Boolean) {
        _state.update {
            it.copy(privacyScreen = it.privacyScreen.copy(enabled = enabled))
        }
    }

    fun updatePrivacyScreenConfig(
        title: String? = null,
        subtitle: String? = null,
        muteMicDuringPrivacy: Boolean? = null,
        muteInternalAudioDuringPrivacy: Boolean? = null,
        autoEngageOnProtectedContent: Boolean? = null,
    ) {
        _state.update { current ->
            val cfg = current.privacyScreen
            current.copy(
                privacyScreen = cfg.copy(
                    title = title?.trim()?.ifEmpty { cfg.title } ?: cfg.title,
                    subtitle = subtitle?.trim()?.ifEmpty { cfg.subtitle } ?: cfg.subtitle,
                    muteMicDuringPrivacy = muteMicDuringPrivacy ?: cfg.muteMicDuringPrivacy,
                    muteInternalAudioDuringPrivacy =
                        muteInternalAudioDuringPrivacy ?: cfg.muteInternalAudioDuringPrivacy,
                    autoEngageOnProtectedContent =
                        autoEngageOnProtectedContent ?: cfg.autoEngageOnProtectedContent,
                ),
            )
        }
    }

    fun setRecordingActive(active: Boolean): TgkResult<Unit> {
        if (active && !_state.value.isScreencastActive) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "SCREENCAST_NOT_ACTIVE",
                    userMessage = "Start MediaProjection screen capture before starting local MP4 recording.",
                    field = "recording",
                ),
            )
        }
        _state.update { it.copy(isRecording = active) }
        return TgkResult.Success(Unit)
    }

    fun setMicMuted(muted: Boolean) {
        _state.update { it.copy(audioMix = it.audioMix.copy(micMuted = muted)) }
    }

    fun setMicVolume(volume: Float) {
        _state.update { it.copy(audioMix = it.audioMix.copy(micVolume = volume.coerceIn(0f, 1.5f))) }
    }

    fun setInternalAudioMuted(muted: Boolean) {
        _state.update { it.copy(audioMix = it.audioMix.copy(internalAudioMuted = muted)) }
    }

    fun setInternalAudioVolume(volume: Float) {
        _state.update {
            it.copy(audioMix = it.audioMix.copy(internalAudioVolume = volume.coerceIn(0f, 1.5f)))
        }
    }

    fun onInternalAudioCapturePolicyResult(permitted: Boolean, reason: String? = null) {
        _state.update {
            it.copy(
                audioMix = it.audioMix.copy(
                    internalAudioPolicyPermitted = permitted,
                    internalAudioNotice = reason,
                ),
            )
        }
    }

    fun switchScene(sceneId: String, sceneName: String) {
        _state.update {
            it.copy(
                activeSceneId = sceneId,
                activeSceneName = sceneName,
            )
        }
    }

    fun setFloatingPanelVisible(visible: Boolean): TgkResult<Unit> {
        if (visible && !_state.value.compliance.hasOverlayPermission) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "OVERLAY_PERMISSION_REQUIRED",
                    userMessage = "Grant 'Display over other apps' (SYSTEM_ALERT_WINDOW) permission to show the movable floating control panel.",
                ),
            )
        }
        _state.update {
            it.copy(
                floatingPanel = it.floatingPanel.copy(
                    visible = visible,
                    expanded = if (!visible) false else it.floatingPanel.expanded,
                ),
            )
        }
        return TgkResult.Success(Unit)
    }

    fun setFloatingPanelExpanded(expanded: Boolean) {
        _state.update {
            it.copy(floatingPanel = it.floatingPanel.copy(expanded = expanded))
        }
    }

    fun selectFloatingPanelTab(tab: FloatingPanelTab) {
        _state.update {
            it.copy(
                floatingPanel = it.floatingPanel.copy(
                    expanded = true,
                    activeTab = tab,
                ),
            )
        }
    }

    fun updateFloatingPanelPosition(
        normalizedX: Float,
        normalizedY: Float,
        snapToEdge: Boolean = true,
    ) {
        val clampedX = normalizedX.coerceIn(0.04f, 0.96f)
        val clampedY = normalizedY.coerceIn(0.08f, 0.88f)
        val edge = if (clampedX < 0.5f) FloatingPanelSnapEdge.LEFT else FloatingPanelSnapEdge.RIGHT
        val finalX = if (snapToEdge) {
            if (edge == FloatingPanelSnapEdge.LEFT) 0.04f else 0.96f
        } else {
            clampedX
        }
        _state.update {
            it.copy(
                floatingPanel = it.floatingPanel.copy(
                    normalizedX = finalX,
                    normalizedY = clampedY,
                    snappedEdge = edge,
                ),
            )
        }
    }

    fun updatePermissions(
        hasMediaProjectionConsent: Boolean? = null,
        hasOverlayPermission: Boolean? = null,
        hasMicrophonePermission: Boolean? = null,
    ) {
        _state.update { current ->
            val nextProjection = hasMediaProjectionConsent ?: current.compliance.hasMediaProjectionConsent
            val nextOverlay = hasOverlayPermission ?: current.compliance.hasOverlayPermission
            val nextMic = hasMicrophonePermission ?: current.compliance.hasMicrophonePermission

            val shouldStopScreencast = current.isScreencastActive && !nextProjection
            current.copy(
                isScreencastActive = if (shouldStopScreencast) false else current.isScreencastActive,
                isRecording = if (shouldStopScreencast) false else current.isRecording,
                floatingPanel = current.floatingPanel.copy(
                    visible = if (!nextOverlay || shouldStopScreencast) false else current.floatingPanel.visible,
                    expanded = if (!nextOverlay || shouldStopScreencast) false else current.floatingPanel.expanded,
                ),
                compliance = current.compliance.copy(
                    hasMediaProjectionConsent = nextProjection,
                    hasOverlayPermission = nextOverlay,
                    hasMicrophonePermission = nextMic,
                    lastSystemNotice = when {
                        shouldStopScreencast -> "Screen capture stopped because MediaProjection consent was revoked."
                        !nextOverlay && current.floatingPanel.visible ->
                            "Floating control panel closed because Display Over Other Apps permission was revoked."
                        !nextMic && current.compliance.hasMicrophonePermission ->
                            "Microphone permission revoked; microphone capture paused."
                        else -> current.compliance.lastSystemNotice
                    },
                ),
            )
        }
    }

    fun onMediaProjectionRevoked() {
        stopScreencast(reason = "Screen capture ended by Android system or user revocation.")
    }

    fun onCapturedContentResized(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        _state.update {
            it.copy(capturedWidth = width, capturedHeight = height)
        }
    }

    fun onCapturedContentVisibilityChanged(isVisible: Boolean, protectedContentFlag: Boolean = !isVisible) {
        _state.update { current ->
            val notice = if (protectedContentFlag) {
                "Protected app window (FLAG_SECURE) detected. Android blocks protected frames; displaying Privacy Slate."
            } else {
                null
            }
            current.copy(
                compliance = current.compliance.copy(
                    isCapturedContentVisible = isVisible,
                    isProtectedContentDetected = protectedContentFlag,
                    lastSystemNotice = notice ?: current.compliance.lastSystemNotice,
                ),
            )
        }
    }

    fun updateTelemetry(
        gameplayFps: Float,
        streamFps: Float,
        bitrateKbps: Int,
        droppedFrames: Long,
        totalFrames: Long,
        networkLatencyMs: Int,
        micDbfs: Float,
        internalAudioDbfs: Float,
        batteryPercent: Int,
        isCharging: Boolean,
        thermalStatus: GamingThermalStatus,
    ) {
        val current = _state.value
        val health = evaluateStreamHealth(
            isActive = current.isScreencastActive,
            targetFps = current.preset.targetFps,
            streamFps = streamFps,
            droppedFrames = droppedFrames,
            totalFrames = totalFrames,
            networkLatencyMs = networkLatencyMs,
            thermalStatus = thermalStatus,
            batteryPercent = batteryPercent,
            isCharging = isCharging,
        )
        _state.update {
            it.copy(
                telemetry = GamingTelemetrySnapshot(
                    gameplayFps = gameplayFps.coerceAtLeast(0f),
                    streamFps = streamFps.coerceAtLeast(0f),
                    bitrateKbps = bitrateKbps.coerceAtLeast(0),
                    droppedFrames = droppedFrames.coerceAtLeast(0L),
                    totalFrames = totalFrames.coerceAtLeast(0L),
                    networkLatencyMs = networkLatencyMs.coerceAtLeast(0),
                    micDbfs = micDbfs.coerceIn(-60f, 0f),
                    internalAudioDbfs = internalAudioDbfs.coerceIn(-60f, 0f),
                    batteryPercent = batteryPercent.coerceIn(0, 100),
                    isCharging = isCharging,
                    thermalStatus = thermalStatus,
                    streamHealth = health,
                ),
            )
        }
    }

    companion object {
        fun evaluateStreamHealth(
            isActive: Boolean,
            targetFps: Int,
            streamFps: Float,
            droppedFrames: Long,
            totalFrames: Long,
            networkLatencyMs: Int,
            thermalStatus: GamingThermalStatus,
            batteryPercent: Int,
            isCharging: Boolean,
        ): StreamHealthGrade {
            if (!isActive) return StreamHealthGrade.STANDBY
            val dropRatio = if (totalFrames <= 0L) 0f else droppedFrames.toFloat() / totalFrames.toFloat()
            val fpsRatio = if (targetFps <= 0) 1f else streamFps / targetFps.toFloat()

            if (
                thermalStatus == GamingThermalStatus.CRITICAL ||
                dropRatio >= 0.08f ||
                networkLatencyMs >= 250 ||
                fpsRatio < 0.65f ||
                (!isCharging && batteryPercent <= 5)
            ) {
                return StreamHealthGrade.CRITICAL
            }
            if (
                thermalStatus == GamingThermalStatus.SEVERE ||
                dropRatio >= 0.03f ||
                networkLatencyMs >= 130 ||
                fpsRatio < 0.85f ||
                (!isCharging && batteryPercent <= 12)
            ) {
                return StreamHealthGrade.DEGRADED
            }
            if (
                thermalStatus == GamingThermalStatus.MODERATE ||
                dropRatio >= 0.01f ||
                networkLatencyMs >= 70 ||
                fpsRatio < 0.95f
            ) {
                return StreamHealthGrade.GOOD
            }
            return StreamHealthGrade.EXCELLENT
        }

        fun formatVolumePercent(volume: Float): Int = (volume.coerceIn(0f, 1.5f) * 100f).roundToInt()
    }
}
