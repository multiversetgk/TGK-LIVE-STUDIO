package com.tgk.studio.feature.livestudio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.audio.AudioMixerEngine
import com.tgk.studio.domain.audio.AudioStudioState
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.MultiOutputEngineSnapshot
import com.tgk.studio.domain.multioutput.OutputConnectionStatus
import com.tgk.studio.domain.model.OrientationProfile
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.streaming.MediaEngine
import com.tgk.studio.domain.streaming.StreamLifecycleState
import com.tgk.studio.domain.streaming.StreamRuntimeTelemetry
import com.tgk.studio.domain.streaming.VideoSourceKind
import com.tgk.studio.domain.studio.BroadcastPreparationDraft
import com.tgk.studio.domain.studio.BroadcastPreparationService
import com.tgk.studio.domain.studio.StudioOverlayService
import com.tgk.studio.domain.studio.OverlayLayerModel
import com.tgk.studio.domain.studio.StudioSceneService
import com.tgk.studio.domain.studio.SceneWorkspaceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class PreviewLayoutMode {
    DUAL_LANDSCAPE_AND_PORTRAIT,
    LANDSCAPE_ONLY,
    PORTRAIT_ONLY,
}

data class LiveStudioControlsState(
    val selectedVideoSource: VideoSourceKind = VideoSourceKind.CAMERA_BACK,
    val cameraEnabled: Boolean = true,
    val showChatPanel: Boolean = true,
    val orientation: OutputOrientation = OutputOrientation.LANDSCAPE_16_9,
    val previewLayoutMode: PreviewLayoutMode = PreviewLayoutMode.DUAL_LANDSCAPE_AND_PORTRAIT,
    val resolution: OutputResolution = OutputResolution.HD_720P_LANDSCAPE,
    val fps: Int = 30,
    val bitrateKbps: Int = 4500,
    val isLocalRecordingActive: Boolean = false,
    val statusNotice: String? = null,
)

data class LiveStudioUiState(
    val controls: LiveStudioControlsState = LiveStudioControlsState(),
    val mediaState: StreamLifecycleState = StreamLifecycleState.Idle,
    val mediaTelemetry: StreamRuntimeTelemetry = StreamRuntimeTelemetry(),
    val multiOutput: MultiOutputEngineSnapshot = MultiOutputEngineSnapshot(),
    val audio: AudioStudioState = AudioStudioState(),
    val sceneState: SceneWorkspaceState = SceneWorkspaceState(),
    val overlayLayers: List<OverlayLayerModel> = emptyList(),
    val prepDraft: BroadcastPreparationDraft = BroadcastPreparationDraft(),
) {
    val isStreamingLive: Boolean
        get() = mediaState is StreamLifecycleState.Live ||
            multiOutput.statuses.values.any { it is OutputConnectionStatus.Live }

    val totalDroppedFrames: Long
        get() = mediaTelemetry.droppedVideoFrames +
            multiOutput.telemetry.values.sumOf { it.droppedFrames }

    val networkHealthLabel: String
        get() = when {
            multiOutput.statuses.values.any { it is OutputConnectionStatus.Failed } -> "DEGRADED"
            multiOutput.statuses.values.any { it is OutputConnectionStatus.Reconnecting } -> "RECONNECTING"
            isStreamingLive -> "CONNECTED"
            else -> "STANDBY"
        }
}

