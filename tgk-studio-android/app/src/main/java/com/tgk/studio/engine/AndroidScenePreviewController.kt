package com.tgk.studio.engine

import android.view.Surface
import com.tgk.studio.core.media.gl.MultiTargetGlEsSceneCompositor
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.multioutput.MasterCaptureController
import com.tgk.studio.domain.multioutput.ScenePreviewController
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Attaches on-screen SurfaceViews as extra render targets of the single master scene compositor. */
@Singleton
class AndroidScenePreviewController @Inject constructor(
    private val sceneCompositor: MultiTargetGlEsSceneCompositor,
    private val masterCapture: AndroidMultiOutputMasterCapture,
) : ScenePreviewController {

    private val previewIds = ConcurrentHashMap.newKeySet<String>()

    override val isSceneRunning: Boolean
        get() = masterCapture.isRunning

    override fun attach(previewId: String, surface: Any, width: Int, height: Int): Boolean {
        val s = surface as? Surface ?: return false
        if (!masterCapture.isRunning || !s.isValid) return false
        val res = sceneCompositor.attachOutputSurface(
            pipelineId = "$PREFIX$previewId",
            encoderInputSurface = s,
            outputWidth = width,
            outputHeight = height,
            isPreview = true,
        )
        if (res is TgkResult.Success) previewIds += previewId
        return res is TgkResult.Success
    }

    override fun detach(previewId: String) {
        previewIds -= previewId
        sceneCompositor.detachOutputSurface("$PREFIX$previewId")
    }

    override suspend fun startPreviewCapture(): TgkResult<Unit> = (masterCapture as MasterCaptureController).ensureStarted()

    override suspend fun stopPreviewCapture() {
        val encoderTargets = sceneCompositor.attachedOutputCount() - previewIds.size
        if (encoderTargets <= 0) masterCapture.stopIfUnused()
    }

    private companion object {
        const val PREFIX = "preview-"
    }
}
