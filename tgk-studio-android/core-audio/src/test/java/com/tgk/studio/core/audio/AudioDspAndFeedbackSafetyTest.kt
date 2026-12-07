package com.tgk.studio.core.audio

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.domain.audio.AudioBusDspConfig
import com.tgk.studio.domain.audio.FiveBandEqSettings
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class AudioDspAndFeedbackSafetyTest {

    @Test
    fun `noise gate attenuates low-level background hiss below threshold`() {
        val dsp = AudioBusDspProcessor(sampleRateHz = 48_000, channels = 1)
        // Very quiet signal (~ -60 dBFS)
        val quietHiss = ShortArray(2048) { (sin(it * 0.1) * 30).toInt().toShort() }
        val config = AudioBusDspConfig(
            noiseGateEnabled = true,
            noiseGateThresholdDb = -30f,
            compressorEnabled = false,
            eqEnabled = false,
            limiterEnabled = false,
        )

        val result = dsp.processBlock(quietHiss, gainLinear = 1f, delayMs = 0, config = config)
        val tailPeak = result.samples.takeLast(256).maxOf { abs(it.toInt()) }
        assertThat(tailPeak).isLessThan(5)
    }

    @Test
    fun `master limiter strictly clamps peaks below ceiling dB`() {
        val dsp = AudioBusDspProcessor(sampleRateHz = 48_000, channels = 1)
        val hotSignal = ShortArray(1024) { if (it % 2 == 0) 32_000 else -32_000 }
        val config = AudioBusDspConfig(
            noiseGateEnabled = false,
            compressorEnabled = false,
            eqEnabled = false,
            limiterEnabled = true,
            limiterCeilingDb = -6.0f, // ~0.501 linear -> ~16,420 max sample
        )

        val result = dsp.processBlock(hotSignal, gainLinear = 1.5f, delayMs = 0, config = config)
        val maxSample = result.samples.maxOf { abs(it.toInt()) }
        assertThat(maxSample).isAtMost(16_600)
        assertThat(result.peakDbfs).isAtMost(-5.5f)
    }

    @Test
    fun `delay line shifts audio impulse by requested milliseconds for A-V sync`() {
        val sampleRate = 1000 // 1 sample per ms for exact deterministic math
        val dsp = AudioBusDspProcessor(sampleRateHz = sampleRate, channels = 1)
        val impulse = ShortArray(100) { if (it == 0) 20_000 else 0 }
        val config = AudioBusDspConfig(
            noiseGateEnabled = false,
            compressorEnabled = false,
            eqEnabled = false,
            limiterEnabled = false,
        )

        val delayed = dsp.processBlock(impulse, gainLinear = 1f, delayMs = 25, config = config)
        assertThat(delayed.samples[0].toInt()).isEqualTo(0)
        assertThat(delayed.samples[25].toInt()).isEqualTo(20_000)
    }

    @Test
    fun `compressor and 5-band EQ process sine wave without NaN or clipping overflow`() {
        val dsp = AudioBusDspProcessor(sampleRateHz = 48_000, channels = 1)
        val sine = ShortArray(1024) { i ->
            (sin(2.0 * PI * 1000.0 * i / 48_000.0) * 28_000.0).toInt().toShort()
        }
        val config = AudioBusDspConfig(
            noiseGateEnabled = false,
            compressorEnabled = true,
            compressorThresholdDb = -18f,
            compressorRatio = 4.0f,
            eqEnabled = true,
            eq = FiveBandEqSettings(band80HzDb = -3f, band1kHzDb = 4f, band12kHzDb = 2f),
            limiterEnabled = true,
            limiterCeilingDb = -1.0f,
        )

        val out = dsp.processBlock(sine, gainLinear = 1f, delayMs = 0, config = config)
        assertThat(out.rmsDbfs).isGreaterThan(-30f)
        assertThat(out.peakDbfs).isAtMost(-0.9f)
    }

    @Test
    fun `feedback loop guard blocks speaker and Bluetooth SCO monitoring and allows wired or USB headphones`() {
        val speakerResult = AudioFeedbackLoopGuard.evaluateMonitoringSafety(
            hasWiredHeadphones = false,
            hasUsbHeadsetOutput = false,
            isBluetoothScoActive = false,
        )
        assertThat(speakerResult.first).isFalse()
        assertThat(speakerResult.second).contains("feedback")

        val btScoResult = AudioFeedbackLoopGuard.evaluateMonitoringSafety(
            hasWiredHeadphones = true,
            hasUsbHeadsetOutput = false,
            isBluetoothScoActive = true,
        )
        assertThat(btScoResult.first).isFalse()

        val wiredResult = AudioFeedbackLoopGuard.evaluateMonitoringSafety(
            hasWiredHeadphones = true,
            hasUsbHeadsetOutput = false,
            isBluetoothScoActive = false,
        )
        assertThat(wiredResult.first).isTrue()
        assertThat(wiredResult.second).isNull()
    }
}
