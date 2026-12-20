package com.tgk.studio.core.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PcmFifoTest {
    @Test
    fun readsWhatWasWrittenInOrderAcrossChunks() {
        val fifo = PcmFifo(100)
        fifo.write(shortArrayOf(1, 2, 3))
        fifo.write(shortArrayOf(4, 5))
        assertArrayEquals(shortArrayOf(1, 2, 3, 4), fifo.read(4))
        assertArrayEquals(shortArrayOf(5, 0, 0, 0), fifo.read(4))
        assertNull(fifo.read(4))
    }

    @Test
    fun dropsOldestWhenBacklogExceedsCap() {
        val fifo = PcmFifo(4)
        fifo.write(shortArrayOf(1, 2, 3))
        fifo.write(shortArrayOf(4, 5, 6))
        assertArrayEquals(shortArrayOf(3, 4, 5, 6), fifo.read(4))
    }

    @Test
    fun clearEmptiesQueue() {
        val fifo = PcmFifo(8)
        fifo.write(shortArrayOf(1, 2))
        fifo.clear()
        assertNull(fifo.read(2))
    }
}
