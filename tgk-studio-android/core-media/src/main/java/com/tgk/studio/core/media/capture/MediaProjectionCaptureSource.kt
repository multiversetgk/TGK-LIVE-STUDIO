package com.tgk.studio.core.media.capture

import com.tgk.studio.core.i18n.TgkI18n
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.view.Surface
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real Android MediaProjection + VirtualDisplay screen capture source for Gaming Screencast.
 *
 * Android 14/15 Compliance:
 * - Registers MediaProjection.Callback BEFORE createVirtualDisplay() (API 34+ requirement).
 * - Handles onStop() user/system revocation immediately with guaranteed VirtualDisplay release.
 * - Handles onCapturedContentResize() for live portrait <-> landscape game orientation transitions.
 * - Handles onCapturedContentVisibilityChanged() to honor Android protected/hidden window rules
 *   without ever attempting to bypass FLAG_SECURE.
 */
class MediaProjectionCaptureSource(
    private val mediaProjectionProvider: () -> MediaProjection?,
    private val onProjectionRevoked: () -> Unit,
    private val onCapturedSizeChanged: (width: Int, height: Int) -> Unit = { _, _ -> },
    private val onCapturedContentVisibilityChanged: (isVisible: Boolean) -> Unit = {},
    private val callbackHandler: Handler = Handler(Looper.getMainLooper()),
) : VideoCaptureSource {

    private val active = AtomicBoolean(false)
    private var virtualDisplay: VirtualDisplay? = null
    private var activeProjection: MediaProjection? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            releaseResources(stopProjection = false)
            onProjectionRevoked()
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            if (width > 0 && height > 0) {
                CaptureDiagnostics.capturedWidth = width
                CaptureDiagnostics.capturedHeight = height
                onCapturedSizeChanged(width, height)
            }
        }

        override fun onCapturedContentVisibilityChanged(isVisible: Boolean) {
            // Must be qualified: unqualified, this resolves to this very override and recurses forever (StackOverflow).
            CaptureDiagnostics.contentVisible = isVisible
            this@MediaProjectionCaptureSource.onCapturedContentVisibilityChanged(isVisible)
        }
    }

    override val isActive: Boolean
        get() = active.get()

    override suspend fun startCapture(
        targetSurface: Surface,
        width: Int,
        height: Int,
        densityDpi: Int,
    ): TgkResult<Unit> {
        val projection = mediaProjectionProvider()
            ?: return TgkResult.Failure(
                TgkError.Authentication(
                    code = "MEDIA_PROJECTION_CONSENT_REQUIRED",
                    userMessage = "Screen capture permission has not been granted by the user.",
                ),
            )

        if (!targetSurface.isValid) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "INVALID_CAPTURE_SURFACE",
                    userMessage = "Compositor input surface is not valid for VirtualDisplay output.",
                ),
            )
        }

        return try {
            releaseResources(stopProjection = false)
            // Android 14+ (API 34+) throws IllegalStateException if callback is not registered first.
            projection.registerCallback(projectionCallback, callbackHandler)
            val display = projection.createVirtualDisplay(
                VIRTUAL_DISPLAY_NAME,
                width,
                height,
                densityDpi.coerceAtLeast(160),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                targetSurface,
                null,
                callbackHandler,
            )
            if (display == null) {
                projection.unregisterCallback(projectionCallback)
                return TgkResult.Failure(
                    TgkError.Hardware(
                        code = "VIRTUAL_DISPLAY_FAILED",
                        userMessage = "Android MediaProjection failed to allocate a VirtualDisplay.",
                    ),
                )
            }
            activeProjection = projection
            virtualDisplay = display
            active.set(true)
            CaptureDiagnostics.reset()
            CaptureDiagnostics.captureStarted = true
            TgkResult.Success(Unit)
        } catch (se: SecurityException) {
            releaseResources(stopProjection = false)
            TgkResult.Failure(
                TgkError.Authentication(
                    code = "MEDIA_PROJECTION_SECURITY_ERROR",
                    userMessage = TgkI18n.t("Allow screen capture again, then tap Go Live.", "Screen capture permission dobara allow karo, phir Go Live dabao."),
                ),
            )
        } catch (ex: Exception) {
            releaseResources(stopProjection = false)
            TgkResult.Failure(
                TgkError.Hardware(
                    code = "MEDIA_PROJECTION_START_FAILED",
                    userMessage = "Unable to start MediaProjection screen capture.",
                ),
            )
        }
    }

    /**
     * Dynamically resizes the active VirtualDisplay when a game switches between Portrait and Landscape
     * without terminating MediaProjection consent.
     */
    fun resizeCapture(width: Int, height: Int, densityDpi: Int) {
        if (!active.get() || width <= 0 || height <= 0) return
        runCatching {
            virtualDisplay?.resize(width, height, densityDpi.coerceAtLeast(160))
        }
    }

    override suspend fun stopCapture() {
        releaseResources(stopProjection = true)
    }

    private fun releaseResources(stopProjection: Boolean) {
        active.set(false)
        CaptureDiagnostics.captureStarted = false
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null

        val projection = activeProjection
        activeProjection = null
        if (projection != null) {
            runCatching { projection.unregisterCallback(projectionCallback) }
            if (stopProjection) {
                runCatching { projection.stop() }
            }
        }
    }

    private companion object {
        const val VIRTUAL_DISPLAY_NAME = "TgkStudioScreenCapture"
    }
}
