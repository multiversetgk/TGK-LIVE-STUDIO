package com.tgk.studio.core.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AudioPcmMixerTest {

    @Test
    fun `mix sums mic and internal channels with gain and clamps without wraparound`() {
        val mic = MixerInputChannel(
            samples = shortArrayOf(10_000, 25_000, -25_000),
            gainDb = 0f,
            isMuted = false,
        )
        val internal = MixerInputChannel(
            samples = shortArrayOf(5_000, 20_000, -20_000),
            gainDb = 0f,
            isMuted = false,
        )

        val mixed = AudioPcmMixer.mix(listOf(mic, internal))

        assertThat(mixed[0]).isEqualTo(15_000.toShort())
        assertThat(mixed[1]).isEqualTo(Short.MAX_VALUE)
        assertThat(mixed[2]).isEqualTo(Short.MIN_VALUE)
    }

    @Test
    fun `muted channel contributes silence while preserving frame length`() {
        val muted = MixerInputChannel(
            samples = shortArrayOf(12_000, -12_000),
            isMuted = true,
        )
        val mixed = AudioPcmMixer.mix(listOf(muted))
        assertThat(mixed.toList()).containsExactly(0.toShort(), 0.toShort()).inOrder()
    }

    @Test
    fun `computes silent floor and little endian PCM byte packing accurately`() {
        assertThat(AudioPcmMixer.computeRmsDbfs(shortArrayOf(0, 0, 0))).isEqualTo(-96f)
        val bytes = AudioPcmMixer.shortsToLittleEndianBytes(shortArrayOf(0x1234))
        assertThat(bytes[0]).isEqualTo(0x34.toByte())
        assertThat(bytes[1]).isEqualTo(0x12.toByte())
    }
}
