package com.tgk.studio.core.media.capture

import java.util.concurrent.atomic.AtomicLong

/**
 * Tiny, process-wide read-out of what the screen capture is really delivering. It exists so a streamer can see
 * (in the floating panel's Stats tab, on top of the game) whether Android is sending game frames at all, which is
 * the difference between "Android blocks this app" and "TGK drops the picture".
 */
object CaptureDiagnostics {
    /** Real frames handed over by Android's MediaProjection (repeat/heartbeat frames are not counted). */
    val sourceFrames = AtomicLong(0L)

    /** Null = Android never reported (full-screen capture normally doesn't), true/false = captured app visible. */
    @Volatile var contentVisible: Boolean? = null

    @Volatile var capturedWidth: Int = 0
    @Volatile var capturedHeight: Int = 0
    @Volatile var captureStarted: Boolean = false
    @Volatile var masterWidth: Int = 0
    @Volatile var masterHeight: Int = 0
    @Volatile var screenHidden: Boolean = false
    @Volatile var lastGlError: Int = 0
    @Volatile var hasRealFrame: Boolean = false
    @Volatile var texRotated90: Boolean = false

    fun reset() {
        sourceFrames.set(0L)
        contentVisible = null
        capturedWidth = 0
        capturedHeight = 0
        captureStarted = false
        screenHidden = false
        lastGlError = 0
        hasRealFrame = false
        texRotated90 = false
    }
}
