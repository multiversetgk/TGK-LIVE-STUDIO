package com.tgk.studio.feature.audio

import androidx.lifecycle.ViewModel
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.audio.AudioBusDspConfig
import com.tgk.studio.domain.audio.AudioMixerEngine
import com.tgk.studio.domain.audio.AudioRoutingMode
import com.tgk.studio.domain.audio.AudioStudioState
import com.tgk.studio.domain.audio.BuiltInAudioPreset
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class AudioStudioViewModel @Inject constructor(
    private val audioMixerEngine: AudioMixerEngine,
) : ViewModel() {

    val state: StateFlow<AudioStudioState> = audioMixerEngine.state

    private val _errorBanner = MutableStateFlow<String?>(null)
    val errorBanner: StateFlow<String?> = _errorBanner.asStateFlow()

    fun refreshDevices() = audioMixerEngine.refreshDevicesAndCompatibility()

    fun selectMicrophone(deviceId: String) = handleResult(audioMixerEngine.selectMicrophone(deviceId))

    fun setRoutingMode(mode: AudioRoutingMode) = handleResult(audioMixerEngine.setRoutingMode(mode))

    fun setBusVolume(busId: String, volumePercent: Int) = audioMixerEngine.setBusVolume(busId, volumePercent)

    fun setBusMuted(busId: String, muted: Boolean) = audioMixerEngine.setBusMuted(busId, muted)

    fun setBusSolo(busId: String, solo: Boolean) = audioMixerEngine.setBusSolo(busId, solo)

    fun setBusMonitoring(busId: String, enabled: Boolean) =
        handleResult(audioMixerEngine.setBusMonitoring(busId, enabled))

    fun setBusDelayMs(busId: String, delayMs: Int) = audioMixerEngine.setBusDelayMs(busId, delayMs)

    fun setAvSyncOffsetMs(offsetMs: Int) = audioMixerEngine.setAvSyncOffsetMs(offsetMs)

    fun updateBusDsp(busId: String, transform: (AudioBusDspConfig) -> AudioBusDspConfig) =
        audioMixerEngine.updateBusDsp(busId, transform)

    fun applyBuiltInPreset(preset: BuiltInAudioPreset) = audioMixerEngine.applyBuiltInPreset(preset)

    fun saveCustomPreset(name: String) = handleResult(audioMixerEngine.saveCustomPreset(name))

    fun loadSavedPreset(presetId: String) = handleResult(audioMixerEngine.loadSavedPreset(presetId))

    fun switchAudioProfile(profileId: String) = handleResult(audioMixerEngine.switchAudioProfile(profileId))

    fun createAudioProfile(name: String) = handleResult(audioMixerEngine.createAudioProfile(name))

    fun dismissClippingWarning() = audioMixerEngine.dismissClippingWarning()

    fun autoTrimClippingBus(busId: String) = audioMixerEngine.autoTrimClippingBus(busId)

    fun toggleMonitoring(enabled: Boolean) = handleResult(audioMixerEngine.setMonitoringEnabled(enabled))

    fun requestAudioFocus() = handleResult(audioMixerEngine.requestAudioFocus())

    fun dismissError() {
        _errorBanner.value = null
    }

    private fun <T> handleResult(result: TgkResult<T>) {
        _errorBanner.value = if (result is TgkResult.Failure) result.error.userMessage else null
    }
}
