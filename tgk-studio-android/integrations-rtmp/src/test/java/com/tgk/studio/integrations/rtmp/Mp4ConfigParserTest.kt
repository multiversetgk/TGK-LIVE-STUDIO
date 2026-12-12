package com.tgk.studio.integrations.rtmp

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class Mp4ConfigParserTest {

    @Test
    fun `splits sps and pps with 4 byte and 3 byte start codes`() {
        val data = byteArrayOf(0, 0, 0, 1, 0x67, 1, 2, 0, 0, 1, 0x68, 3)
        val nals = Mp4ConfigParser.splitAnnexB(data)
        assertThat(nals).hasSize(2)
        assertThat(nals[0]).isEqualTo(byteArrayOf(0, 0, 0, 1, 0x67, 1, 2))
        assertThat(nals[1]).isEqualTo(byteArrayOf(0, 0, 0, 1, 0x68, 3))
    }

    @Test
    fun `buffer without start code is returned as single unit`() {
        val data = byteArrayOf(0x67, 1, 2)
        assertThat(Mp4ConfigParser.splitAnnexB(data)).hasSize(1)
    }

    @Test
    fun `parses AAC LC 44100 stereo ASC`() {
        // objectType=2 (LC), freqIdx=4 (44100), channels=2 -> 0x12 0x10
        val parsed = Mp4ConfigParser.parseAsc(byteArrayOf(0x12, 0x10))
        assertThat(parsed).isEqualTo(44100 to 2)
    }

    @Test
    fun `parses AAC LC 48000 mono ASC`() {
        // objectType=2, freqIdx=3 (48000), channels=1 -> 0x11 0x88
        assertThat(Mp4ConfigParser.parseAsc(byteArrayOf(0x11, 0x88.toByte()))).isEqualTo(48000 to 1)
    }

    @Test
    fun `rejects too short or invalid ASC`() {
        assertThat(Mp4ConfigParser.parseAsc(byteArrayOf(0x12))).isNull()
        assertThat(Mp4ConfigParser.parseAsc(byteArrayOf(0x12, 0x00))).isNull()
    }
}