@HiltViewModel
class LiveStudioViewModel @Inject constructor(
    private val mediaEngine: MediaEngine,
    private val multiOutputEngine: MultiOutputEngine,
    private val audioMixerEngine: AudioMixerEngine,
    private val sceneService: StudioSceneService,
    private val overlayService: StudioOverlayService,
    private val broadcastPrepService: BroadcastPreparationService,
) : ViewModel() {

    private val controls = MutableStateFlow(LiveStudioControlsState())

    private val mediaCombined = combine(
        controls,
        mediaEngine.lifecycleState,
        mediaEngine.telemetry,
        multiOutputEngine.snapshot,
        audioMixerEngine.state,
    ) { ctrl, mediaState, telemetry, multiSnap, audioState ->
        LiveStudioUiState(
            controls = ctrl,
            mediaState = mediaState,
            mediaTelemetry = telemetry,
            multiOutput = multiSnap,
            audio = audioState,
        )
    }

    val uiState: StateFlow<LiveStudioUiState> = combine(
        mediaCombined,
        sceneService.state,
        overlayService.layers,
        broadcastPrepService.draft,
    ) { base, scenes, overlays, prep ->
        base.copy(
            sceneState = scenes,
            overlayLayers = overlays,
            prepDraft = prep,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LiveStudioUiState(),
    )

    fun toggleCameraEnabled() {
        controls.update { it.copy(cameraEnabled = !it.cameraEnabled) }
    }

    fun flipCameraFacing() {
        val next = if (controls.value.selectedVideoSource == VideoSourceKind.CAMERA_FRONT) {
            VideoSourceKind.CAMERA_BACK
        } else {
            VideoSourceKind.CAMERA_FRONT
        }
        selectVideoSource(next)
    }

    fun toggleChatPanel() {
        controls.update { it.copy(showChatPanel = !it.showChatPanel) }
    }

    fun selectVideoSource(source: VideoSourceKind) {
        controls.update { it.copy(selectedVideoSource = source, cameraEnabled = true, statusNotice = null) }
        viewModelScope.launch {
            // Go Live runs on the multi-output engine, so that is the one that owns the capture source.
            val res = multiOutputEngine.selectVideoSource(source)
            if (res is TgkResult.Failure) {
                controls.update { it.copy(statusNotice = res.error.userMessage) }
            }
            if (uiState.value.mediaState is StreamLifecycleState.Live) mediaEngine.switchVideoSource(source)
        }
    }

    fun selectPreviewLayoutMode(mode: PreviewLayoutMode) {
        controls.update { it.copy(previewLayoutMode = mode) }
    }

    fun switchSceneLive(sceneId: String) {
        sceneService.switchActiveScene(sceneId)
        val scene = sceneService.state.value.scenes.firstOrNull { it.id == sceneId }
        if (scene != null) {
            selectOrientation(
                when (scene.orientation) {
                    OrientationProfile.PORTRAIT_9_16 -> OutputOrientation.PORTRAIT_9_16
                    OrientationProfile.LANDSCAPE_16_9 -> OutputOrientation.LANDSCAPE_16_9
                },
            )
        }
    }

    fun selectOrientation(orientation: OutputOrientation) {
        controls.update {
            it.copy(
                orientation = orientation,
                resolution = OutputResolution.defaultFor(orientation),
            )
        }
    }

    fun selectResolution(resolution: OutputResolution) {
        controls.update { it.copy(resolution = resolution) }
    }

    fun selectFps(fps: Int) {
        controls.update { it.copy(fps = fps.coerceIn(15, 60)) }
    }

    fun selectBitrateKbps(bitrateKbps: Int) {
        controls.update { it.copy(bitrateKbps = bitrateKbps.coerceIn(1000, 15000)) }
    }

    fun selectMicrophone(deviceId: String) {
        val res = audioMixerEngine.selectMicrophone(deviceId)
        if (res is TgkResult.Failure) {
            controls.update { it.copy(statusNotice = res.error.userMessage) }
        }
    }

    fun setMicVolume(volumePercent: Int) {
        audioMixerEngine.setBusVolume(AudioStudioState.BUS_MICROPHONE, volumePercent)
    }

    fun setGameAudioVolume(volumePercent: Int) {
        audioMixerEngine.setBusVolume(AudioStudioState.BUS_INTERNAL_AUDIO, volumePercent)
    }

    fun toggleMicMute() {
        val current = uiState.value.audio.inputBuses
            .firstOrNull { it.busId == AudioStudioState.BUS_MICROPHONE }
            ?.isMuted ?: false
        audioMixerEngine.setBusMuted(AudioStudioState.BUS_MICROPHONE, !current)
    }

    fun toggleStreaming() {
        viewModelScope.launch {
            if (uiState.value.isStreamingLive) {
                multiOutputEngine.stopAllOutputs("user_stopped_from_live_studio")
                mediaEngine.stopSession("user_stopped_from_live_studio")
                controls.update { it.copy(statusNotice = "Broadcast stopped cleanly.") }
            } else {
                val selectedDestinations = uiState.value.multiOutput.destinations.filter { it.selectedForBatchStart }
                if (selectedDestinations.isEmpty()) {
                    controls.update {
                        it.copy(
                            statusNotice = "Add and select at least one YouTube, Facebook Live, or Custom RTMP destination in Multi-Stream before going live.",
                        )
                    }
                    return@launch
                }
                val results = multiOutputEngine.startAllSelected()
                val failures = results.values.filterIsInstance<TgkResult.Failure>()
                if (failures.isNotEmpty()) {
                    controls.update {
                        it.copy(statusNotice = failures.first().error.userMessage)
                    }
                } else {
                    controls.update { it.copy(statusNotice = null) }
                }
            }
        }
    }

    fun toggleLocalRecording() {
        val currentlyRecording = controls.value.isLocalRecordingActive
        if (!currentlyRecording && !uiState.value.audio.compatibility.hasRecordAudioPermission) {
            controls.update {
                it.copy(statusNotice = "Grant microphone and capture permissions before starting local MP4 recording.")
            }
            return
        }
        controls.update {
            it.copy(
                isLocalRecordingActive = !currentlyRecording,
                statusNotice = if (!currentlyRecording) {
                    "Local Media3 MP4 recorder armed for active hardware encoder pipeline."
                } else {
                    "Local recording finalized."
                },
            )
        }
    }

    fun dismissNotice() {
        controls.update { it.copy(statusNotice = null) }
    }
}
