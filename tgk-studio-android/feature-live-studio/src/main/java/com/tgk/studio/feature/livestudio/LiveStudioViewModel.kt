package com.tgk.studio.feature.livestudio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgk.studio.core.recording.RecordingPaths
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.MasterCaptureController
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputEncodingProfile
import com.tgk.studio.domain.multioutput.ScenePreviewController
import com.tgk.studio.domain.multioutput.StreamSecretProtector
import java.util.UUID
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

enum class HealthSeverity { OK, INFO, WARNING, CRITICAL }

data class StreamHealthLine(
    val name: String,
    val message: String,
    val severity: HealthSeverity,
    val detail: String = "",
)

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
    val micLevelDbfs: Float = -96f,
) {
    private val localRecordingIds: Set<String>
        get() = multiOutput.destinations.filter { it.adapterKey == RecordingPaths.ADAPTER_KEY }.map { it.id }.toSet()

    /** Real state of the local MP4 output (not a UI flag). */
    val isRecording: Boolean
        get() = localRecordingIds.any {
            when (multiOutput.statuses[it]) {
                is OutputConnectionStatus.Live,
                is OutputConnectionStatus.Starting,
                is OutputConnectionStatus.Connecting -> true
                else -> false
            }
        }

    val recordingBytes: Long
        get() = localRecordingIds.sumOf { multiOutput.telemetry[it]?.totalBytesSent ?: 0L }

    /** Live network outputs only; a local MP4 recording is not a "stream". */
    val liveStreamOutputCount: Int
        get() = multiOutput.statuses.filter { (id, st) -> id !in localRecordingIds && st is OutputConnectionStatus.Live }.size

    val isMasterRunning: Boolean
        get() = multiOutput.isMasterCaptureActive

    val streamHealth: List<StreamHealthLine>
        get() = multiOutput.destinations
            .filter { it.id !in localRecordingIds && multiOutput.statuses[it.id] is OutputConnectionStatus.Live }
            .map { d ->
                val t = multiOutput.telemetry[d.id] ?: return@map StreamHealthLine(d.displayName, "Data bhejna shuru ho raha hai…", HealthSeverity.INFO)
                val sinceMs = System.currentTimeMillis() - t.lastPacketAtEpochMs
                val (msg, sev) = when {
                    t.videoPacketsSent == 0L && t.audioPacketsSent > 0L ->
                        "Video frames nahi ja rahe (sirf audio). Camera/screen source check karo." to HealthSeverity.CRITICAL
                    t.lastPacketAtEpochMs > 0L && sinceMs > 5_000L ->
                        "Data ruk gaya (${sinceMs / 1000}s se kuch nahi gaya)." to HealthSeverity.CRITICAL
                    t.videoPacketsSent > 0L && t.currentBandwidthBps < 300_000L ->
                        "Video ja raha hai par bitrate kam hai (scene static ho sakta hai)." to HealthSeverity.WARNING
                    t.videoPacketsSent > 0L -> "Stream chal rahi hai: platform ko data mil raha hai." to HealthSeverity.OK
                    else -> "Data bhejna shuru ho raha hai…" to HealthSeverity.INFO
                }
                StreamHealthLine(
                    name = d.displayName,
                    message = msg,
                    severity = sev,
                    detail = "Video ${t.videoPacketsSent} · Audio ${t.audioPacketsSent} · ${"%.1f".format(t.totalBytesSent / 1_048_576.0)} MB · ${t.currentBandwidthBps / 1000} kbps",
                )
            }

    val isStreamingLive: Boolean
        get() = mediaState is StreamLifecycleState.Live || liveStreamOutputCount > 0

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
    private val masterCapture: MasterCaptureController,
    val previewController: ScenePreviewController,
    private val secretProtector: StreamSecretProtector,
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
        masterCapture.micLevelDbfs,
    ) { base, scenes, overlays, prep, micLevel ->
        base.copy(
            sceneState = scenes,
            overlayLayers = overlays,
            prepDraft = prep,
            micLevelDbfs = micLevel,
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
        applyProfileToOutputs()
    }

    fun selectFps(fps: Int) {
        controls.update { it.copy(fps = fps.coerceIn(15, 60)) }
        applyProfileToOutputs()
    }

    fun selectBitrateKbps(bitrateKbps: Int) {
        controls.update { it.copy(bitrateKbps = bitrateKbps.coerceIn(1000, 15000)) }
        applyProfileToOutputs()
    }

    /** Pushes the chosen resolution/fps/bitrate into the real (network) destinations; applies on the next Go Live. */
    private fun applyProfileToOutputs() {
        viewModelScope.launch {
            val c = controls.value
            val snap = uiState.value
            val live = snap.isStreamingLive
            if (live) {
                controls.update { it.copy(statusNotice = "Stream chal rahi hai. Quality ka naya setting agle Go Live se lagega.") }
                return@launch
            }
            snap.multiOutput.destinations
                .filter { it.adapterKey != RecordingPaths.ADAPTER_KEY }
                .forEach { d ->
                    val portrait = d.profile.orientation == OutputOrientation.PORTRAIT_9_16
                    val w = if (portrait) minOf(c.resolution.width, c.resolution.height) else maxOf(c.resolution.width, c.resolution.height)
                    val h = if (portrait) maxOf(c.resolution.width, c.resolution.height) else minOf(c.resolution.width, c.resolution.height)
                    multiOutputEngine.updateDestinationProfile(
                        d.id,
                        d.profile.copy(resolution = OutputResolution(w, h), fps = c.fps, videoBitrateBps = c.bitrateKbps * 1_000),
                    )
                }
        }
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
        masterCapture.setMicMuted(!current)
    }

    fun toggleStreaming() {
        viewModelScope.launch {
            if (uiState.value.isStreamingLive) {
                // Stop only network outputs; a running local MP4 recording keeps going until "Stop REC".
                uiState.value.multiOutput.destinations
                    .filter { it.adapterKey != RecordingPaths.ADAPTER_KEY }
                    .forEach { multiOutputEngine.stopOutput(it.id, "user_stopped_from_live_studio") }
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

    /** Real local MP4 recording: starts/stops the "Local MP4" output of the shared encoder (works without streaming). */
    fun toggleLocalRecording() {
        viewModelScope.launch {
            val snap = uiState.value.multiOutput
            val local = snap.destinations.firstOrNull { it.adapterKey == RecordingPaths.ADAPTER_KEY }
            if (uiState.value.isRecording) {
                local?.let { multiOutputEngine.stopOutput(it.id, "user_stopped_recording") }
                controls.update { it.copy(statusNotice = "Recording save ho gayi. MEDIA tab me dekho.") }
                return@launch
            }
            val id = local?.id ?: run {
                val newId = "out-${UUID.randomUUID().toString().substring(0, 8)}"
                val alias = "tgk_stream_key_$newId"
                val encrypted = when (val enc = secretProtector.encryptStreamKey(alias, "local")) {
                    is TgkResult.Failure -> {
                        controls.update { it.copy(statusNotice = enc.error.userMessage) }
                        return@launch
                    }
                    is TgkResult.Success -> enc.data
                }
                val cfg = OutputDestinationConfig(
                    id = newId,
                    displayName = "Local MP4 Recording",
                    platform = DestinationPlatform.CUSTOM_ADAPTER,
                    adapterKey = RecordingPaths.ADAPTER_KEY,
                    accountOrPageId = "local",
                    ingestUrl = RecordingPaths.LOCAL_URL,
                    keystoreSecretAlias = alias,
                    encryptedStreamKey = encrypted,
                    profile = OutputEncodingProfile(
                        orientation = OutputOrientation.LANDSCAPE_16_9,
                        resolution = OutputResolution(1280, 720),
                        fps = 30,
                        videoBitrateBps = 5_000_000,
                    ),
                    selectedForBatchStart = false,
                )
                when (val added = multiOutputEngine.addDestination(cfg)) {
                    is TgkResult.Failure -> {
                        controls.update { it.copy(statusNotice = added.error.userMessage) }
                        return@launch
                    }
                    is TgkResult.Success -> newId
                }
            }
            when (val res = multiOutputEngine.startOutput(id)) {
                is TgkResult.Failure -> controls.update { it.copy(statusNotice = res.error.userMessage) }
                is TgkResult.Success -> controls.update { it.copy(statusNotice = "Recording shuru. Files MEDIA tab me milengi.") }
            }
        }
    }

    // ---- Real preview ----
    fun startPreview() {
        viewModelScope.launch {
            val res = previewController.startPreviewCapture()
            if (res is TgkResult.Failure) controls.update { it.copy(statusNotice = res.error.userMessage) }
        }
    }

    fun stopPreview() {
        viewModelScope.launch { previewController.stopPreviewCapture() }
    }

    // ---- Overlay editing (these layers are drawn into the live stream) ----
    fun updateOverlay(id: String, transform: (OverlayLayerModel) -> OverlayLayerModel) {
        overlayService.updateLayer(id, transform)
    }

    fun removeOverlay(id: String) = overlayService.removeLayer(id)

    fun addTextOverlay(text: String) {
        val clean = text.trim().ifBlank { "Mera text" }.take(42)
        overlayService.addLayer(
            OverlayLayerModel(
                id = "ov-${UUID.randomUUID().toString().substring(0, 6)}",
                title = clean,
                mediaType = com.tgk.studio.domain.studio.OverlayMediaType.TEXT,
                textContent = clean,
                positionXPercent = 30f,
                positionYPercent = 40f,
            ),
        )
    }

    fun dismissNotice() {
        controls.update { it.copy(statusNotice = null) }
    }
}
