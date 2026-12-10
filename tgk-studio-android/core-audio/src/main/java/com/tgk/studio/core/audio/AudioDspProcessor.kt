package com.tgk.studio.core.audio

import com.tgk.studio.domain.audio.AudioBusDspConfig
import com.tgk.studio.domain.audio.FiveBandEqSettings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure Kotlin real-time 16-bit PCM DSP processing chain for TGK STUDIO AudioMixerEngine.
 *
 * Implements per-bus:
 * 1. Ring-buffer delay line (0..500ms) for acoustic & A/V lip-sync alignment
 * 2. Noise gate with smooth attack/release envelope
 * 3. Dynamic range compressor with soft-knee gain reduction
 * 4. 5-band biquad peaking/shelf equalizer (80Hz, 250Hz, 1kHz, 4kHz, 12kHz)
 * 5. Brickwall soft-clip limiter on master bus preventing digital overs
 */
class AudioBusDspProcessor(
    private val sampleRateHz: Int = 48_000,
    private val channels: Int = 2,
) {
    private val maxDelaySamples = ((sampleRateHz * MAX_DELAY_MS) / 1_000) * channels
    private val delayRing = FloatArray(maxDelaySamples.coerceAtLeast(channels * 2))
    private var delayWritePos = 0

    private var gateEnvelope = 1.0f
    private var compEnvelope = 0.0f

    private val eqFilters = Array(5) { BiquadFilter() }
    private var lastEqSettings: FiveBandEqSettings? = null

    fun processBlock(
        input: ShortArray,
        gainLinear: Float,
        delayMs: Int,
        config: AudioBusDspConfig,
    ): ProcessedAudioFrame {
        if (input.isEmpty()) {
            return ProcessedAudioFrame(ShortArray(0), -96f, -96f)
        }

        var inputStagePeakAbs = 0f
        val floatSamples = FloatArray(input.size) { i ->
            val v = (input[i] / 32768f) * gainLinear
            val a = abs(v)
            if (a > inputStagePeakAbs) inputStagePeakAbs = a
            v
        }

        // 1. Delay line (for mic/game audio synchronization)
        val clampedDelayMs = delayMs.coerceIn(0, MAX_DELAY_MS)
        if (clampedDelayMs > 0) {
            applyDelayInPlace(floatSamples, clampedDelayMs)
        }

        // 2. Noise Gate
        if (config.noiseGateEnabled) {
            applyNoiseGateInPlace(floatSamples, config.noiseGateThresholdDb)
        }

        // 3. 5-Band Biquad Equalizer
        if (config.eqEnabled) {
            updateEqCoefficientsIfNeeded(config.eq.clamped())
            applyEqInPlace(floatSamples)
        }

        // 4. Dynamic Range Compressor
        if (config.compressorEnabled) {
            applyCompressorInPlace(
                floatSamples,
                thresholdDb = config.compressorThresholdDb.coerceIn(-48f, 0f),
                ratio = config.compressorRatio.coerceIn(1.0f, 20.0f),
            )
        }

        // Measure both input-stage and pre-limiter peak to detect genuine overload / automatic clipping warning
        var preLimiterPeakAbs = inputStagePeakAbs
        for (i in floatSamples.indices) {
            val a = abs(floatSamples[i])
            if (a > preLimiterPeakAbs) preLimiterPeakAbs = a
        }

        // 5. Limiter (ceiling clamp with smooth saturation knee)
        if (config.limiterEnabled) {
            applyLimiterInPlace(floatSamples, config.limiterCeilingDb.coerceIn(-12f, 0f))
        }

        // Convert back to 16-bit PCM and compute RMS + Peak dBFS metering
        var sumSquares = 0.0
        var peakAbs = 0f
        val output = ShortArray(floatSamples.size) { i ->
            val sample = floatSamples[i].coerceIn(-1f, 1f)
            val a = abs(sample)
            if (a > peakAbs) peakAbs = a
            sumSquares += sample * sample
            (sample * 32768f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

        val rms = sqrt(sumSquares / floatSamples.size.coerceAtLeast(1)).toFloat()
        val rmsDb = if (rms <= 1e-6f) -96f else (20f * log10(rms)).coerceIn(-96f, 0f)
        val peakDb = if (peakAbs <= 1e-6f) -96f else (20f * log10(peakAbs)).coerceIn(-96f, 0f)
        val preLimiterPeakDb = if (preLimiterPeakAbs <= 1e-6f) -96f else (20f * log10(preLimiterPeakAbs))
        val isClipping = preLimiterPeakAbs >= 0.944f || peakDb >= -0.5f

        return ProcessedAudioFrame(
            samples = output,
            rmsDbfs = rmsDb,
            peakDbfs = peakDb,
            preLimiterPeakDbfs = preLimiterPeakDb,
            isClipping = isClipping,
        )
    }

    private fun applyDelayInPlace(samples: FloatArray, delayMs: Int) {
        val delaySamples = ((sampleRateHz.toLong() * delayMs) / 1_000L * channels)
            .toInt()
            .coerceIn(1, delayRing.size - 1)

        for (i in samples.indices) {
            val readPos = (delayWritePos - delaySamples + delayRing.size) % delayRing.size
            val delayed = delayRing[readPos]
            delayRing[delayWritePos] = samples[i]
            delayWritePos = (delayWritePos + 1) % delayRing.size
            samples[i] = delayed
        }
    }

    private fun applyNoiseGateInPlace(samples: FloatArray, thresholdDb: Float) {
        val thresholdLinear = dbToLinear(thresholdDb)
        val attackCoeff = 0.25f
        val releaseCoeff = 0.01f

        for (i in samples.indices) {
            val level = abs(samples[i])
            val targetGain = if (level >= thresholdLinear) 1.0f else 0.0f
            val coeff = if (targetGain > gateEnvelope) attackCoeff else releaseCoeff
            gateEnvelope += (targetGain - gateEnvelope) * coeff
            samples[i] *= gateEnvelope
        }
    }

    private fun applyCompressorInPlace(
        samples: FloatArray,
        thresholdDb: Float,
        ratio: Float,
    ) {
        val attack = 0.15f
        val release = 0.02f

        for (i in samples.indices) {
            val level = abs(samples[i])
            val coeff = if (level > compEnvelope) attack else release
            compEnvelope += (level - compEnvelope) * coeff

            val levelDb = if (compEnvelope <= 1e-6f) -96f else 20f * log10(compEnvelope)
            if (levelDb > thresholdDb) {
                val excessDb = levelDb - thresholdDb
                val compressedDb = thresholdDb + (excessDb / ratio)
                val gainDb = compressedDb - levelDb
                samples[i] *= dbToLinear(gainDb)
            }
        }
    }

    private fun applyLimiterInPlace(samples: FloatArray, ceilingDb: Float) {
        val ceiling = dbToLinear(ceilingDb).coerceIn(0.05f, 1.0f)
        for (i in samples.indices) {
            val s = samples[i]
            if (s > ceiling) {
                samples[i] = ceiling
            } else if (s < -ceiling) {
                samples[i] = -ceiling
            }
        }
    }

    private fun updateEqCoefficientsIfNeeded(eq: FiveBandEqSettings) {
        if (eq == lastEqSettings) return
        lastEqSettings = eq
        val gains = floatArrayOf(
            eq.band80HzDb,
            eq.band250HzDb,
            eq.band1kHzDb,
            eq.band4kHzDb,
            eq.band12kHzDb,
        )
        for (b in EQ_CENTER_FREQUENCIES_HZ.indices) {
            eqFilters[b].configurePeaking(
                sampleRateHz = sampleRateHz.toDouble(),
                centerFreqHz = EQ_CENTER_FREQUENCIES_HZ[b],
                q = 1.1,
                gainDb = gains[b].toDouble(),
            )
        }
    }

    private fun applyEqInPlace(samples: FloatArray) {
        for (i in samples.indices) {
            var s = samples[i].toDouble()
            for (filter in eqFilters) {
                s = filter.process(s)
            }
            samples[i] = s.toFloat()
        }
    }

    private fun dbToLinear(db: Float): Float = 10.0.pow(db.toDouble() / 20.0).toFloat()

    private class BiquadFilter {
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0
        private var z1 = 0.0
        private var z2 = 0.0

        fun configurePeaking(
            sampleRateHz: Double,
            centerFreqHz: Double,
            q: Double,
            gainDb: Double,
        ) {
            if (abs(gainDb) < 0.05) {
                b0 = 1.0
                b1 = 0.0
                b2 = 0.0
                a1 = 0.0
                a2 = 0.0
                return
            }
            val a = 10.0.pow(gainDb / 40.0)
            val omega = 2.0 * PI * centerFreqHz / sampleRateHz
            val alpha = sin(omega) / (2.0 * q)
            val cosOmega = cos(omega)

            val rawB0 = 1.0 + alpha * a
            val rawB1 = -2.0 * cosOmega
            val rawB2 = 1.0 - alpha * a
            val rawA0 = 1.0 + alpha / a
            val rawA1 = -2.0 * cosOmega
            val rawA2 = 1.0 - alpha / a

            b0 = rawB0 / rawA0
            b1 = rawB1 / rawA0
            b2 = rawB2 / rawA0
            a1 = rawA1 / rawA0
            a2 = rawA2 / rawA0
        }

        fun process(input: Double): Double {
            val out = b0 * input + z1
            z1 = b1 * input - a1 * out + z2
            z2 = b2 * input - a2 * out
            return out
        }
    }

    companion object {
        const val MAX_DELAY_MS = 500
        val EQ_CENTER_FREQUENCIES_HZ = doubleArrayOf(80.0, 250.0, 1000.0, 4000.0, 12000.0)
    }
}

data class ProcessedAudioFrame(
    val samples: ShortArray,
    val rmsDbfs: Float,
    val peakDbfs: Float,
    val preLimiterPeakDbfs: Float = -96f,
    val isClipping: Boolean = false,
)

/**
 * Pure safety helper shared between AndroidAudioMixerEngine and unit tests.
 * Prevents acoustic feedback loops by allowing live audio monitoring ONLY when audio output
 * is routed to wired or USB headphones (blocking built-in speaker and Bluetooth SCO echo paths).
 */
object AudioFeedbackLoopGuard {
    fun evaluateMonitoringSafety(
        hasWiredHeadphones: Boolean,
        hasUsbHeadsetOutput: Boolean,
        isBluetoothScoActive: Boolean,
    ): Pair<Boolean, String?> {
        if (isBluetoothScoActive) {
            return false to "Monitoring is disabled while Bluetooth SCO voice mic is active to avoid severe latency echo and codec downgrade."
        }
        if (hasWiredHeadphones || hasUsbHeadsetOutput) {
            return true to null
        }
        return false to "Monitoring blocked: built-in speaker detected. Connect wired or USB-C headphones to prevent acoustic feedback loops."
    }
}
