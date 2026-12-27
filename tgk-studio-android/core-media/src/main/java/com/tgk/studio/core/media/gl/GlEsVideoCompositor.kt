package com.tgk.studio.core.media.gl

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Independent Composition Layer using Android EGL14 + OpenGL ES 2.0 external OES textures.
 *
 * Receives frames from any VideoCaptureSource (CameraX or MediaProjection) on an OES SurfaceTexture,
 * applies texture transform matrices on a dedicated GL thread, and swaps frames with monotonic
 * EGL presentation timestamps onto the MediaCodec input Surface.
 */
interface VideoCompositor {
    val renderedFrameCount: Long

    fun start(
        encoderInputSurface: Surface,
        outputWidth: Int,
        outputHeight: Int,
    ): TgkResult<Surface>

    fun release()
}

class GlEsVideoCompositor : VideoCompositor {

    private val running = AtomicBoolean(false)
    private val framesRendered = AtomicLong(0L)

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

    private var programId: Int = 0
    private var oesTextureId: Int = 0
    private var inputSurfaceTexture: SurfaceTexture? = null
    private var inputSurface: Surface? = null

    private var outputWidth: Int = 0
    private var outputHeight: Int = 0
    private val texMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }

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

    override val renderedFrameCount: Long
        get() = framesRendered.get()

    override fun start(
        encoderInputSurface: Surface,
        outputWidth: Int,
        outputHeight: Int,
    ): TgkResult<Surface> {
        if (!encoderInputSurface.isValid || outputWidth <= 0 || outputHeight <= 0) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "GL_INVALID_SURFACE",
                    userMessage = "Invalid encoder surface or dimensions for OpenGL ES compositor.",
                ),
            )
        }

        release()
        this.outputWidth = outputWidth
        this.outputHeight = outputHeight
        framesRendered.set(0L)

        val thread = HandlerThread("TgkGlCompositor").apply { start() }
        val handler = Handler(thread.looper)
        glThread = thread
        glHandler = handler

        // Store the outcome before the latch opens (see MultiTargetGlEsSceneCompositor.attachOutputSurface).
        val initRef = java.util.concurrent.atomic.AtomicReference<TgkResult<Surface>>(
            TgkResult.Failure(
                TgkError.Hardware(
                    code = "GL_INIT_TIMEOUT",
                    userMessage = "Timed out initializing OpenGL ES EGL context.",
                ),
            ),
        )
        val latch = CountDownLatch(1)

        handler.post {
            val outcome: TgkResult<Surface> = try {
                initEglAndShaders(encoderInputSurface, outputWidth, outputHeight)
                val surface = checkNotNull(inputSurface)
                running.set(true)
                TgkResult.Success(surface)
            } catch (_: Exception) {
                releaseGlObjectsOnThread()
                TgkResult.Failure(
                    TgkError.Hardware(
                        code = "GL_INIT_FAILED",
                        userMessage = "Unable to initialize OpenGL ES 2.0 / EGL14 compositor.",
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

    override fun release() {
        running.set(false)
        val handler = glHandler
        val thread = glThread
        glHandler = null
        glThread = null

        if (handler != null && thread != null && thread.isAlive) {
            val latch = CountDownLatch(1)
            handler.post {
                releaseGlObjectsOnThread()
                latch.countDown()
            }
            latch.await(2, TimeUnit.SECONDS)
            thread.quitSafely()
        } else {
            releaseGlObjectsOnThread()
        }
    }

    private fun initEglAndShaders(
        encoderInputSurface: Surface,
        width: Int,
        height: Int,
    ) {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        require(eglDisplay != EGL14.EGL_NO_DISPLAY) { "EGL display unavailable" }

        val version = IntArray(2)
        require(EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            "EGL initialize failed"
        }

        val configAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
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
        ) { "No recordable EGLConfig found" }

        val contextAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
            EGL14.EGL_NONE,
        )
        eglContext = EGL14.eglCreateContext(
            eglDisplay,
            configs[0],
            EGL14.EGL_NO_CONTEXT,
            contextAttribs,
            0,
        )
        require(eglContext != EGL14.EGL_NO_CONTEXT) { "EGL context creation failed" }

        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(
            eglDisplay,
            configs[0],
            encoderInputSurface,
            surfaceAttribs,
            0,
        )
        require(eglSurface != EGL14.EGL_NO_SURFACE) { "EGL window surface creation failed" }

        require(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            "eglMakeCurrent failed"
        }

        programId = createShaderProgram(VERTEX_SHADER, FRAGMENT_SHADER_OES)
        val textures = IntArray(1)
        GLES20.glGenTextures(1, textures, 0)
        oesTextureId = textures[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_MIN_FILTER,
            GLES20.GL_LINEAR,
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_MAG_FILTER,
            GLES20.GL_LINEAR,
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_WRAP_S,
            GLES20.GL_CLAMP_TO_EDGE,
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_WRAP_T,
            GLES20.GL_CLAMP_TO_EDGE,
        )

        val st = SurfaceTexture(oesTextureId).apply {
            setDefaultBufferSize(width, height)
            setOnFrameAvailableListener(
                { drawAvailableFrame() },
                glHandler,
            )
        }
        inputSurfaceTexture = st
        inputSurface = Surface(st)
    }

    private fun drawAvailableFrame() {
        if (!running.get()) return
        val st = inputSurfaceTexture ?: return
        runCatching {
            st.updateTexImage()
            st.getTransformMatrix(texMatrix)

            GLES20.glViewport(0, 0, outputWidth, outputHeight)
            GLES20.glClearColor(0.043f, 0.055f, 0.078f, 1.0f) // #0B0E14
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

            GLES20.glUseProgram(programId)
            val aPosition = GLES20.glGetAttribLocation(programId, "aPosition")
            val aTexCoord = GLES20.glGetAttribLocation(programId, "aTexCoord")
            val uMvpMatrix = GLES20.glGetUniformLocation(programId, "uMvpMatrix")
            val uTexMatrix = GLES20.glGetUniformLocation(programId, "uTexMatrix")

            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)

            GLES20.glUniformMatrix4fv(uMvpMatrix, 1, false, mvpMatrix, 0)
            GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, texMatrix, 0)

            GLES20.glEnableVertexAttribArray(aPosition)
            GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
            GLES20.glEnableVertexAttribArray(aTexCoord)
            GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            GLES20.glDisableVertexAttribArray(aPosition)
            GLES20.glDisableVertexAttribArray(aTexCoord)

            val ptsNs = st.timestamp.takeIf { it > 0L } ?: System.nanoTime()
            EGLExt.eglPresentationTimeANDROID(eglDisplay, eglSurface, ptsNs)
            EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            framesRendered.incrementAndGet()
        }
    }

    private fun releaseGlObjectsOnThread() {
        runCatching { inputSurfaceTexture?.setOnFrameAvailableListener(null) }
        runCatching { inputSurface?.release() }
        runCatching { inputSurfaceTexture?.release() }
        inputSurface = null
        inputSurfaceTexture = null

        if (oesTextureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
            oesTextureId = 0
        }
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(
                eglDisplay,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_SURFACE,
                EGL14.EGL_NO_CONTEXT,
            )
            if (eglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, eglSurface)
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
            }
            EGL14.eglTerminate(eglDisplay)
        }
        eglSurface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        eglDisplay = EGL14.EGL_NO_DISPLAY
    }

    private fun createShaderProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vs)
        GLES20.glAttachShader(program, fs)
        GLES20.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        require(linkStatus[0] == GLES20.GL_TRUE) { "OpenGL ES program link failed" }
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
    }
}
