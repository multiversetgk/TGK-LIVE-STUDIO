package com.tgk.studio.core.media.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import com.tgk.studio.domain.creator.CreatorOverlayLayer
import com.tgk.studio.domain.interaction.LiveEffectsState
import com.tgk.studio.domain.interaction.VtuberAvatarState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Single OpenGL ES 2.0 / EGL14 Scene Composition System driving multiple independent
 * MediaCodec encoder input surfaces from ONE master capture source.
 *
 * - Owns ONE EGLDisplay, ONE EGLContext, ONE OES input SurfaceTexture (CameraX or MediaProjection).
 * - Dynamically attaches/detaches per-profile EGLWindowSurfaces (e.g. 16:9 Landscape 1080p
 *   and 9:16 Portrait 720p simultaneously) without restarting master capture.
 * - Computes aspect-ratio-preserving center-crop MVP transforms per output surface so portrait
 *   and landscape outputs render without distortion.
 */
@Singleton
class MultiTargetGlEsSceneCompositor(
    private val overlayRenderPipeline: GlEsOverlayRenderPipeline = GlEsOverlayRenderPipeline(),
    private val vtuberAndEffectsPipeline: GlEsVtuberAndEffectsPipeline = GlEsVtuberAndEffectsPipeline(),
) {

    @Inject
    constructor(overlayRenderPipeline: GlEsOverlayRenderPipeline) :
        this(overlayRenderPipeline, GlEsVtuberAndEffectsPipeline())

    private data class OutputSurfaceTarget(
        val pipelineId: String,
        val outputSurface: Surface,
        val width: Int,
        val height: Int,
        val eglSurface: EGLSurface,
        val mvpMatrix: FloatArray,
    )

    private val running = AtomicBoolean(false)

    // Diagnostics: which output's eglSwapBuffers the GL thread is currently blocked in (encoder not draining).
    @Volatile private var swapStartedNs: Long = 0L
    @Volatile private var swapTargetId: String = ""
    private val framesComposited = AtomicLong(0L)

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null

    // Steady-frame heartbeat: MediaProjection/VirtualDisplay only delivers a frame when the screen content
    // changes, so a static screen (menu, loading, paused game) would starve the encoder and RTMP ingest.
    // When no new frame arrived for HEARTBEAT_IDLE_NS we re-draw the last frame with an advancing timestamp.
    private var lastPtsNs: Long = 0L
    private var lastRenderWallNs: Long = 0L
    private var hasRealFrame = false
    private var lastRenderError: String? = null
    private val heartbeat = object : Runnable {
        override fun run() {
            if (!running.get()) return
            val idleNs = System.nanoTime() - lastRenderWallNs
            if (hasRealFrame && idleNs >= HEARTBEAT_IDLE_NS && outputTargets.isNotEmpty()) {
                renderSceneToAllAttachedOutputs(repeatLast = true)
            }
            glHandler?.postDelayed(this, HEARTBEAT_PERIOD_MS)
        }
    }

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglConfig: EGLConfig? = null
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var pbufferSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var programId: Int = 0
    private var bgBlurProgramId: Int = 0
    private var privacyProgramId: Int = 0
    private var oesTextureId: Int = 0
    private var privacyTextureId: Int = 0
    private var inputSurfaceTexture: SurfaceTexture? = null
    private var inputSurface: Surface? = null
    private var facecamSource: GlEsFacecamSource? = null

    @Volatile private var masterSourceWidth: Int = 1920
    @Volatile private var masterSourceHeight: Int = 1080
    @Volatile private var blurredBackgroundEnabled: Boolean = true
    fun setBlurredBackgroundEnabled(on: Boolean) { blurredBackgroundEnabled = on }
    val isBlurredBackgroundEnabled: Boolean get() = blurredBackgroundEnabled
    @Volatile private var privacyScreenActive: Boolean = false
    @Volatile private var protectedContentSlateActive: Boolean = false
    @Volatile private var privacyHeadline: String = "PRIVACY SCREEN ACTIVE"
    @Volatile private var privacySubtitle: String = "Captured gameplay paused · Stream stays live"
    @Volatile private var privacySlateBitmapProvider: ((portrait: Boolean) -> Bitmap?)? = null
    private var lastPrivacyTexturePortrait: Boolean? = null

    /** Supplies optional bundled BRB/Privacy artwork matching the output orientation (recycled right after upload). */
    fun setPrivacySlateBitmapProvider(provider: ((portrait: Boolean) -> Bitmap?)?) {
        privacySlateBitmapProvider = provider
        lastPrivacyTexturePortrait = null
    }

    private val outputTargets = ConcurrentHashMap<String, OutputSurfaceTarget>()
    private val texMatrix = FloatArray(16)
    private val identityMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

    private val vertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(FULL_QUAD_VERTICES.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(FULL_QUAD_VERTICES)
            position(0)
        }

    private val texCoordBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(FULL_QUAD_TEX_COORDS.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(FULL_QUAD_TEX_COORDS)
            position(0)
        }

    val isActive: Boolean
        get() = running.get()

    val isPrivacyScreenActive: Boolean
        get() = privacyScreenActive || protectedContentSlateActive

    val compositedFrameCount: Long
        get() = framesComposited.get()

    fun attachedOutputCount(): Int = outputTargets.size

    /**
     * The captured picture changed shape (the phone was rotated while sharing the screen): new input buffer size and new
     * crop matrices for every attached output, so the picture stays upright instead of being squeezed or turned.
     */
    fun resizeMasterInput(width: Int, height: Int) {
        val w = width.coerceAtLeast(256)
        val h = height.coerceAtLeast(256)
        masterSourceWidth = w
        masterSourceHeight = h
        com.tgk.studio.core.media.capture.CaptureDiagnostics.masterWidth = w
        com.tgk.studio.core.media.capture.CaptureDiagnostics.masterHeight = h
        glHandler?.postAtFrontOfQueue {
            runCatching { inputSurfaceTexture?.setDefaultBufferSize(w, h) }
            for ((id, t) in outputTargets.entries.toList()) {
                outputTargets[id] = t.copy(mvpMatrix = computeCenterCropMvp(w, h, t.width, t.height))
            }
        }
    }

    /** [layers] are drawn into wide outputs, [portraitLayers] into tall (9:16) outputs. */
    fun setActiveCreatorOverlays(
        layers: List<CreatorOverlayLayer>,
        budgetMb: Int = 64,
        portraitLayers: List<CreatorOverlayLayer> = layers,
    ) {
        screenRectLandscape = screenRectOf(layers)
        screenRectPortrait = screenRectOf(portraitLayers)
        overlayRenderPipeline.updateLayers(layers, budgetMb, portraitLayers)
    }

    /** Where the master capture (game screen) sits in an output, in percent of the output frame. */
    private data class ScreenRect(val x: Float, val y: Float, val w: Float, val h: Float, val hidden: Boolean, val rotationDeg: Float = 0f, val z: Int = -1)

    /**
     * Camera as the main picture: the "Screen capture" layer box (a game box that may be hidden, tiny or moved) must not
     * decide where the camera is drawn, otherwise the preview and stream can end up black. The camera fills the frame.
     */
    @Volatile private var cameraBase: Boolean = false
    fun setCameraBase(on: Boolean) { cameraBase = on }
    private fun activeScreenRect(tall: Boolean): ScreenRect? =
        if (cameraBase) null else if (tall) screenRectPortrait else screenRectLandscape

    @Volatile private var screenRectLandscape: ScreenRect? = null
    @Volatile private var screenRectPortrait: ScreenRect? = null
    private val scratchMvp = FloatArray(16)
    private val scratchTex = FloatArray(16)
    private val scratchCrop = FloatArray(16)

    private fun screenRectOf(layers: List<CreatorOverlayLayer>): ScreenRect? =
        layers.firstOrNull { it.sourceType == com.tgk.studio.domain.creator.CreatorMediaSourceType.SCREEN }?.let {
            ScreenRect(it.xPercent, it.yPercent, it.widthPercent * it.scale, it.heightPercent * it.scale, !it.visible, it.rotationDegrees, it.zIndex)
        }

    fun setVtuberAndEffectsState(avatar: VtuberAvatarState, effects: LiveEffectsState) {
        vtuberAndEffectsPipeline.updateState(avatar, effects)
    }

    /**
     * Immediately replaces captured MediaProjection frames with the rendered Privacy Scene across
     * all attached 16:9 and 9:16 encoder surfaces while preserving live RTMP output cadence.
     */
    fun setPrivacyScreenState(
        enabled: Boolean,
        headline: String = privacyHeadline,
        subtitle: String = privacySubtitle,
    ) {
        // The foreground service pushes this on every engine/telemetry update. Re-uploading the slate bitmap and
        // forcing a render each time floods the GL thread, so attaching an encoder surface timed out. Only act on change.
        if (enabled == privacyScreenActive && headline == privacyHeadline && subtitle == privacySubtitle) return
        privacyScreenActive = enabled
        privacyHeadline = headline
        privacySubtitle = subtitle
        if (running.get()) {
            glHandler?.post {
                uploadPrivacySlateTextureOnGlThread(
                    title = if (protectedContentSlateActive && !privacyScreenActive) "PROTECTED CONTENT" else privacyHeadline,
                    subtitle = if (protectedContentSlateActive && !privacyScreenActive) {
                        "Android FLAG_SECURE window hidden"
                    } else {
                        privacySubtitle
                    },
                )
                renderSceneToAllAttachedOutputs(forcePrivacyFrame = true)
            }
        }
    }

    fun setProtectedContentSlateActive(active: Boolean) {
        if (active == protectedContentSlateActive) return
        protectedContentSlateActive = active
        if (running.get()) {
            glHandler?.post {
                uploadPrivacySlateTextureOnGlThread(
                    title = if (active && !privacyScreenActive) "PROTECTED CONTENT" else privacyHeadline,
                    subtitle = if (active && !privacyScreenActive) {
                        "Android FLAG_SECURE window hidden"
                    } else {
                        privacySubtitle
                    },
                )
                renderSceneToAllAttachedOutputs(forcePrivacyFrame = true)
            }
        }
    }

    fun startMasterScene(
        sourceWidth: Int = 1920,
        sourceHeight: Int = 1080,
    ): TgkResult<Surface> {
        if (running.get() && inputSurface?.isValid == true) {
            return TgkResult.Success(checkNotNull(inputSurface))
        }

        release()
        masterSourceWidth = sourceWidth.coerceAtLeast(256)
        masterSourceHeight = sourceHeight.coerceAtLeast(256)
        com.tgk.studio.core.media.capture.CaptureDiagnostics.masterWidth = masterSourceWidth
        com.tgk.studio.core.media.capture.CaptureDiagnostics.masterHeight = masterSourceHeight
        framesComposited.set(0L)

        val thread = HandlerThread("TgkMultiTargetSceneGl").apply { start() }
        val handler = Handler(thread.looper)
        glThread = thread
        glHandler = handler

        val initRef = java.util.concurrent.atomic.AtomicReference<TgkResult<Surface>>(
            TgkResult.Failure(
                TgkError.Hardware(
                    code = "GL_SCENE_INIT_TIMEOUT",
                    userMessage = "Timed out initializing multi-output OpenGL ES scene compositor.",
                ),
            ),
        )
        val latch = CountDownLatch(1)

        handler.post {
            val outcome: TgkResult<Surface> = try {
                initSharedEglContextAndScene(masterSourceWidth, masterSourceHeight)
                running.set(true)
                TgkResult.Success(checkNotNull(inputSurface))
            } catch (_: Exception) {
                releaseAllOnGlThread()
                TgkResult.Failure(
                    TgkError.Hardware(
                        code = "GL_SCENE_INIT_FAILED",
                        userMessage = "Unable to create shared OpenGL ES 2.0 / EGL14 scene context.",
                    ),
                )
            }
            initRef.set(outcome)
            latch.countDown()
        }

        latch.await(3, TimeUnit.SECONDS)
        val initResult = initRef.get()
        if (initResult is TgkResult.Failure) {
            release()
        }
        return initResult
    }

    /**
     * Creates the facecam camera surface (call after [startMasterScene]); feed it from a camera, and add a CAMERA
     * overlay layer to place it. Returns null if the scene is not running.
     */
    fun enableFacecam(width: Int = 640, height: Int = 480, rotationDegrees: Int = 0, mirror: Boolean = true): Surface? {
        val handler = glHandler ?: return null
        var result: Surface? = null
        val latch = CountDownLatch(1)
        handler.post {
            runCatching {
                EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
                facecamSource?.releaseOnGlThread()
                val src = GlEsFacecamSource()
                src.rotationDegrees = rotationDegrees
                src.mirror = mirror
                result = src.initOnGlThread(width, height)
                facecamSource = src
                overlayRenderPipeline.facecamSource = src
            }.onFailure { android.util.Log.e("TgkSceneGl", "facecam init failed: ${it.message}") }
            latch.countDown()
        }
        latch.await(2, TimeUnit.SECONDS)
        return result
    }

    fun disableFacecam() {
        val handler = glHandler ?: return
        handler.post {
            overlayRenderPipeline.facecamSource = null
            runCatching {
                EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
                facecamSource?.releaseOnGlThread()
            }
            facecamSource = null
        }
    }

    fun setFacecamBufferSize(width: Int, height: Int) {
        facecamSource?.let {
            it.bufferWidth = width
            it.bufferHeight = height
        }
    }

    fun setFacecamLook(rotationDegrees: Int, mirror: Boolean) {
        facecamSource?.let {
            it.rotationDegrees = rotationDegrees
            it.mirror = mirror
        }
    }

    fun attachOutputSurface(
        pipelineId: String,
        encoderInputSurface: Surface,
        outputWidth: Int,
        outputHeight: Int,
        isPreview: Boolean = false,
    ): TgkResult<Unit> {
        if (!running.get()) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "GL_SCENE_NOT_STARTED",
                    userMessage = "Master OpenGL ES scene must be started before attaching encoder surfaces.",
                ),
            )
        }
        if (!encoderInputSurface.isValid || outputWidth <= 0 || outputHeight <= 0) {
            return TgkResult.Failure(
                TgkError.Validation(
                    code = "INVALID_OUTPUT_SURFACE",
                    userMessage = "Invalid encoder output surface or dimensions (${outputWidth}x${outputHeight}).",
                    field = "surface",
                ),
            )
        }

        val handler = glHandler ?: return TgkResult.Failure(
            TgkError.Hardware(code = "GL_HANDLER_MISSING", userMessage = "OpenGL ES thread is unavailable."),
        )

        // The outcome must be stored BEFORE the latch opens (and through an AtomicReference): `result = try {} finally { countDown() }`
        // opened the latch first, so the waiting thread could read the stale "timed out" default of a successful attach.
        val resultRef = java.util.concurrent.atomic.AtomicReference<TgkResult<Unit>>(
            TgkResult.Failure(
                TgkError.Hardware(code = "GL_ATTACH_TIMEOUT", userMessage = "Timed out attaching EGL output surface."),
            ),
        )
        val latch = CountDownLatch(1)

        // Front of the queue: a flood of frame callbacks must not delay attaching a surface.
        handler.postAtFrontOfQueue {
            val outcome: TgkResult<Unit> = try {
                detachSurfaceInternalOnGlThread(pipelineId)
                val cfg = checkNotNull(eglConfig) { "Missing EGLConfig" }
                val eglSurface = EGL14.eglCreateWindowSurface(
                    eglDisplay,
                    cfg,
                    encoderInputSurface,
                    intArrayOf(EGL14.EGL_NONE),
                    0,
                )
                require(eglSurface != EGL14.EGL_NO_SURFACE) { "Failed to create EGLWindowSurface" }
                if (isPreview) {
                    // A display surface must never throttle the shared render loop that feeds the encoders.
                    if (EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
                        EGL14.eglSwapInterval(eglDisplay, 0)
                    }
                    EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
                }

                val mvp = computeCenterCropMvp(
                    sourceWidth = masterSourceWidth,
                    sourceHeight = masterSourceHeight,
                    targetWidth = outputWidth,
                    targetHeight = outputHeight,
                )
                outputTargets[pipelineId] = OutputSurfaceTarget(
                    pipelineId = pipelineId,
                    outputSurface = encoderInputSurface,
                    width = outputWidth,
                    height = outputHeight,
                    eglSurface = eglSurface,
                    mvpMatrix = mvp,
                )
                TgkResult.Success(Unit)
            } catch (t: Throwable) {
                android.util.Log.e("TgkSceneGl", "attach failed for $pipelineId", t)
                TgkResult.Failure(
                    TgkError.Hardware(
                        code = "GL_ATTACH_FAILED",
                        userMessage = "Failed to bind EGLWindowSurface for pipeline $pipelineId (${t.javaClass.simpleName}: ${t.message?.take(80)}).",
                    ),
                )
            }
            resultRef.set(outcome)
            latch.countDown()
        }

        if (!latch.await(6, TimeUnit.SECONDS)) {
            // Tell the user (and us) where the GL thread is stuck instead of a bare "timed out".
            val where = glThread?.stackTrace?.take(4)?.joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}" }
            val swapMs = swapStartedNs.takeIf { it > 0L }?.let { (System.nanoTime() - it) / 1_000_000L }
            val swapInfo = if (swapMs != null) " swap-blocked ${swapMs}ms on $swapTargetId;" else ""
            android.util.Log.e("TgkSceneGl", "attach timeout,$swapInfo gl thread at: $where")
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "GL_ATTACH_TIMEOUT",
                    userMessage = "Timed out attaching EGL output surface.$swapInfo (GL: ${where ?: "?"})",
                ),
            )
        }
        return resultRef.get()
    }

    fun detachOutputSurface(pipelineId: String) {
        val handler = glHandler
        if (handler != null && glThread?.isAlive == true) {
            val latch = CountDownLatch(1)
            handler.post {
                detachSurfaceInternalOnGlThread(pipelineId)
                latch.countDown()
            }
            latch.await(1500, TimeUnit.MILLISECONDS)
        } else {
            outputTargets.remove(pipelineId)
        }
    }

    fun release() {
        running.set(false)
        val handler = glHandler
        val thread = glThread
        glHandler = null
        glThread = null

        if (handler != null && thread != null && thread.isAlive) {
            val latch = CountDownLatch(1)
            handler.post {
                releaseAllOnGlThread()
                latch.countDown()
            }
            latch.await(2, TimeUnit.SECONDS)
            thread.quitSafely()
        } else {
            releaseAllOnGlThread()
        }
    }

    private fun initSharedEglContextAndScene(sourceWidth: Int, sourceHeight: Int) {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        require(eglDisplay != EGL14.EGL_NO_DISPLAY) { "EGLDisplay unavailable" }

        val version = IntArray(2)
        require(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) { "eglInitialize failed" }

        val configAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        require(
            EGL14.eglChooseConfig(
                eglDisplay,
                configAttribs,
                0,
                configs,
                0,
                configs.size,
                numConfigs,
                0,
            ) && numConfigs[0] > 0,
        ) { "No recordable EGLConfig available" }
        eglConfig = configs[0]

        val contextAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
            EGL14.EGL_NONE,
        )
        eglContext = EGL14.eglCreateContext(
            eglDisplay,
            eglConfig,
            EGL14.EGL_NO_CONTEXT,
            contextAttribs,
            0,
        )
        require(eglContext != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }

        // 1x1 offscreen Pbuffer keeps EGLContext current even while 0 encoder surfaces are attached
        pbufferSurface = EGL14.eglCreatePbufferSurface(
            eglDisplay,
            eglConfig,
            intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE),
            0,
        )
        require(pbufferSurface != EGL14.EGL_NO_SURFACE) { "eglCreatePbufferSurface failed" }
        require(EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)) {
            "eglMakeCurrent on pbuffer failed"
        }

        programId = createShaderProgram(VERTEX_SHADER, FRAGMENT_SHADER_OES)
        bgBlurProgramId = runCatching { createShaderProgram(VERTEX_SHADER, FRAGMENT_SHADER_OES_BLUR) }.getOrDefault(0)
        privacyProgramId = createShaderProgram(VERTEX_SHADER, FRAGMENT_SHADER_2D)
        val textures = IntArray(2)
        GLES20.glGenTextures(2, textures, 0)
        oesTextureId = textures[0]
        privacyTextureId = textures[1]

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, privacyTextureId)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        uploadPrivacySlateTextureOnGlThread(privacyHeadline, privacySubtitle)
        overlayRenderPipeline.initOnGlThread()

        val st = SurfaceTexture(oesTextureId).apply {
            setDefaultBufferSize(sourceWidth, sourceHeight)
            setOnFrameAvailableListener({ renderSceneToAllAttachedOutputs(forcePrivacyFrame = false) }, glHandler)
        }
        inputSurfaceTexture = st
        inputSurface = Surface(st)
        hasRealFrame = false
        lastPtsNs = 0L
        lastRenderWallNs = System.nanoTime()
        glHandler?.removeCallbacks(heartbeat)
        glHandler?.postDelayed(heartbeat, HEARTBEAT_PERIOD_MS)
    }

    private fun uploadPrivacySlateTextureOnGlThread(title: String, subtitle: String, portrait: Boolean = false) {
        if (privacyTextureId == 0) return
        // Prefer our crisp bundled BRB artwork when privacy screen is active (zero heap retained after upload).
        if (!protectedContentSlateActive || privacyScreenActive) {
            val bundled = runCatching { privacySlateBitmapProvider?.invoke(portrait) }.getOrNull()
            if (bundled != null) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, privacyTextureId)
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bundled, 0)
                bundled.recycle()
                lastPrivacyTexturePortrait = portrait
                return
            }
        }
        val bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // Sleek dark obsidian gradient backdrop (BRB / Starting Soon / Privacy slate)
        val bgPaint = Paint().apply {
            shader = android.graphics.LinearGradient(
                0f, 0f, 1280f, 720f,
                intArrayOf(Color.parseColor("#080B12"), Color.parseColor("#111728"), Color.parseColor("#0A1622")),
                null,
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, 1280f, 720f, bgPaint)

        // Subtle glowing rounded card border (lime -> cyan)
        val cardRect = android.graphics.RectF(64f, 64f, 1216f, 656f)
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#B0101522") }
        canvas.drawRoundRect(cardRect, 36f, 36f, cardFill)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.LinearGradient(
                64f, 64f, 1216f, 656f,
                Color.parseColor("#E2FF00"), Color.parseColor("#00E5FF"),
                android.graphics.Shader.TileMode.CLAMP,
            )
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        canvas.drawRoundRect(cardRect, 36f, 36f, borderPaint)

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E2FF00") }
        canvas.drawRoundRect(android.graphics.RectF(510f, 200f, 770f, 250f), 25f, 25f, pillPaint)
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B0E14")
            textSize = 24f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC")
            textSize = 58f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 30f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("TGK STUDIO", 640f, 234f, brandPaint)
        canvas.drawText(title, 640f, 365f, titlePaint)
        canvas.drawText(subtitle, 640f, 430f, subtitlePaint)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, privacyTextureId)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0)
        bitmap.recycle()
        lastPrivacyTexturePortrait = portrait
    }

    private fun renderSceneToAllAttachedOutputs(forcePrivacyFrame: Boolean = false, repeatLast: Boolean = false) {
        if (!running.get()) return
        val st = inputSurfaceTexture ?: return

        runCatching {
            EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
            val syntheticFrame = forcePrivacyFrame || repeatLast
            if (!syntheticFrame) {
                // Always consume SurfaceTexture frames so MediaProjection buffer queue never stalls,
                // even when privacy screen blocks them from being drawn to encoders.
                st.updateTexImage()
                st.getTransformMatrix(texMatrix)
                hasRealFrame = true
                com.tgk.studio.core.media.capture.CaptureDiagnostics.hasRealFrame = true
                com.tgk.studio.core.media.capture.CaptureDiagnostics.sourceFrames.incrementAndGet()
            }

            // Timestamps must be strictly increasing for the encoder. Real frames use the source clock;
            // synthetic (repeat / privacy) frames advance the last timestamp by elapsed wall time so both
            // stay in the same clock domain.
            val nowNs = System.nanoTime()
            val candidate = when {
                !syntheticFrame && st.timestamp > 0L -> st.timestamp
                lastPtsNs > 0L -> lastPtsNs + (nowNs - lastRenderWallNs)
                else -> nowNs
            }
            val ptsNs = if (candidate <= lastPtsNs) lastPtsNs + MIN_PTS_STEP_NS else candidate
            lastPtsNs = ptsNs
            lastRenderWallNs = nowNs
            facecamSource?.updateOnGlThread()
            if (outputTargets.isEmpty()) return

            val usePrivacySlate = isPrivacyScreenActive
            val activeProgram = if (usePrivacySlate) privacyProgramId else programId

            for (target in outputTargets.values) {
                if (!target.outputSurface.isValid) continue
                if (!EGL14.eglMakeCurrent(eglDisplay, target.eglSurface, target.eglSurface, eglContext)) {
                    continue
                }

                GLES20.glViewport(0, 0, target.width, target.height)
                GLES20.glClearColor(0.043f, 0.055f, 0.078f, 1.0f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

                // Soft blurred game background behind horizontal games in 9:16 Short Live (zero extra FBO / VRAM).
                val isPortraitTarget = target.height > target.width
                val bgRect = activeScreenRect(isPortraitTarget)
                val drawBlurBg = !usePrivacySlate && !cameraBase && isPortraitTarget &&
                    blurredBackgroundEnabled && !MemorySaver.active && bgBlurProgramId != 0 &&
                    bgRect != null && !bgRect.hidden && bgRect.h < 95f
                if (drawBlurBg) {
                    GLES20.glDisable(GLES20.GL_BLEND)
                    GLES20.glUseProgram(bgBlurProgramId)
                    val bp = GLES20.glGetAttribLocation(bgBlurProgramId, "aPosition")
                    val bt = GLES20.glGetAttribLocation(bgBlurProgramId, "aTexCoord")
                    val bm = GLES20.glGetUniformLocation(bgBlurProgramId, "uMvpMatrix")
                    val bx = GLES20.glGetUniformLocation(bgBlurProgramId, "uTexMatrix")
                    val bs = GLES20.glGetUniformLocation(bgBlurProgramId, "sTexture")
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                    if (bs >= 0) GLES20.glUniform1i(bs, 0)
                    GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
                    GLES20.glUniformMatrix4fv(bm, 1, false, target.mvpMatrix, 0)
                    GLES20.glUniformMatrix4fv(bx, 1, false, texMatrix, 0)
                    GLES20.glEnableVertexAttribArray(bp)
                    GLES20.glVertexAttribPointer(bp, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
                    GLES20.glEnableVertexAttribArray(bt)
                    GLES20.glVertexAttribPointer(bt, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                    GLES20.glDisableVertexAttribArray(bp)
                    GLES20.glDisableVertexAttribArray(bt)
                }

                // Layers the user put *behind* the game screen (a frame / background image) are drawn first.
                val screenZ = bgRect?.z ?: -1
                if (!usePrivacySlate && screenZ > 0) {
                    overlayRenderPipeline.renderOverlaysOnGlThread(target.width, target.height, ptsNs, belowScreen = true, screenZ = screenZ)
                }

                GLES20.glDisable(GLES20.GL_BLEND)
                GLES20.glUseProgram(activeProgram)
                val aPosition = GLES20.glGetAttribLocation(activeProgram, "aPosition")
                val aTexCoord = GLES20.glGetAttribLocation(activeProgram, "aTexCoord")
                val uMvpMatrix = GLES20.glGetUniformLocation(activeProgram, "uMvpMatrix")
                val uTexMatrix = GLES20.glGetUniformLocation(activeProgram, "uTexMatrix")
                val uTexture = GLES20.glGetUniformLocation(activeProgram, "sTexture")

                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                if (uTexture >= 0) GLES20.glUniform1i(uTexture, 0)
                if (usePrivacySlate) {
                    if (lastPrivacyTexturePortrait != isPortraitTarget) {
                        uploadPrivacySlateTextureOnGlThread(
                            title = if (protectedContentSlateActive && !privacyScreenActive) "PROTECTED CONTENT" else privacyHeadline,
                            subtitle = if (protectedContentSlateActive && !privacyScreenActive) {
                                "Protected app detected · Stream paused safely"
                            } else {
                                privacySubtitle
                            },
                            portrait = isPortraitTarget,
                        )
                    }
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, privacyTextureId)
                    GLES20.glUniformMatrix4fv(uMvpMatrix, 1, false, identityMatrix, 0)
                    GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, identityMatrix, 0)
                } else {
                    GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
                    val rect = activeScreenRect(target.height > target.width)
                    if (rect == null) {
                        GLES20.glUniformMatrix4fv(uMvpMatrix, 1, false, target.mvpMatrix, 0)
                        GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, texMatrix, 0)
                    } else {
                        fillScreenRectMatrices(rect, target.width, target.height)
                        GLES20.glUniformMatrix4fv(uMvpMatrix, 1, false, scratchMvp, 0)
                        GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, scratchTex, 0)
                    }
                }

                GLES20.glEnableVertexAttribArray(aPosition)
                GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
                GLES20.glEnableVertexAttribArray(aTexCoord)
                GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

                val screenHidden = !usePrivacySlate &&
                    activeScreenRect(target.height > target.width)?.hidden == true
                com.tgk.studio.core.media.capture.CaptureDiagnostics.screenHidden = screenHidden
                if (!screenHidden) {
                    GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
                    val glErr = GLES20.glGetError()
                    if (glErr != GLES20.GL_NO_ERROR) {
                        com.tgk.studio.core.media.capture.CaptureDiagnostics.lastGlError = glErr
                    }
                }

                GLES20.glDisableVertexAttribArray(aPosition)
                GLES20.glDisableVertexAttribArray(aTexCoord)

                if (!usePrivacySlate) {
                    overlayRenderPipeline.renderOverlaysOnGlThread(target.width, target.height, ptsNs, belowScreen = false, screenZ = screenZ)
                    vtuberAndEffectsPipeline.renderInteractionPassOnGlThread(target.width, target.height, oesTextureId)
                }

                EGLExt.eglPresentationTimeANDROID(eglDisplay, target.eglSurface, ptsNs)
                swapTargetId = target.pipelineId
                swapStartedNs = System.nanoTime()
                EGL14.eglSwapBuffers(eglDisplay, target.eglSurface)
                swapStartedNs = 0L
            }
            framesComposited.incrementAndGet()
        }.onFailure { t ->
            // Never swallow GL failures silently: a broken render loop otherwise looks like "live but no video".
            val msg = "${t.javaClass.simpleName}: ${t.message}"
            if (msg != lastRenderError) {
                lastRenderError = msg
                android.util.Log.e("TgkSceneGl", "render failed: $msg")
            }
        }
    }

    private fun detachSurfaceInternalOnGlThread(pipelineId: String) {
        val removed = outputTargets.remove(pipelineId) ?: return
        if (eglDisplay != EGL14.EGL_NO_DISPLAY && removed.eglSurface != EGL14.EGL_NO_SURFACE) {
            if (pbufferSurface != EGL14.EGL_NO_SURFACE && eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglMakeCurrent(eglDisplay, pbufferSurface, pbufferSurface, eglContext)
            }
            EGL14.eglDestroySurface(eglDisplay, removed.eglSurface)
        }
    }

    private fun releaseAllOnGlThread() {
        glHandler?.removeCallbacks(heartbeat)
        runCatching { inputSurfaceTexture?.setOnFrameAvailableListener(null) }
        runCatching { inputSurface?.release() }
        runCatching { inputSurfaceTexture?.release() }
        inputSurface = null
        inputSurfaceTexture = null

        for (id in outputTargets.keys.toList()) {
            detachSurfaceInternalOnGlThread(id)
        }

        if (oesTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
            oesTextureId = 0
        }
        if (privacyTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(privacyTextureId), 0)
            privacyTextureId = 0
        }
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
        if (bgBlurProgramId != 0) {
            GLES20.glDeleteProgram(bgBlurProgramId)
            bgBlurProgramId = 0
        }
        if (privacyProgramId != 0) {
            GLES20.glDeleteProgram(privacyProgramId)
            privacyProgramId = 0
        }
        overlayRenderPipeline.facecamSource = null
        facecamSource?.releaseOnGlThread()
        facecamSource = null
        overlayRenderPipeline.releaseOnGlThread()
        vtuberAndEffectsPipeline.releaseOnGlThread()
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(
                eglDisplay,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_CONTEXT,
            )
            if (pbufferSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, pbufferSurface)
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
            }
            EGL14.eglTerminate(eglDisplay)
        }
        pbufferSurface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        eglDisplay = EGL14.EGL_NO_DISPLAY
        eglConfig = null
    }

    /** MVP puts the master quad into the screen box; the tex matrix crops the capture to the box (cover fit). */
    private fun fillScreenRectMatrices(rect: ScreenRect, targetW: Int, targetH: Int) {
        val rw = if (rect.w < 1f) 100f else rect.w
        val rh = if (rect.h < 1f) 100f else rect.h
        val rx = if (rect.w < 1f) 0f else rect.x
        val ry = if (rect.h < 1f) 0f else rect.y
        val cx = (rx + rw / 2f) / 100f * 2f - 1f
        val cy = 1f - (ry + rh / 2f) / 100f * 2f
        Matrix.setIdentityM(scratchMvp, 0)
        Matrix.translateM(scratchMvp, 0, cx, cy, 0f)
        if (rect.rotationDeg != 0f) {
            // Rotate in pixel space (not NDC) so the picture is not sheared on a non-square frame.
            val aspect = targetW.toFloat() / targetH.toFloat().coerceAtLeast(1f)
            Matrix.scaleM(scratchMvp, 0, 1f / aspect, 1f, 1f)
            Matrix.rotateM(scratchMvp, 0, -rect.rotationDeg, 0f, 0f, 1f)
            Matrix.scaleM(scratchMvp, 0, aspect, 1f, 1f)
        }
        Matrix.scaleM(scratchMvp, 0, (rw / 100f).coerceAtLeast(0.01f), (rh / 100f).coerceAtLeast(0.01f), 1f)

        val rectAspect = (rw * targetW) / (rh * targetH).coerceAtLeast(0.0001f)
        // If SurfaceTexture's transform matrix rotates the frame by 90/270 deg, swap W/H so crop never zooms the wrong axis.
        val texRotated90 = kotlin.math.abs(texMatrix[0]) < 0.1f && kotlin.math.abs(texMatrix[4]) > 0.5f
        com.tgk.studio.core.media.capture.CaptureDiagnostics.texRotated90 = texRotated90
        val contentAspect = if (texRotated90) {
            masterSourceHeight.toFloat() / masterSourceWidth.toFloat().coerceAtLeast(1f)
        } else {
            masterSourceWidth.toFloat() / masterSourceHeight.toFloat().coerceAtLeast(1f)
        }
        var cu = 1f
        var cv = 1f
        if (contentAspect > rectAspect) cu = rectAspect / contentAspect else cv = contentAspect / rectAspect
        Matrix.setIdentityM(scratchCrop, 0)
        Matrix.translateM(scratchCrop, 0, 0.5f, 0.5f, 0f)
        Matrix.scaleM(scratchCrop, 0, cu, cv, 1f)
        Matrix.translateM(scratchCrop, 0, -0.5f, -0.5f, 0f)
        Matrix.multiplyMM(scratchTex, 0, texMatrix, 0, scratchCrop, 0)
    }

    private fun computeCenterCropMvp(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): FloatArray {
        val matrix = FloatArray(16)
        Matrix.setIdentityM(matrix, 0)
        val srcAspect = sourceWidth.toFloat() / sourceHeight.toFloat()
        val dstAspect = targetWidth.toFloat() / targetHeight.toFloat()
        if (srcAspect > dstAspect) {
            // Source is wider (e.g. 16:9 capture -> 9:16 portrait output): scale X to center-crop cleanly
            Matrix.scaleM(matrix, 0, srcAspect / dstAspect, 1f, 1f)
        } else if (dstAspect > srcAspect) {
            // Target is wider (e.g. 9:16 capture -> 16:9 landscape output): scale Y to center-crop cleanly
            Matrix.scaleM(matrix, 0, 1f, dstAspect / srcAspect, 1f)
        }
        return matrix
    }

    private fun createShaderProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val status = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        require(status[0] == GLES20.GL_TRUE) { "OpenGL ES program link failed" }
        return program
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        require(status[0] == GLES20.GL_TRUE) { "OpenGL ES shader compile failed" }
        return shader
    }

    private companion object {
        const val EGL_RECORDABLE_ANDROID = 0x3142
        const val HEARTBEAT_PERIOD_MS = 16L
        const val HEARTBEAT_IDLE_NS = 40_000_000L // ~25 fps floor: repeat the last frame if the source is idle
        const val MIN_PTS_STEP_NS = 1_000_000L

        val FULL_QUAD_VERTICES = floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f,
        )

        val FULL_QUAD_TEX_COORDS = floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f,
        )

        const val VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uTexMatrix;
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
                vTexCoord = (uTexMatrix * aTexCoord).xy;
            }
        """

        const val FRAGMENT_SHADER_OES = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, vTexCoord);
            }
        """

        // Lightweight single-pass 9-tap soft blur + dim for 9:16 Short Live background (zero extra FBO/VRAM).
        const val FRAGMENT_SHADER_OES_BLUR = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            void main() {
                vec2 o = vec2(0.032, 0.022);
                vec4 c = texture2D(sTexture, vTexCoord) * 0.24;
                c += texture2D(sTexture, vTexCoord + vec2(-o.x, -o.y)) * 0.09;
                c += texture2D(sTexture, vTexCoord + vec2( o.x, -o.y)) * 0.09;
                c += texture2D(sTexture, vTexCoord + vec2(-o.x,  o.y)) * 0.09;
                c += texture2D(sTexture, vTexCoord + vec2( o.x,  o.y)) * 0.09;
                c += texture2D(sTexture, vTexCoord + vec2(-o.x,  0.0)) * 0.10;
                c += texture2D(sTexture, vTexCoord + vec2( o.x,  0.0)) * 0.10;
                c += texture2D(sTexture, vTexCoord + vec2( 0.0, -o.y)) * 0.10;
                c += texture2D(sTexture, vTexCoord + vec2( 0.0,  o.y)) * 0.10;
                gl_FragColor = vec4(c.rgb * 0.36, 1.0);
            }
        """

        const val FRAGMENT_SHADER_2D = """
            precision mediump float;
            varying vec2 vTexCoord;
            uniform sampler2D sTexture;
            void main() {
                gl_FragColor = texture2D(sTexture, vec2(vTexCoord.x, 1.0 - vTexCoord.y));
            }
        """
    }
}
