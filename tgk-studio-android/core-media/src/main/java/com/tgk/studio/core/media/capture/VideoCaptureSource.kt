package com.tgk.studio.core.media.capture

import android.view.Surface
import com.tgk.studio.core.result.TgkResult

/**
 * Independent Capture Layer boundary.
 * Produces raw video frames into a GL ES input Surface without knowing anything
 * about encoding, RTMP transport, or Jetpack Compose UI.
 */
interface VideoCaptureSource {
    val isActive: Boolean

    suspend fun startCapture(
        targetSurface: Surface,
        width: Int,
        height: Int,
        densityDpi: Int,
    ): TgkResult<Unit>

    suspend fun stopCapture()

    /** Turns the camera flash on/off. Returns false if this source has no flash (front camera, screen). */
    fun setTorch(on: Boolean): Boolean = false
}
