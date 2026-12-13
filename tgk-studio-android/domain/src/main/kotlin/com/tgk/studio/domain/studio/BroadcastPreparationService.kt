package com.tgk.studio.domain.studio

import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class BroadcastStreamingMode(
    val displayName: String,
    val subtitle: String,
) {
    CAMERA(
        displayName = "Camera Live",
        subtitle = "Front or rear CameraX feed with real-time OpenGL ES composition",
    ),
    SCREEN_GAME(
        displayName = "Screen / Game Live",
        subtitle = "Android MediaProjection gameplay & screen capture with optional internal audio",
    ),
    VTUBER(
        displayName = "VTuber Live",
        subtitle = "Real-time facial landmark avatar tracking rendered onto OpenGL ES canvas",
    ),
    EXTERNAL_VIDEO(
        displayName = "External Video Source",
        subtitle = "USB-C UVC / HDMI capture card input where Android USB host hardware permits",
    ),
}

enum class BroadcastOrientationMode(
    val displayName: String,
    val requiredEncoderPipelines: Int,
) {
    PORTRAIT_9_16("Portrait 9:16", 1),
    LANDSCAPE_16_9("Landscape 16:9", 1),
    DUAL_INDEPENDENT("Independent Dual 16:9 + 9:16", 2),
}

enum class BroadcastEncoderChoice(val label: String, val mimeType: String) {
    HARDWARE_H264_AVC("Hardware H.264 AVC (MediaCodec)", "video/avc"),
    HARDWARE_H265_HEVC("Hardware H.265 HEVC (MediaCodec)", "video/hevc"),
}

enum class BroadcastPrivacy(val label: String) {
    PUBLIC("Public"),
    UNLISTED("Unlisted"),
    PRIVATE("Private"),
}

enum class BroadcastCategory(val label: String) {
    GAMING("Gaming"),
    TECHNOLOGY("Science & Technology"),
    MUSIC("Music"),
    EDUCATION("Education"),
    ENTERTAINMENT("Entertainment"),
    PEOPLE_AND_BLOGS("People & Blogs"),
}

enum class BroadcastPrepStep(val stepNumber: Int, val title: String) {
    STREAMING_MODE(1, "Streaming Mode"),
    DESTINATIONS(2, "Destinations"),
    ORIENTATION(3, "Orientation"),
    VIDEO(4, "Video Profile"),
    AUDIO(5, "Audio Routing"),
    METADATA(6, "Title & Metadata"),
    PREVIEW_CONFIRM(7, "Preview & Confirm");

    companion object {
        fun fromNumber(number: Int): BroadcastPrepStep =
            entries.firstOrNull { it.stepNumber == number } ?: STREAMING_MODE
    }
}

data class RecentStreamSession(
    val id: String,
    val title: String,
    val mode: BroadcastStreamingMode,
    val destinationsSummary: String,
    val durationLabel: String,
    val statusLabel: String,
)

data class BroadcastPreparationDraft(
    val currentStep: BroadcastPrepStep = BroadcastPrepStep.STREAMING_MODE,
    val streamingMode: BroadcastStreamingMode = BroadcastStreamingMode.CAMERA,
    val externalVideoAvailable: Boolean = false,
    /** Bumped each time the Home screen asks for a mode, so the Live screen applies the source once per request. */
    val launchNonce: Int = 0,
    val vtuberAvatarPreset: String = "TGK Cyber Rig (2D Mesh)",
    val selectedDestinationIds: Set<String> = emptySet(),
    val orientationMode: BroadcastOrientationMode = BroadcastOrientationMode.LANDSCAPE_16_9,
    val resolution: OutputResolution = OutputResolution.FHD_1080P_LANDSCAPE,
    val fps: Int = 60,
    val bitrateKbps: Int = 6000,
    val encoderChoice: BroadcastEncoderChoice = BroadcastEncoderChoice.HARDWARE_H264_AVC,
    val enableMicrophone: Boolean = true,
    val enableInternalDeviceAudio: Boolean = false,
    val enableExternalAudio: Boolean = false,
    val mixBusesActive: Boolean = true,
    val micGainPercent: Int = 100,
    val internalAudioGainPercent: Int = 85,
    val streamTitle: String = "",
    val streamDescription: String = "",
    val thumbnailLabel: String = "Auto Frame Capture (16:9)",
    val category: BroadcastCategory = BroadcastCategory.GAMING,
    val privacy: BroadcastPrivacy = BroadcastPrivacy.PUBLIC,
    val validationError: String? = null,
    val confirmedForLiveStudio: Boolean = false,
    val recentSessions: List<RecentStreamSession> = emptyList(),
)

data class StepValidationResult(
    val isValid: Boolean,
    val errorMessage: String? = null,
)

/**
 * Shared Clean Architecture domain state holder for the 7-Step Broadcast Preparation Wizard.
 * Used by Home shortcuts (Camera / Screen / VTuber), BroadcastPrepViewModel, and LiveStudioViewModel.
 */
