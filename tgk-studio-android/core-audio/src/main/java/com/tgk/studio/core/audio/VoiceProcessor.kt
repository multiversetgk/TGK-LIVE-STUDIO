package com.tgk.studio.core.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** One-tap voice looks. Keeps the app simple: no 20 sliders, just a clean "Voice" choice. */
enum class VoicePreset { OFF, CLEAR, STUDIO, LOUD;
    companion object {
        fun fromName(name: String?): VoicePreset = entries.firstOrNull { it.name == name } ?: CLEAR
    }
}

/**
 * Mic "voice" chain for live streaming (interleaved 16-bit PCM, any channel count):
 * low-cut -> soft noise gate -> tone EQ -> compressor (soft knee) -> limiter.
 * Pure Kotlin, a few multiplies per sample, so it is cheap on mid-range phones.
 */
class VoiceProcessor(private val sampleRateHz: Int = 48_000, private val channels: Int = 2) {

    private class Biquad {
        var b0 = 1f; var b1 = 0f; var b2 = 0f; var a1 = 0f; var a2 = 0f
        private var z1 = 0f; private var z2 = 0f
        fun process(x: Float): Float {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }
        fun reset() { z1 = 0f; z2 = 0f }
        fun set(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) {
            this.b0 = (b0 / a0).toFloat(); this.b1 = (b1 / a0).toFloat(); this.b2 = (b2 / a0).toFloat()
            this.a1 = (a1 / a0).toFloat(); this.a2 = (a2 / a0).toFloat()
        }
    }

    private data class EqBand(val hz: Double, val gainDb: Double, val q: Double)

    private data class Params(
        val hpfHz: Double,
        val gateThresholdDb: Float,
        val gateFloorDb: Float,
        val eq: List<EqBand>,
        val compThresholdDb: Float,
        val compRatio: Float,
        val kneeDb: Float,
        val makeupDb: Float,
        val ceilingDb: Float,
    )

    private fun paramsFor(preset: VoicePreset): Params? = when (preset) {
        VoicePreset.OFF -> null
        VoicePreset.CLEAR -> Params(
            hpfHz = 90.0, gateThresholdDb = -54f, gateFloorDb = -12f,
            eq = listOf(EqBand(3500.0, 1.5, 0.9)),
            compThresholdDb = -22f, compRatio = 2.5f, kneeDb = 8f, makeupDb = 3f, ceilingDb = -1.5f,
        )
        VoicePreset.STUDIO -> Params(
            hpfHz = 100.0, gateThresholdDb = -50f, gateFloorDb = -18f,
            eq = listOf(EqBand(180.0, 1.5, 0.8), EqBand(3500.0, 3.0, 0.9), EqBand(10000.0, 2.0, 0.7)),
            compThresholdDb = -24f, compRatio = 3.5f, kneeDb = 8f, makeupDb = 5f, ceilingDb = -1.5f,
        )
        VoicePreset.LOUD -> Params(
            hpfHz = 120.0, gateThresholdDb = -46f, gateFloorDb = -24f,
            eq = listOf(EqBand(3500.0, 4.0, 0.9), EqBand(8000.0, 1.5, 0.7)),
            compThresholdDb = -26f, compRatio = 4f, kneeDb = 6f, makeupDb = 7f, ceilingDb = -1.5f,
        )
    }

    private var current: VoicePreset = VoicePreset.OFF
    private var params: Params? = null
    private var hpf = Array(channels) { Biquad() }
    private var eqChains: Array<Array<Biquad>> = Array(channels) { emptyArray() }

    private val sr = sampleRateHz.toDouble()
    private fun coef(ms: Double): Float = exp(-1.0 / (ms * 0.001 * sr)).toFloat()

    private val detAttack = coef(1.0)
    private val detRelease = coef(50.0)
    private val gateGainAttack = 1f - coef(5.0)
    private val gateGainRelease = 1f - coef(120.0)
    private val gateHoldSamples = (0.10 * sr).toInt()
    private val compAttack = coef(8.0)
    private val compRelease = coef(120.0)
    private val limRelease = 1f - coef(60.0)

    private var gateDet = 0f
    private var gateGain = 1f
    private var holdLeft = 0
    private var compEnvDb = -96f
    private var limGain = 1f

