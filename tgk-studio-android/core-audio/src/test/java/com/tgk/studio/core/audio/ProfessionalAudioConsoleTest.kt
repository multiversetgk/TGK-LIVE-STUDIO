package com.tgk.studio.core.audio

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.domain.audio.AudioBusDspConfig
import com.tgk.studio.domain.audio.AudioDeviceCategory
import com.tgk.studio.domain.audio.AudioInputDeviceInfo
import com.tgk.studio.domain.audio.AudioStudioState
import com.tgk.studio.domain.audio.BuiltInAudioPreset
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ProfessionalAudioConsoleTest {

    @Test
    fun `default console provides all 4 independent input channels and 3 studio profiles`() {
        val state = AudioStudioState()
        val ids = state.inputBuses.map { it.busId }
        assertThat(ids).containsExactly(
            AudioStudioState.BUS_MICROPHONE,
            AudioStudioState.BUS_INTERNAL_AUDIO,
            AudioStudioState.BUS_EXTERNAL_AUDIO,
            AudioStudioState.BUS_MEDIA_PLAYBACK,
        ).inOrder()
        assertThat(state.profiles.map { it.profileId }).containsExactly(
            AudioStudioState.PROFILE_STREAMING,
            AudioStudioState.PROFILE_GAMING,
            AudioStudioState.PROFILE_MUSIC,
        )
    }

    @Test
    fun `voice clarity, gaming, and music built-in presets configure distinct DSP profiles`() {
        val voice = AudioStudioState.buildPresetBuses(BuiltInAudioPreset.VOICE_CLARITY)
        val gaming = AudioStudioState.buildPresetBuses(BuiltInAudioPreset.GAMING)
        val music = AudioStudioState.buildPresetBuses(BuiltInAudioPreset.MUSIC)

        val voiceMic = voice.first { it.busId == AudioStudioState.BUS_MICROPHONE }
        val gamingGame = gaming.first { it.busId == AudioStudioState.BUS_INTERNAL_AUDIO }
        val musicMic = music.first { it.busId == AudioStudioState.BUS_MICROPHONE }

        assertThat(voiceMic.dsp.noiseSuppressionEnabled).isTrue()
        assertThat(voiceMic.dsp.eq.band4kHzDb).isGreaterThan(2.0f)
        assertThat(gamingGame.volumePercent).isEqualTo(82)
        // Music preset disables voice noise gate & suppression so instruments aren't gated
        assertThat(musicMic.dsp.noiseSuppressionEnabled).isFalse()
        assertThat(musicMic.dsp.noiseGateEnabled).isFalse()
    }

    @Test
    fun `automatic clipping detector flags hot pre-limiter overload even when limiter clamps output`() {
        val dsp = AudioBusDspProcessor(sampleRateHz = 48_000, channels = 1)
        val hotSine = ShortArray(1024) { i ->
            (sin(2.0 * PI * 440.0 * i / 48_000.0) * 32_500.0).toInt().toShort()
        }
        val frame = dsp.processBlock(
            input = hotSine,
            gainLinear = 1.4f,
            delayMs = 0,
            config = AudioBusDspConfig(
                noiseGateEnabled = false,
                compressorEnabled = false,
                eqEnabled = false,
                limiterEnabled = true,
                limiterCeilingDb = -1.0f,
            ),
        )
        assertThat(frame.isClipping).isTrue()
        assertThat(frame.preLimiterPeakDbfs).isGreaterThan(0f)
        assertThat(frame.peakDbfs).isAtMost(-0.9f)
    }

    @Test
    fun `device disconnect fallback selects connected mic and restores preferred USB mic on reconnect`() {
        val builtin = AudioInputDeviceInfo(
            deviceId = "in-builtin",
            androidDeviceId = 1,
            displayName = "Built-in Device Microphone",
            category = AudioDeviceCategory.INTERNAL_MIC,
            supportedSampleRates = listOf(48_000),
            channelCounts = listOf(1),
            isConnected = true,
            isSupported = true,
        )
        val usbMic = AudioInputDeviceInfo(
            deviceId = "in-usb-1",
            androidDeviceId = 2,
            displayName = "Shure MV7 (USB-C Microphone)",
            category = AudioDeviceCategory.USB_C_MIC,
            supportedSampleRates = listOf(48_000),
            channelCounts = listOf(2),
            isConnected = true,
            isSupported = true,
        )

        // Preferred USB mic unplugged -> falls back to built-in mic with clear notice
        val fallback = AudioDeviceFailoverPolicy.resolveActiveMicrophone(
            connectedDevices = listOf(builtin),
            currentSelectedId = usbMic.deviceId,
            preferredDeviceId = usbMic.deviceId,
        )
        assertThat(fallback.activeDeviceId).isEqualTo(builtin.deviceId)
        assertThat(fallback.didFallbackOnDisconnect).isTrue()

        // Preferred USB mic plugged back in -> automatically restores user preference
        val restored = AudioDeviceFailoverPolicy.resolveActiveMicrophone(
            connectedDevices = listOf(builtin, usbMic),
            currentSelectedId = builtin.deviceId,
            preferredDeviceId = usbMic.deviceId,
        )
        assertThat(restored.activeDeviceId).isEqualTo(usbMic.deviceId)
        assertThat(restored.didRestorePreferred).isTrue()
    }

    @Test
    fun `solo-in-place isolates soloed channel in 4-channel PCM mix`() {
        val toneA = ShortArray(256) { 10_000 }
        val toneB = ShortArray(256) { 2_000 }
        val buses = AudioStudioState.defaultInputBuses().map { bus ->
            when (bus.busId) {
                AudioStudioState.BUS_MICROPHONE -> bus.copy(isSolo = false)
                AudioStudioState.BUS_MEDIA_PLAYBACK -> bus.copy(isSolo = true)
                else -> bus
            }
        }
        val activeFlags = AudioDeviceFailoverPolicy.computeChannelActiveMask(buses)
        assertThat(activeFlags[AudioStudioState.BUS_MICROPHONE]).isFalse()
        assertThat(activeFlags[AudioStudioState.BUS_MEDIA_PLAYBACK]).isTrue()

        val mixed = AudioPcmMixer.mix(
            listOf(
                MixerInputChannel(toneA, gainDb = 0f, isMuted = !activeFlags[AudioStudioState.BUS_MICROPHONE]!!),
                MixerInputChannel(toneB, gainDb = 0f, isMuted = !activeFlags[AudioStudioState.BUS_MEDIA_PLAYBACK]!!),
            ),
        )
        assertThat(abs(mixed[10].toInt())).isEqualTo(2_000)
    }
}
