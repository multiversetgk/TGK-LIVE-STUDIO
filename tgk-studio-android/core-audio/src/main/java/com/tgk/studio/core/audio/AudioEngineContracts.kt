package com.tgk.studio.core.audio

import com.tgk.studio.domain.model.AudioChannelConfig
import kotlinx.coroutines.flow.StateFlow

/**
 * UI-independent contract for multi-microphone and AudioPlaybackCapture mixing bus.
 * Concrete Oboe / AudioRecord PCM graph implementation belongs exclusively in :core-audio.
 */
data class AudioMeterFrame(
    val channelId: String,
    val rmsDbfs: Float,
    val peakDbfs: Float,
)

interface AudioMixerEngineContract {
    val channels: StateFlow<List<AudioChannelConfig>>
    val meterFrames: StateFlow<List<AudioMeterFrame>>
}
