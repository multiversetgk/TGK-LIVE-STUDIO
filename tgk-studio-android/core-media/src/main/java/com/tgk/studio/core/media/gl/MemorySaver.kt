package com.tgk.studio.core.media.gl

/**
 * "RAM saver": while the phone is low on memory (a heavy game / emulator is running), overlays are drawn with fewer pixels
 * and GIFs refresh less often. The picture stays the same shape, only a little softer, but uses much less RAM.
 * Switched on by the foreground service when Android reports low memory; switched off again when the next live starts.
 */
object MemorySaver {
    @Volatile var active: Boolean = false

    /** Largest overlay texture width (px) while the saver is on. */
    const val MAX_BOX_PX = 720f

    /** How often a GIF frame is refreshed (ms): 50 normally, 100 while saving RAM. */
    fun gifStepMs(): Long = if (active) 100L else 50L
}