class BroadcastPreparationService {

    private val _draft = MutableStateFlow(BroadcastPreparationDraft())
    val draft: StateFlow<BroadcastPreparationDraft> = _draft.asStateFlow()

    fun startWizardWithMode(mode: BroadcastStreamingMode) {
        val defaultOrientation = when (mode) {
            BroadcastStreamingMode.VTUBER -> BroadcastOrientationMode.PORTRAIT_9_16
            else -> BroadcastOrientationMode.LANDSCAPE_16_9
        }
        val defaultResolution = when (defaultOrientation) {
            BroadcastOrientationMode.PORTRAIT_9_16 -> OutputResolution.FHD_1080P_PORTRAIT
            else -> OutputResolution.FHD_1080P_LANDSCAPE
        }
        _draft.update {
            it.copy(
                currentStep = BroadcastPrepStep.STREAMING_MODE,
                streamingMode = mode,
                launchNonce = it.launchNonce + 1,
                orientationMode = defaultOrientation,
                resolution = defaultResolution,
                enableInternalDeviceAudio = mode == BroadcastStreamingMode.SCREEN_GAME,
                validationError = null,
                confirmedForLiveStudio = false,
            )
        }
    }

    fun selectStreamingMode(mode: BroadcastStreamingMode) {
        if (mode == BroadcastStreamingMode.EXTERNAL_VIDEO && !_draft.value.externalVideoAvailable) {
            _draft.update {
                it.copy(
                    validationError = "No USB-C UVC / HDMI capture device detected. Connect a supported UVC adapter to enable External Video Source.",
                )
            }
            return
        }
        _draft.update {
            it.copy(
                streamingMode = mode,
                enableInternalDeviceAudio = mode == BroadcastStreamingMode.SCREEN_GAME || it.enableInternalDeviceAudio,
                validationError = null,
            )
        }
    }

    fun setExternalVideoHardwareAvailability(available: Boolean) {
        _draft.update { it.copy(externalVideoAvailable = available) }
    }

    fun selectVtuberAvatarPreset(preset: String) {
        _draft.update { it.copy(vtuberAvatarPreset = preset) }
    }

    fun setSelectedDestinations(ids: Set<String>) {
        _draft.update { it.copy(selectedDestinationIds = ids, validationError = null) }
    }

    fun toggleDestination(destinationId: String) {
        _draft.update { state ->
            val updated = if (destinationId in state.selectedDestinationIds) {
                state.selectedDestinationIds - destinationId
            } else {
                state.selectedDestinationIds + destinationId
            }
            state.copy(selectedDestinationIds = updated, validationError = null)
        }
    }

    fun selectOrientationMode(mode: BroadcastOrientationMode, maxHardwareEncoders: Int) {
        if (mode == BroadcastOrientationMode.DUAL_INDEPENDENT && maxHardwareEncoders < 2) {
            _draft.update {
                it.copy(
                    validationError = "Independent Dual 16:9 + 9:16 requires at least 2 hardware MediaCodec encoders (device supports $maxHardwareEncoders).",
                )
            }
            return
        }
        val mappedOrientation = if (mode == BroadcastOrientationMode.PORTRAIT_9_16) {
            OutputOrientation.PORTRAIT_9_16
        } else {
            OutputOrientation.LANDSCAPE_16_9
        }
        _draft.update {
            it.copy(
                orientationMode = mode,
                resolution = OutputResolution.defaultFor(mappedOrientation),
                validationError = null,
            )
        }
    }

    fun updateVideoSettings(
        resolution: OutputResolution? = null,
        fps: Int? = null,
        bitrateKbps: Int? = null,
        encoderChoice: BroadcastEncoderChoice? = null,
    ) {
        _draft.update { state ->
            state.copy(
                resolution = resolution ?: state.resolution,
                fps = (fps ?: state.fps).coerceIn(24, 60),
                bitrateKbps = (bitrateKbps ?: state.bitrateKbps).coerceIn(1500, 12000),
                encoderChoice = encoderChoice ?: state.encoderChoice,
                validationError = null,
            )
        }
    }

    fun updateAudioSettings(
        enableMicrophone: Boolean? = null,
        enableInternalDeviceAudio: Boolean? = null,
        enableExternalAudio: Boolean? = null,
        mixBusesActive: Boolean? = null,
        micGainPercent: Int? = null,
        internalAudioGainPercent: Int? = null,
    ) {
        _draft.update { state ->
            state.copy(
                enableMicrophone = enableMicrophone ?: state.enableMicrophone,
                enableInternalDeviceAudio = enableInternalDeviceAudio ?: state.enableInternalDeviceAudio,
                enableExternalAudio = enableExternalAudio ?: state.enableExternalAudio,
                mixBusesActive = mixBusesActive ?: state.mixBusesActive,
                micGainPercent = (micGainPercent ?: state.micGainPercent).coerceIn(0, 150),
                internalAudioGainPercent = (internalAudioGainPercent ?: state.internalAudioGainPercent).coerceIn(0, 150),
                validationError = null,
            )
        }
    }

