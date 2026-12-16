package com.tgk.studio.core.media.capture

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
import androidx.lifecycle.LifecycleOwner
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Real Android CameraX capture source routing frames directly into the OpenGL ES compositor's
 * SurfaceTexture Surface. Explicitly verifies CAMERA permission before binding ProcessCameraProvider.
 */
class CameraXCaptureSource(
    private val context: Context,
    private val lifecycleOwnerProvider: () -> LifecycleOwner?,
    private val lensFacing: Int = CameraSelector.LENS_FACING_BACK,
) : VideoCaptureSource {

    private val active = AtomicBoolean(false)
    private var cameraProvider: ProcessCameraProvider? = null
    @Volatile private var boundCamera: androidx.camera.core.Camera? = null
    private val mainExecutor: Executor = ContextCompat.getMainExecutor(context)

    override val isActive: Boolean
        get() = active.get()

    override suspend fun startCapture(
        targetSurface: Surface,
        width: Int,
        height: Int,
        densityDpi: Int,
    ): TgkResult<Unit> {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return TgkResult.Failure(
                TgkError.Authentication(
                    code = "CAMERA_PERMISSION_DENIED",
                    userMessage = "Camera permission is required before starting CameraX capture.",
                ),
            )
        }

        val owner = lifecycleOwnerProvider()
            ?: return TgkResult.Failure(
                TgkError.Hardware(
                    code = "LIFECYCLE_OWNER_UNAVAILABLE",
                    userMessage = "No active Android LifecycleOwner is attached for CameraX binding.",
                ),
            )

        if (!targetSurface.isValid) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "INVALID_CAPTURE_SURFACE",
                    userMessage = "Compositor input surface is invalid for CameraX output.",
                ),
            )
        }

        return try {
            val provider = awaitCameraProvider()
            val selector = CameraSelector.Builder()
                .requireLensFacing(lensFacing)
                .build()

            if (!provider.hasCamera(selector)) {
                return TgkResult.Failure(
                    TgkError.Hardware(
                        code = "CAMERA_LENS_UNAVAILABLE",
                        userMessage = "Requested camera lens is not available on this device.",
                    ),
                )
            }

            val resolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(width, height),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                    ),
                )
                .build()

            val previewUseCase = Preview.Builder()
                .setResolutionSelector(resolutionSelector)
                .build()

            suspendCancellableCoroutine<Unit> { continuation ->
                mainExecutor.execute {
                    try {
                        previewUseCase.setSurfaceProvider(mainExecutor) { request ->
                            request.provideSurface(targetSurface, mainExecutor) {
                                // Surface release is owned by GlEsVideoCompositor.release().
                            }
                        }
                        provider.unbindAll()
                        boundCamera = provider.bindToLifecycle(owner, selector, previewUseCase)
                        cameraProvider = provider
                        active.set(true)
                        if (continuation.isActive) continuation.resume(Unit)
                    } catch (ex: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(ex)
                    }
                }
            }
            TgkResult.Success(Unit)
        } catch (_: Exception) {
            stopCapture()
            TgkResult.Failure(
                TgkError.Hardware(
                    code = "CAMERAX_BIND_FAILED",
                    userMessage = "Unable to bind CameraX pipeline to the OpenGL ES surface.",
                ),
            )
        }
    }

    override fun setTorch(on: Boolean): Boolean {
        val cam = boundCamera ?: return false
        if (!cam.cameraInfo.hasFlashUnit()) return false
        mainExecutor.execute { runCatching { cam.cameraControl.enableTorch(on) } }
        return true
    }

    override suspend fun stopCapture() {
        active.set(false)
        boundCamera = null
        val provider = cameraProvider ?: return
        cameraProvider = null
        mainExecutor.execute {
            runCatching { provider.unbindAll() }
        }
    }

    private suspend fun awaitCameraProvider(): ProcessCameraProvider =
        suspendCancellableCoroutine { continuation ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener(
                {
                    try {
                        if (continuation.isActive) {
                            continuation.resume(future.get())
                        }
                    } catch (ex: Exception) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(ex)
                        }
                    }
                },
                mainExecutor,
            )
        }
}
