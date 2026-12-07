package com.tgk.studio.feature.livestudio

import androidx.lifecycle.ViewModel
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.gaming.GamingPerformancePreset
import com.tgk.studio.domain.gaming.GamingScreencastController
import com.tgk.studio.domain.gaming.GamingScreencastState
import com.tgk.studio.domain.gaming.ScreencastCaptureMode
import com.tgk.studio.domain.gaming.ScreencastCompositionLayout
import com.tgk.studio.domain.studio.StudioSceneService
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class GamingScreencastViewModel @Inject constructor(
    private val controller: GamingScreencastController,
    private val sceneService: StudioSceneService,
) : ViewModel() {

    val screencastState: StateFlow<GamingScreencastState> = controller.state
    val scenes = sceneService.scenes

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    fun selectCaptureMode(mode: ScreencastCaptureMode) {
        when (val result = controller.selectCaptureMode(mode)) {
            is TgkResult.Success -> _lastError.value = null
            is TgkResult.Failure -> _lastError.value = result.error.userMessage
        }
    }

    fun selectCompositionLayout(layout: ScreencastCompositionLayout, maxHardwareEncoders: Int = 2) {
        when (val result = controller.selectCompositionLayout(layout, maxHardwareEncoders)) {
            is TgkResult.Success -> _lastError.value = null
            is TgkResult.Failure -> _lastError.value = result.error.userMessage
        }
    }

    fun applyPerformancePreset(preset: GamingPerformancePreset, maxHardwareEncoders: Int = 2) {
        when (val result = controller.applyPerformancePreset(preset, maxHardwareEncoders)) {
            is TgkResult.Success -> _lastError.value = null
            is TgkResult.Failure -> _lastError.value = result.error.userMessage
        }
    }

    fun togglePrivacyScreen() {
        controller.setPrivacyScreenEnabled(!controller.state.value.privacyScreen.enabled)
    }

    fun toggleRecording() {
        val next = !controller.state.value.isRecording
        when (val result = controller.setRecordingActive(next)) {
            is TgkResult.Success -> _lastError.value = null
            is TgkResult.Failure -> _lastError.value = result.error.userMessage
        }
    }

    fun toggleFloatingPanel() {
        val next = !controller.state.value.floatingPanel.visible
        when (val result = controller.setFloatingPanelVisible(next)) {
            is TgkResult.Success -> _lastError.value = null
            is TgkResult.Failure -> _lastError.value = result.error.userMessage
        }
    }

    fun setMicMuted(muted: Boolean) = controller.setMicMuted(muted)
    fun setMicVolume(volume: Float) = controller.setMicVolume(volume)
    fun setInternalAudioMuted(muted: Boolean) = controller.setInternalAudioMuted(muted)
    fun setInternalAudioVolume(volume: Float) = controller.setInternalAudioVolume(volume)

    fun switchScene(sceneId: String, sceneName: String) {
        sceneService.selectActiveScene(sceneId)
        controller.switchScene(sceneId, sceneName)
    }

    fun stopScreencast() {
        controller.stopScreencast()
    }
}