    fun updateMetadata(
        title: String? = null,
        description: String? = null,
        thumbnailLabel: String? = null,
        category: BroadcastCategory? = null,
        privacy: BroadcastPrivacy? = null,
    ) {
        _draft.update { state ->
            state.copy(
                streamTitle = title?.take(100) ?: state.streamTitle,
                streamDescription = description?.take(500) ?: state.streamDescription,
                thumbnailLabel = thumbnailLabel ?: state.thumbnailLabel,
                category = category ?: state.category,
                privacy = privacy ?: state.privacy,
                validationError = null,
            )
        }
    }

    fun validateStep(
        step: BroadcastPrepStep,
        availableDestinationCount: Int,
        maxHardwareEncoders: Int,
    ): StepValidationResult {
        val state = _draft.value
        return when (step) {
            BroadcastPrepStep.STREAMING_MODE -> {
                if (state.streamingMode == BroadcastStreamingMode.EXTERNAL_VIDEO && !state.externalVideoAvailable) {
                    StepValidationResult(false, "Connect a supported USB-C UVC / HDMI capture device before continuing.")
                } else {
                    StepValidationResult(true)
                }
            }
            BroadcastPrepStep.DESTINATIONS -> {
                if (availableDestinationCount > 0 && state.selectedDestinationIds.isEmpty()) {
                    StepValidationResult(false, "Select at least one YouTube, Facebook Page, or Custom RTMP destination.")
                } else {
                    StepValidationResult(true)
                }
            }
            BroadcastPrepStep.ORIENTATION -> {
                if (state.orientationMode.requiredEncoderPipelines > maxHardwareEncoders) {
                    StepValidationResult(
                        false,
                        "Selected orientation requires ${state.orientationMode.requiredEncoderPipelines} hardware encoders, exceeding device limit ($maxHardwareEncoders).",
                    )
                } else {
                    StepValidationResult(true)
                }
            }
            BroadcastPrepStep.VIDEO -> {
                if (state.bitrateKbps < 1500) {
                    StepValidationResult(false, "Video bitrate must be at least 1500 kbps.")
                } else {
                    StepValidationResult(true)
                }
            }
            BroadcastPrepStep.AUDIO -> {
                if (!state.enableMicrophone && !state.enableInternalDeviceAudio && !state.enableExternalAudio) {
                    StepValidationResult(false, "Enable at least one audio input source (Microphone, Internal, or External).")
                } else {
                    StepValidationResult(true)
                }
            }
            BroadcastPrepStep.METADATA -> {
                if (state.streamTitle.trim().length < 3) {
                    StepValidationResult(false, "Enter a broadcast title of at least 3 characters.")
                } else {
                    StepValidationResult(true)
                }
            }
            BroadcastPrepStep.PREVIEW_CONFIRM -> {
                if (state.streamTitle.trim().length < 3) {
                    StepValidationResult(false, "Complete Step 6 stream title before entering Live Studio.")
                } else {
                    StepValidationResult(true)
                }
            }
        }
    }

    fun nextStep(availableDestinationCount: Int, maxHardwareEncoders: Int): Boolean {
        val current = _draft.value.currentStep
        val check = validateStep(current, availableDestinationCount, maxHardwareEncoders)
        if (!check.isValid) {
            _draft.update { it.copy(validationError = check.errorMessage) }
            return false
        }
        val nextNumber = (current.stepNumber + 1).coerceAtMost(7)
        _draft.update {
            it.copy(
                currentStep = BroadcastPrepStep.fromNumber(nextNumber),
                validationError = null,
            )
        }
        return true
    }

    fun previousStep() {
        val prevNumber = (_draft.value.currentStep.stepNumber - 1).coerceAtLeast(1)
        _draft.update {
            it.copy(
                currentStep = BroadcastPrepStep.fromNumber(prevNumber),
                validationError = null,
            )
        }
    }

    fun jumpToStep(step: BroadcastPrepStep) {
        _draft.update { it.copy(currentStep = step, validationError = null) }
    }

    fun confirmAndEnterLiveStudio(destinationsSummary: String): Boolean {
        val title = _draft.value.streamTitle.trim()
        if (title.length < 3) {
            _draft.update { it.copy(validationError = "Enter a broadcast title before confirming.") }
            return false
        }
        val session = RecentStreamSession(
            id = "sess-${System.currentTimeMillis()}",
            title = title,
            mode = _draft.value.streamingMode,
            destinationsSummary = destinationsSummary.ifBlank { "Standby Preview" },
            durationLabel = "Prepared",
            statusLabel = "Ready in Live Studio",
        )
        _draft.update { state ->
            state.copy(
                confirmedForLiveStudio = true,
                validationError = null,
                recentSessions = (listOf(session) + state.recentSessions).take(6),
            )
        }
        return true
    }
}
