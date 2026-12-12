package com.tgk.studio.domain.multioutput

/**
 * Draws the real composed scene (camera/screen + overlays) into on-screen surfaces so the user sees
 * exactly what the encoders get. `surface` is an android.view.Surface (typed Any to keep :domain JVM-only).
 */
interface ScenePreviewController {
    /** True once the master scene is running (camera/screen capture started). */
    val isSceneRunning: Boolean

    fun attach(previewId: String, surface: Any, width: Int, height: Int): Boolean
    fun detach(previewId: String)

    /** Starts camera/screen capture without going live, so the preview shows something before streaming. */
    suspend fun startPreviewCapture(): com.tgk.studio.core.result.TgkResult<Unit>

    /** Stops capture again if nothing is streaming or recording. */
    suspend fun stopPreviewCapture()
}