    private fun configure(preset: VoicePreset) {
        current = preset
        params = paramsFor(preset)
        gateDet = 0f; gateGain = 1f; holdLeft = 0; compEnvDb = -96f; limGain = 1f
        val p = params ?: return
        for (c in 0 until channels) {
            hpf[c].reset(); setHighPass(hpf[c], p.hpfHz)
            eqChains[c] = Array(p.eq.size) { i -> Biquad().also { setPeaking(it, p.eq[i]) } }
        }
    }

    private fun setHighPass(b: Biquad, hz: Double) {
        val w0 = 2.0 * PI * hz / sr
        val alpha = sin(w0) / (2.0 * 0.7071)
        val cosW = cos(w0)
        b.set((1 + cosW) / 2, -(1 + cosW), (1 + cosW) / 2, 1 + alpha, -2 * cosW, 1 - alpha)
    }

    private fun setPeaking(b: Biquad, band: EqBand) {
        val a = 10.0.pow(band.gainDb / 40.0)
        val w0 = 2.0 * PI * band.hz / sr
        val alpha = sin(w0) / (2.0 * band.q)
        val cosW = cos(w0)
        b.set(1 + alpha * a, -2 * cosW, 1 - alpha * a, 1 + alpha / a, -2 * cosW, 1 - alpha / a)
    }

    private fun dbToLin(db: Float): Float = 10f.pow(db / 20f)

    /** Processes one block. Not thread-safe: call from the single mic thread. */
    fun process(input: ShortArray, preset: VoicePreset): ShortArray {
        if (preset == VoicePreset.OFF || input.isEmpty()) {
            if (current != VoicePreset.OFF) configure(VoicePreset.OFF)
            return input
        }
        if (preset != current) configure(preset)
        val p = params ?: return input
        val out = ShortArray(input.size)
        val gateThr = dbToLin(p.gateThresholdDb)
        val gateFloor = dbToLin(p.gateFloorDb)
        val makeup = p.makeupDb
        val ceiling = dbToLin(p.ceilingDb)
        val frames = input.size / channels
        val x = FloatArray(channels)
        var i = 0
        for (f in 0 until frames) {
            // 1) low-cut + level detection (linked across channels so the stereo image stays put)
            var peak = 0f
            for (c in 0 until channels) {
                val s = hpf[c].process(input[i + c] / 32768f)
                x[c] = s
                val a = abs(s)
                if (a > peak) peak = a
            }
            // 2) soft gate: fades the room noise down (not to silence) when you are not talking
            gateDet += (peak - gateDet) * (if (peak > gateDet) 1f - detAttack else 1f - detRelease)
            if (gateDet >= gateThr) holdLeft = gateHoldSamples else if (holdLeft > 0) holdLeft--
            val gateTarget = if (gateDet >= gateThr || holdLeft > 0) 1f else gateFloor
            gateGain += (gateTarget - gateGain) * (if (gateTarget > gateGain) gateGainAttack else gateGainRelease)

            // 3) tone EQ, then compressor level detection on the result
            var postPeak = 0f
            for (c in 0 until channels) {
                var s = x[c] * gateGain
                for (bq in eqChains[c]) s = bq.process(s)
                x[c] = s
                val a = abs(s)
                if (a > postPeak) postPeak = a
            }
            val levelDb = if (postPeak < 1e-5f) -100f else 20f * log10(postPeak)
            compEnvDb += (levelDb - compEnvDb) * (1f - (if (levelDb > compEnvDb) compAttack else compRelease))
            val over = compEnvDb - p.compThresholdDb
            val gr = when {
                2f * over < -p.kneeDb -> 0f
                2f * abs(over) <= p.kneeDb -> (1f / p.compRatio - 1f) * (over + p.kneeDb / 2f).let { it * it } / (2f * p.kneeDb)
                else -> (1f / p.compRatio - 1f) * over
            }
            val gain = dbToLin(gr + makeup)

            // 4) limiter: never above the ceiling, quick to grab, gentle to let go
            var framePeak = 0f
            for (c in 0 until channels) {
                x[c] *= gain
                val a = abs(x[c])
                if (a > framePeak) framePeak = a
            }
            val limTarget = if (framePeak * limGain > ceiling) ceiling / framePeak else 1f
            limGain = if (limTarget < limGain) limTarget else limGain + (1f - limGain) * limRelease
            for (c in 0 until channels) {
                val y = (x[c] * limGain).coerceIn(-0.98f, 0.98f)
                out[i + c] = (y * 32767f).roundToInt().toShort()
            }
            i += channels
        }
        // Odd tail (should not happen): pass through.
        while (i < input.size) { out[i] = input[i]; i++ }
        return out
    }
}
