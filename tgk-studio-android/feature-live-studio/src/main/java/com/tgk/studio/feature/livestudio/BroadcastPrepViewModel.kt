package com.tgk.studio.feature.livestudio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgk.studio.domain.audio.AudioMixerEngine
import com.tgk.studio.domain.audio.AudioStudioState
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.MultiOutputEngineSnapshot
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.studio.BroadcastCategory
import com.tgk.studio.domain.studio.BroadcastEncoderChoice
import com.tgk.studio.domain.studio.BroadcastOrientationMode
import com.tgk.studio.domain.studio.BroadcastPrepStep
import com.tgk.studio.domain.studio.BroadcastPreparationDraft
import com.tgk.studio.domain.studio.BroadcastPreparationService
import com.tgk.studio.domain.studio.BroadcastPrivacy
import com.tgk.studio.domain.studio.BroadcastStreamingMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class BroadcastPrepUiState(
    val draft: BroadcastPreparationDraft = BroadcastPreparationDraft(),
    val multiOutput: MultiOutputEngineSnapshot = MultiOutputEngineSnapshot(),
    val audio: AudioStudioState = AudioStudioState(),
)

@HiltViewModel
class BroadcastPrepViewModel @Inject constructor(
    private val prepService: BroadcastPreparationService,
    private val multiOutputEngine: MultiOutputEngine,
    private val audioMixerEngine: AudioMixerEngine,
) : ViewModel() {

    val uiState: StateFlow<BroadcastPrepUiState> = combine(
        prepService.draft,
        multiOutputEngine.snapshot,
        audioMixerEngine.state,
    ) { draft, multiSnap, audioState ->
        BroadcastPrepUiState(
            draft = draft,
            multiOutput = multiSnap,
            audio = audioState,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BroadcastPrepUiState(),
    )

    fun selectStreamingMode(mode: BroadcastStreamingMode) {
        prepService.selectStreamingMode(mode)
    }

    fun selectVtuberPreset(preset: String) {
        prepService.selectVtuberAvatarPreset(preset)
    }

    fun toggleDestination(destinationId: String) {
        prepService.toggleDestination(destinationId)
    }

    fun selectOrientationMode(mode: BroadcastOrientationMode) {
        val maxEncoders = uiState.value.multiOutput.capacity.maxHardwareVideoEncoders.coerceAtLeast(1)
        prepService.selectOrientationMode(mode, maxEncoders)
    }

    fun updateVideoProfile(
        resolution: OutputResolution? = null,
        fps: Int? = null,
        bitrateKbps: Int? = null,
        encoder: BroadcastEncoderChoice? = null,
    ) {
        prepService.updateVideoSettings(
            resolution = resolution,
            fps = fps,
            bitrateKbps = bitrateKbps,
            encoderChoice = encoder,
        )
    }

    fun updateAudioConfig(
        enableMicrophone: Boolean? = null,
        enableInternalDeviceAudio: Boolean? = null,
        enableExternalAudio: Boolean? = null,
        mixBusesActive: Boolean? = null,
        micGainPercent: Int? = null,
        internalAudioGainPercent: Int? = null,
    ) {
        prepService.updateAudioSettings(
            enableMicrophone = enableMicrophone,
            enableInternalDeviceAudio = enableInternalDeviceAudio,
            enableExternalAudio = enableExternalAudio,
            mixBusesActive = mixBusesActive,
            micGainPercent = micGainPercent,
            internalAudioGainPercent = internalAudioGainPercent,
        )
        micGainPercent?.let { audioMixerEngine.setBusVolume(AudioStudioState.BUS_MICROPHONE, it) }
        internalAudioGainPercent?.let { audioMixerEngine.setBusVolume(AudioStudioState.BUS_INTERNAL_AUDIO, it) }
    }

    fun updateMetadata(
        title: String? = null,
        description: String? = null,
        thumbnailLabel: String? = null,
        category: BroadcastCategory? = null,
        privacy: BroadcastPrivacy? = null,
    ) {
        prepService.updateMetadata(
            title = title,
            description = description,
            thumbnailLabel = thumbnailLabel,
            category = category,
            privacy = privacy,
        )
    }

    fun nextStep(): Boolean {
        val snap = uiState.value.multiOutput
        return prepService.nextStep(
            availableDestinationCount = snap.destinations.size,
            maxHardwareEncoders = snap.capacity.maxHardwareVideoEncoders.coerceAtLeast(1),
        )
    }

    fun previousStep() {
        prepService.previousStep()
    }

    fun jumpToStep(step: BroadcastPrepStep) {
        prepService.jumpToStep(step)
    }

    fun confirmAndProceedToLiveStudio(): Boolean {
        val selectedNames = uiState.value.multiOutput.destinations
            .filter { it.id in uiState.value.draft.selectedDestinationIds }
            .joinToString(", ") { it.displayName }
        return prepService.confirmAndEnterLiveStudio(selectedNames)
    }
}
