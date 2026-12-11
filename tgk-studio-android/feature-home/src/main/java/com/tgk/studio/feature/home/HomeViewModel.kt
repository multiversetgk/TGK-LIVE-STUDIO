package com.tgk.studio.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgk.studio.domain.audio.AudioMixerEngine
import com.tgk.studio.domain.audio.AudioStudioState
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.MultiOutputEngineSnapshot
import com.tgk.studio.domain.multioutput.OutputConnectionStatus
import com.tgk.studio.domain.streaming.MediaEngine
import com.tgk.studio.domain.streaming.StreamLifecycleState
import com.tgk.studio.domain.studio.BroadcastPreparationService
import com.tgk.studio.domain.studio.BroadcastStreamingMode
import com.tgk.studio.domain.studio.RecentStreamSession
import com.tgk.studio.domain.studio.StudioSceneModel
import com.tgk.studio.domain.studio.StudioSceneService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class HomeDashboardUiState(
    val streamConnectionLabel: String = "Standby · Ready",
    val isLive: Boolean = false,
    val youtubeDestinationCount: Int = 0,
    val facebookDestinationCount: Int = 0,
    val customRtmpDestinationCount: Int = 0,
    val activeLiveOutputsCount: Int = 0,
    val activeMicName: String = "No microphone selected",
    val micPermissionGranted: Boolean = false,
    val micRmsDbfs: Float = -96f,
    val networkQualityLabel: String = "Ready · Standby",
    val deviceTemperatureLabel: String = "Nominal (100% Headroom)",
    val thermalHeadroomPercent: Int = 100,
    val hardwareEncodersActive: Int = 0,
    val hardwareEncodersMax: Int = 2,
    val estimatedUploadKbps: Long = 0L,
    val savedScenes: List<StudioSceneModel> = emptyList(),
    val activeSceneId: String = "",
    val recentSessions: List<RecentStreamSession> = emptyList(),
    val multiOutputSnapshot: MultiOutputEngineSnapshot = MultiOutputEngineSnapshot(),
    val audioState: AudioStudioState = AudioStudioState(),
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    mediaEngine: MediaEngine,
    multiOutputEngine: MultiOutputEngine,
    private val audioMixerEngine: AudioMixerEngine,
    private val sceneService: StudioSceneService,
    private val broadcastPrepService: BroadcastPreparationService,
) : ViewModel() {

    val uiState: StateFlow<HomeDashboardUiState> = combine(
        mediaEngine.lifecycleState,
        multiOutputEngine.snapshot,
        audioMixerEngine.state,
        sceneService.state,
        broadcastPrepService.draft,
    ) { mediaState, multiSnap, audio, sceneState, prepDraft ->
        val liveOutputs = multiSnap.statuses.values.count { it is OutputConnectionStatus.Live }
        val isLive = mediaState is StreamLifecycleState.Live || liveOutputs > 0
        val statusLabel = when {
            liveOutputs > 0 -> "Live · $liveOutputs active output(s)"
            mediaState is StreamLifecycleState.Live -> "Live · ${mediaState.endpointHost}"
            mediaState is StreamLifecycleState.Connecting -> "Connecting to ${mediaState.endpointHost}..."
            mediaState is StreamLifecycleState.Reconnecting -> "Reconnecting (${mediaState.attempt}/${mediaState.maxAttempts})"
            mediaState is StreamLifecycleState.AwaitingPermissions -> "Permissions Required"
            mediaState is StreamLifecycleState.Error -> "Error · ${mediaState.error.code}"
            else -> "Standby · Ready"
        }

        val selectedMic = audio.inputDevices.firstOrNull { it.deviceId == audio.selectedMicDeviceId }
        val micBus = audio.inputBuses.firstOrNull { it.busId == AudioStudioState.BUS_MICROPHONE }
        val uploadKbps = multiSnap.capacity.estimatedUploadBandwidthBps / 1000L
        val networkQuality = when {
            multiSnap.statuses.values.any { it is OutputConnectionStatus.Failed } -> "Degraded · Retry Needed"
            multiSnap.statuses.values.any { it is OutputConnectionStatus.Reconnecting } -> "Reconnecting"
            uploadKbps >= 6000L -> "Excellent · ${uploadKbps / 1000.0} Mbps"
            uploadKbps >= 2500L -> "Good · ${uploadKbps} kbps"
            else -> "Ready · Standby"
        }

        val thermal = multiSnap.capacity.thermalHeadroomPercent
        val tempLabel = when {
            thermal >= 80 -> "Nominal ($thermal% Headroom)"
            thermal >= 50 -> "Warm ($thermal% Headroom)"
            else -> "Elevated · Step-Down Advised"
        }

        HomeDashboardUiState(
            streamConnectionLabel = statusLabel,
            isLive = isLive,
            youtubeDestinationCount = multiSnap.destinations.count { it.platform == DestinationPlatform.YOUTUBE },
            facebookDestinationCount = multiSnap.destinations.count { it.platform == DestinationPlatform.FACEBOOK_LIVE },
            customRtmpDestinationCount = multiSnap.destinations.count { it.platform == DestinationPlatform.CUSTOM_RTMP },
            activeLiveOutputsCount = liveOutputs,
            activeMicName = selectedMic?.displayName ?: "Internal Microphone",
            micPermissionGranted = audio.compatibility.hasRecordAudioPermission,
            micRmsDbfs = micBus?.rmsDbfs ?: -96f,
            networkQualityLabel = networkQuality,
            deviceTemperatureLabel = tempLabel,
            thermalHeadroomPercent = thermal,
            hardwareEncodersActive = multiSnap.capacity.activeHardwareVideoEncoders,
            hardwareEncodersMax = multiSnap.capacity.maxHardwareVideoEncoders,
            estimatedUploadKbps = uploadKbps,
            savedScenes = sceneState.scenes,
            activeSceneId = sceneState.activeSceneId,
            recentSessions = prepDraft.recentSessions,
            multiOutputSnapshot = multiSnap,
            audioState = audio,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeDashboardUiState(),
    )

    fun prepareBroadcastMode(mode: BroadcastStreamingMode) {
        broadcastPrepService.startWizardWithMode(mode)
    }

    fun selectSavedScene(sceneId: String) {
        sceneService.switchActiveScene(sceneId)
    }

    fun refreshDiagnostics() {
        audioMixerEngine.refreshDevicesAndCompatibility()
    }
}
