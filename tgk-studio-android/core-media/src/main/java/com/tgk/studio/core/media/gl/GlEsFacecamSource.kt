package com.tgk.studio.core.media.gl

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Second video source for the scene: a camera ("facecam") feeding its own SurfaceTexture. The overlay pipeline draws it
 * as a layer (so position, size, rotation, opacity and z-order come from the normal overlay editor).
 * All methods except the volatile setters must run on the compositor's GL thread.
 */
class GlEsFacecamSource {
    private var textureId = 0
    private var program = 0
    private var surfaceTexture: SurfaceTexture? = null
    var surface: Surface? = null
        private set

    private val frameAvailable = AtomicBoolean(false)
    private val texMatrix = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    private val userMatrix = FloatArray(16)
    private val finalMatrix = FloatArray(16)

    @Volatile var hasFrame: Boolean = false
        private set

    /** Clockwise rotation (0/90/180/270) that makes the camera image upright; tune with the Rotate button. */
    @Volatile var rotationDegrees: Int = 0

    /** Mirror horizontally (selfie view). */
    @Volatile var mirror: Boolean = true

    @Volatile var bufferWidth: Int = 640
    @Volatile var bufferHeight: Int = 480

    private val vertices: FloatBuffer = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val texCoords: FloatBuffer = floatBuffer(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))

    fun initOnGlThread(width: Int, height: Int): Surface {
        bufferWidth = width
        bufferHeight = height
        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        textureId = tex[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val vs = compile(GLES20.GL_VERTEX_SHADER, VERTEX)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT)
        program = GLES20.glCreateProgram().also {
            GLES20.glAttachShader(it, vs)
            GLES20.glAttachShader(it, fs)
            GLES20.glLinkProgram(it)
            GLES20.glDeleteShader(vs)
            GLES20.glDeleteShader(fs)
        }

        val st = SurfaceTexture(textureId).apply {
            setDefaultBufferSize(width, height)
            setOnFrameAvailableListener { frameAvailable.set(true) }
        }
        surfaceTexture = st
        return Surface(st).also { surface = it }
    }

    /** Latches the newest camera frame (if any). Call once per scene render, before drawing. */
    fun updateOnGlThread() {
        val st = surfaceTexture ?: return
        if (frameAvailable.getAndSet(false)) {
            runCatching {
                st.updateTexImage()
                st.getTransformMatrix(texMatrix)
                hasFrame = true
            }
        }
    }

    /** Draws the camera into the unit quad transformed by [mvp], centre-cropped to a box of [boxAspect] (w/h pixels). */
    fun draw(mvp: FloatArray, opacity: Float, boxAspect: Float) {
        if (program == 0 || textureId == 0 || !hasFrame) return
        val rot = ((rotationDegrees % 360) + 360) % 360
        val upright = if (rot % 180 == 0) bufferWidth.toFloat() / bufferHeight else bufferHeight.toFloat() / bufferWidth
        var sx = 1f
        var sy = 1f
        if (boxAspect > upright) sy = upright / boxAspect else sx = boxAspect / upright
        if (mirror) sx = -sx

        // buffer coords = T(.5) * R * S * T(-.5) * uv   (crop/mirror in the upright frame, then rotate into the buffer)
        Matrix.setIdentityM(userMatrix, 0)
        Matrix.translateM(userMatrix, 0, 0.5f, 0.5f, 0f)
        Matrix.rotateM(userMatrix, 0, rot.toFloat(), 0f, 0f, 1f)
        Matrix.scaleM(userMatrix, 0, sx, sy, 1f)
        Matrix.translateM(userMatrix, 0, -0.5f, -0.5f, 0f)
        Matrix.multiplyMM(finalMatrix, 0, texMatrix, 0, userMatrix, 0)

        GLES20.glUseProgram(program)
        val aPos = GLES20.glGetAttribLocation(program, "aPosition")
        val aTex = GLES20.glGetAttribLocation(program, "aTexCoord")
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uMvpMatrix"), 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uTexMatrix"), 1, false, finalMatrix, 0)
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "uOpacity"), opacity.coerceIn(0f, 1f))
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, vertices)
        GLES20.glEnableVertexAttribArray(aTex)
        GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 0, texCoords)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aTex)
    }

    fun releaseOnGlThread() {
        runCatching { surfaceTexture?.setOnFrameAvailableListener(null) }
        runCatching { surface?.release() }
        runCatching { surfaceTexture?.release() }
        surface = null
        surfaceTexture = null
        if (textureId != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(textureId), 0)
            textureId = 0
        }
        if (program != 0) {
            GLES20.glDeleteProgram(program)
            program = 0
        }
        hasFrame = false
    }

    private fun compile(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        return shader
    }

    private fun floatBuffer(values: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(values)
            position(0)
        }

    private companion object {
        const val VERTEX = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uTexMatrix;
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = uMvpMatrix * aPosition;
                vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
            }
        """
        const val FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            uniform float uOpacity;
            void main() {
                gl_FragColor = vec4(texture2D(sTexture, vTexCoord).rgb, uOpacity);
            }
        """
    }
}
