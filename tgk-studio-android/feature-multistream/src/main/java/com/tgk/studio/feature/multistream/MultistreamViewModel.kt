package com.tgk.studio.feature.multistream

import com.tgk.studio.core.i18n.TgkI18n
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tgk.studio.core.recording.RecordingPaths
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.AdaptiveQualitySuggestion
import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.MultiOutputEngine
import com.tgk.studio.domain.multioutput.MultiOutputEngineSnapshot
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputEncodingProfile
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.multioutput.StreamSecretProtector
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class MultistreamUiNotice(
    val message: String,
    val isError: Boolean,
)

@HiltViewModel
class MultistreamViewModel @Inject constructor(
    private val multiOutputEngine: MultiOutputEngine,
    private val secretProtector: StreamSecretProtector,
) : ViewModel() {

    val engineSnapshot: StateFlow<MultiOutputEngineSnapshot> = multiOutputEngine.snapshot

    private val _notice = MutableStateFlow<MultistreamUiNotice?>(null)
    val notice: StateFlow<MultistreamUiNotice?> = _notice.asStateFlow()

    fun addDestination(
        displayName: String,
        platform: DestinationPlatform,
        accountOrPageId: String,
        ingestUrl: String,
        plainStreamKey: String,
        orientation: OutputOrientation,
        width: Int,
        height: Int,
        fps: Int,
        videoBitrateKbps: Int,
        adapterKeyOverride: String? = null,
    ) {
        viewModelScope.launch {
            val id = "out-${UUID.randomUUID().toString().substring(0, 8)}"
            val alias = "tgk_stream_key_$id"
            val encrypted = when (val enc = secretProtector.encryptStreamKey(alias, plainStreamKey.trim())) {
                is TgkResult.Failure -> {
                    _notice.value = MultistreamUiNotice(enc.error.userMessage, isError = true)
                    return@launch
                }
                is TgkResult.Success -> enc.data
            }

            val adapterKey = adapterKeyOverride ?: when (platform) {
                DestinationPlatform.YOUTUBE -> "youtube_live"
                DestinationPlatform.FACEBOOK_LIVE -> "facebook_live"
                DestinationPlatform.CUSTOM_RTMP -> "custom_rtmp"
                DestinationPlatform.CUSTOM_ADAPTER -> "custom_adapter"
            }

            val config = OutputDestinationConfig(
                id = id,
                displayName = displayName.trim(),
                platform = platform,
                adapterKey = adapterKey,
                accountOrPageId = accountOrPageId.trim(),
                ingestUrl = ingestUrl.trim(),
                keystoreSecretAlias = alias,
                encryptedStreamKey = encrypted,
                profile = OutputEncodingProfile(
                    orientation = orientation,
                    resolution = OutputResolution(width, height),
                    fps = fps,
                    videoBitrateBps = videoBitrateKbps * 1_000,
                ),
                selectedForBatchStart = true,
            )

            when (val res = multiOutputEngine.addDestination(config)) {
                is TgkResult.Success -> {
                    _notice.value = MultistreamUiNotice(
                        message = "Added destination '${config.displayName}'.",
                        isError = false,
                    )
                }
                is TgkResult.Failure -> {
                    _notice.value = MultistreamUiNotice(res.error.userMessage, isError = true)
                }
            }
        }
    }

    /**
     * "Dual Live": one horizontal (16:9) and one vertical (9:16) output of the same scene, started together.
     * YouTube needs a separate live (own stream key) per orientation, so both keys are required.
     */
    fun addDualLive(
        baseName: String,
        ingestUrl: String,
        horizontalKey: String,
        verticalKey: String,
    ) {
        val name = baseName.trim().ifBlank { "YouTube" }
        if (horizontalKey.isBlank() || verticalKey.isBlank()) {
            _notice.value = MultistreamUiNotice(TgkI18n.t("Enter both the Horizontal and Vertical stream keys.", "Horizontal aur Vertical dono stream keys daalo."), isError = true)
            return
        }
        addDestination(
            displayName = "$name · Horizontal 16:9",
            platform = DestinationPlatform.CUSTOM_RTMP,
            accountOrPageId = "dual-live",
            ingestUrl = ingestUrl,
            plainStreamKey = horizontalKey,
            orientation = OutputOrientation.LANDSCAPE_16_9,
            width = 1280,
            height = 720,
            fps = 30,
            videoBitrateKbps = 4500,
        )
        addDestination(
            displayName = "$name · Vertical 9:16",
            platform = DestinationPlatform.CUSTOM_RTMP,
            accountOrPageId = "dual-live",
            ingestUrl = ingestUrl,
            plainStreamKey = verticalKey,
            orientation = OutputOrientation.PORTRAIT_9_16,
            width = 720,
            height = 1280,
            fps = 30,
            videoBitrateKbps = 3500,
        )
    }

    /** Adds a "Local MP4" output: the same encoded stream is muxed into a real .mp4 file on this device. */
    fun addLocalRecording() {
        val already = engineSnapshot.value.destinations.any { it.adapterKey == RecordingPaths.ADAPTER_KEY }
        if (already) {
            _notice.value = MultistreamUiNotice(TgkI18n.t("Local MP4 recording is already added.", "Local MP4 recording pehle se added hai."), isError = true)
            return
        }
        addDestination(
            displayName = "Local MP4 Recording",
            platform = DestinationPlatform.CUSTOM_ADAPTER,
            accountOrPageId = "local",
            ingestUrl = RecordingPaths.LOCAL_URL,
            plainStreamKey = "local",
            orientation = OutputOrientation.LANDSCAPE_16_9,
            width = 1280,
            height = 720,
            fps = 30,
            videoBitrateKbps = 5000,
            adapterKeyOverride = RecordingPaths.ADAPTER_KEY,
        )
    }

    fun removeDestination(outputId: String) {
        viewModelScope.launch {
            when (val res = multiOutputEngine.removeDestination(outputId)) {
                is TgkResult.Failure -> _notice.value = MultistreamUiNotice(res.error.userMessage, isError = true)
                is TgkResult.Success -> _notice.value = MultistreamUiNotice("Removed destination.", isError = false)
            }
        }
    }

    fun updateProfile(outputId: String, profile: OutputEncodingProfile) {
        viewModelScope.launch {
            when (val res = multiOutputEngine.updateDestinationProfile(outputId, profile)) {
                is TgkResult.Failure -> _notice.value = MultistreamUiNotice(res.error.userMessage, isError = true)
                is TgkResult.Success -> _notice.value = MultistreamUiNotice(
                    message = "Updated profile to ${profile.resolution.width}x${profile.resolution.height} @ ${profile.fps}fps.",
                    isError = false,
                )
            }
        }
    }

    fun toggleBatchSelection(outputId: String, selected: Boolean) {
        viewModelScope.launch {
            multiOutputEngine.setDestinationSelected(outputId, selected)
        }
    }

    fun startOutput(outputId: String) {
        viewModelScope.launch {
            val res = multiOutputEngine.startOutput(outputId)
            if (res is TgkResult.Failure) {
                _notice.value = MultistreamUiNotice(res.error.userMessage, isError = true)
            }
        }
    }

    fun stopOutput(outputId: String) {
        viewModelScope.launch {
            multiOutputEngine.stopOutput(outputId)
        }
    }

    fun startAllSelected() {
        viewModelScope.launch {
            val results = multiOutputEngine.startAllSelected()
            val failedCount = results.values.count { it is TgkResult.Failure }
            if (failedCount > 0) {
                val firstErr = results.values.filterIsInstance<TgkResult.Failure>().first().error.userMessage
                _notice.value = MultistreamUiNotice(
                    message = "$failedCount output(s) could not start: $firstErr",
                    isError = true,
                )
            }
        }
    }

    fun stopAllOutputs() {
        viewModelScope.launch {
            multiOutputEngine.stopAllOutputs()
        }
    }

    fun retryFailedOutput(outputId: String) {
        viewModelScope.launch {
            val res = multiOutputEngine.retryFailedOutput(outputId)
            if (res is TgkResult.Failure) {
                _notice.value = MultistreamUiNotice(res.error.userMessage, isError = true)
            }
        }
    }

    fun applySuggestion(suggestion: AdaptiveQualitySuggestion) {
        viewModelScope.launch {
            when (val res = multiOutputEngine.applyAdaptiveSuggestion(suggestion)) {
                is TgkResult.Failure -> _notice.value = MultistreamUiNotice(res.error.userMessage, isError = true)
                is TgkResult.Success -> _notice.value = MultistreamUiNotice(
                    message = "Applied adaptive quality recommendation.",
                    isError = false,
                )
            }
        }
    }

    fun assignOrientationScenes(landscapeSceneId: String?, portraitSceneId: String?) {
        viewModelScope.launch {
            multiOutputEngine.assignOrientationScenes(landscapeSceneId, portraitSceneId)
        }
    }

    fun dismissNotice() {
        _notice.value = null
    }
}
