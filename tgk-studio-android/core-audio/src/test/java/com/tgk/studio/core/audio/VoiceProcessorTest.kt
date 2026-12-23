package com.tgk.studio.core.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceProcessorTest {
    private fun sine(amp: Float, hz: Double, frames: Int, channels: Int = 2): ShortArray {
        val s = ShortArray(frames * channels)
        for (f in 0 until frames) {
            val v = (amp * 32767f * sin(2.0 * PI * hz * f / 48_000.0)).toInt().toShort()
            for (c in 0 until channels) s[f * channels + c] = v
        }
        return s
    }

    private fun rms(a: ShortArray, from: Int = 0): Double {
        var sum = 0.0
        for (i in from until a.size) sum += (a[i] / 32768.0).let { it * it }
        return sqrt(sum / (a.size - from))
    }

    private fun run(preset: VoicePreset, input: ShortArray): ShortArray {
        val vp = VoiceProcessor(48_000, 2)
        val out = ArrayList<Short>()
        var i = 0
        while (i < input.size) {
            val n = minOf(2048, input.size - i)
            out.addAll(vp.process(input.copyOfRange(i, i + n), preset).toList())
            i += n
        }
        return out.toShortArray()
    }

    @Test
    fun offIsBitExactBypass() {
        val input = sine(0.3f, 440.0, 4800)
        assertArrayEquals(input, run(VoicePreset.OFF, input))
    }

    @Test
    fun limiterKeepsLoudSignalBelowCeiling() {
        val out = run(VoicePreset.STUDIO, sine(1.0f, 300.0, 48_000))
        val peak = out.drop(4800).maxOf { abs(it.toInt()) } / 32768.0
        assertTrue("peak=$peak", peak <= 0.9)
    }

    @Test
    fun gateFadesRoomNoiseButKeepsSpeechLevelAudible() {
        val noise = sine(0.0015f, 1000.0, 48_000)
        val outNoise = run(VoicePreset.CLEAR, noise)
        assertTrue(rms(outNoise, outNoise.size / 2) < rms(noise, noise.size / 2) * 0.7)

        val speech = sine(0.1f, 1000.0, 48_000)
        val outSpeech = run(VoicePreset.CLEAR, speech)
        val ratio = rms(outSpeech, outSpeech.size / 2) / rms(speech, speech.size / 2)
        assertTrue("ratio=$ratio", ratio in 0.7..3.5)
    }

    @Test
    fun lowRumbleIsCut() {
        val rumble = sine(0.3f, 30.0, 48_000)
        val out = run(VoicePreset.STUDIO, rumble)
        assertTrue(rms(out, out.size / 2) < rms(rumble, rumble.size / 2) * 0.5)
    }
}
