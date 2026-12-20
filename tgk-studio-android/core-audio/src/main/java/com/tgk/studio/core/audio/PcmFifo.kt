package com.tgk.studio.core.audio

/**
 * Small thread-safe FIFO for interleaved 16-bit PCM.
 *
 * The game-audio capture and the mic capture run on separate threads with slightly different
 * chunk timing. Keeping only the "latest" game chunk dropped or repeated audio (crackle).
 * Here game audio is queued and the mic thread pulls exactly as many samples as it needs;
 * missing samples are zero-filled and the backlog is capped so latency never grows.
 */
class PcmFifo(private val maxSamples: Int) {
    private val buffer = ShortArray(maxSamples)
    private var start = 0
    private var size = 0

    @Synchronized
    fun write(samples: ShortArray) {
        if (samples.isEmpty()) return
        val src = if (samples.size > maxSamples) {
            samples.copyOfRange(samples.size - maxSamples, samples.size)
        } else {
            samples
        }
        val overflow = size + src.size - maxSamples
        if (overflow > 0) {
            start = (start + overflow) % maxSamples
            size -= overflow
        }
        var pos = (start + size) % maxSamples
        for (v in src) {
            buffer[pos] = v
            pos = (pos + 1) % maxSamples
        }
        size += src.size
    }

    /** Returns [count] samples; if fewer are queued the rest is silence. Null when nothing is queued. */
    @Synchronized
    fun read(count: Int): ShortArray? {
        if (size == 0 || count <= 0) return null
        val out = ShortArray(count)
        val n = minOf(count, size)
        for (i in 0 until n) {
            out[i] = buffer[(start + i) % maxSamples]
        }
        start = (start + n) % maxSamples
        size -= n
        return out
    }

    @Synchronized
    fun clear() {
        start = 0
        size = 0
    }
}
