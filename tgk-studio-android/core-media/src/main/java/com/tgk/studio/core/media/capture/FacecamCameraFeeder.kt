package com.tgk.studio.core.media.capture

import com.tgk.studio.core.i18n.TgkI18n
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Size
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Feeds a camera preview (facecam) into a Surface owned by the GL compositor.
 * Uses its own always-RESUMED lifecycle so the camera keeps running while the user is inside the game
 * (the app is in the background but the foreground service holds the camera type).
 */
class FacecamCameraFeeder(private val context: Context) {

    private val mainExecutor = ContextCompat.getMainExecutor(context)
    private var provider: ProcessCameraProvider? = null
    private var owner: AlwaysResumedOwner? = null

    @Volatile var isRunning: Boolean = false
        private set

    private class AlwaysResumedOwner : LifecycleOwner {
        private val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
        fun resume() { registry.currentState = Lifecycle.State.RESUMED }
        fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
    }

    /** [onResolution] reports the real camera buffer size once CameraX picks it. */
    suspend fun start(
        surface: Surface,
        front: Boolean,
        onResolution: (width: Int, height: Int) -> Unit,
    ): TgkResult<Unit> {
        stop()
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "CAMERA_PERMISSION_DENIED",
                    userMessage = TgkI18n.t("Allow the Camera permission for Facecam.", "Facecam ke liye Camera permission allow karo."),
                ),
            )
        }
        return try {
            val cameraProvider = awaitProvider()
            val selector = CameraSelector.Builder()
                .requireLensFacing(if (front) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK)
                .build()
            if (!cameraProvider.hasCamera(selector)) {
                return TgkResult.Failure(
                    TgkError.Hardware(code = "FACECAM_LENS_UNAVAILABLE", userMessage = TgkI18n.t("This camera was not found on this phone.", "Ye camera is phone par nahi mila.")),
                )
            }
            val resolution = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                )
                .build()
            val preview = Preview.Builder().setResolutionSelector(resolution).build()
            val lifecycleOwner = AlwaysResumedOwner()
            suspendCancellableCoroutine<Unit> { cont ->
                mainExecutor.execute {
                    try {
                        preview.setSurfaceProvider(mainExecutor) { request ->
                            onResolution(request.resolution.width, request.resolution.height)
                            request.provideSurface(surface, mainExecutor) { }
                        }
                        lifecycleOwner.resume()
                        // No unbindAll(): the master camera source (if any) must stay bound.
                        cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
                        provider = cameraProvider
                        owner = lifecycleOwner
                        isRunning = true
                        if (cont.isActive) cont.resume(Unit)
                    } catch (ex: Exception) {
                        if (cont.isActive) cont.resumeWithException(ex)
                    }
                }
            }
            TgkResult.Success(Unit)
        } catch (ex: Exception) {
            stop()
            TgkResult.Failure(
                TgkError.Hardware(
                    code = "FACECAM_BIND_FAILED",
                    userMessage = TgkI18n.t("Facecam did not start (the camera may be busy).", "Facecam start nahi hua (camera busy ho sakta hai)."),
                ),
            )
        }
    }

    fun stop() {
        isRunning = false
        val o = owner
        owner = null
        provider = null
        if (o != null) {
            mainExecutor.execute { runCatching { o.destroy() } }
        }
    }

    private suspend fun awaitProvider(): ProcessCameraProvider = suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                if (cont.isActive) cont.resume(future.get())
            } catch (ex: Exception) {
                if (cont.isActive) cont.resumeWithException(ex)
            }
        }, mainExecutor)
    }
}
