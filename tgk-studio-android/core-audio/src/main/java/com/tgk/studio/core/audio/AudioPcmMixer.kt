package com.tgk.studio.core.audio

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

data class MixerInputChannel(
    val samples: ShortArray,
    val gainDb: Float = 0f,
    val isMuted: Boolean = false,
)

/**
 * Pure Kotlin 16-bit PCM multi-bus mixer combining microphone and internal audio inputs
 * with dB gain scaling, mute isolation, hard-limit protection, and little-endian byte packing.
 */
object AudioPcmMixer {

    fun dbToLinear(gainDb: Float): Float = 10.0.pow(gainDb / 20.0).toFloat()

    fun mix(channels: List<MixerInputChannel>): ShortArray {
        val activeChannels = channels.filter { !it.isMuted && it.samples.isNotEmpty() }
        val maxLen = channels.maxOfOrNull { it.samples.size } ?: 0
        if (maxLen == 0) return ShortArray(0)
        if (activeChannels.isEmpty()) return ShortArray(maxLen)

        val output = ShortArray(maxLen)
        val scalars = activeChannels.map { dbToLinear(it.gainDb) }

        for (i in 0 until maxLen) {
            var sum = 0f
            for (c in activeChannels.indices) {
                val samples = activeChannels[c].samples
                if (i < samples.size) {
                    sum += samples[i] * scalars[c]
                }
            }
            output[i] = sum
                .coerceIn(Short.MIN_VALUE.toFloat(), Short.MAX_VALUE.toFloat())
                .toInt()
                .toShort()
        }
        return output
    }

    fun shortsToLittleEndianBytes(samples: ShortArray): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val v = samples[i].toInt()
            bytes[i * 2] = (v and 0xFF).toByte()
            bytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return bytes
    }

    fun computeRmsDbfs(samples: ShortArray): Float {
        if (samples.isEmpty()) return -96f
        var sumSq = 0.0
        for (sample in samples) {
            val normalized = sample / 32768.0
            sumSq += normalized * normalized
        }
        val rms = sqrt(sumSq / samples.size)
        if (rms <= 1e-6) return -96f
        return (20.0 * log10(rms)).toFloat().coerceIn(-96f, 0f)
    }
}
