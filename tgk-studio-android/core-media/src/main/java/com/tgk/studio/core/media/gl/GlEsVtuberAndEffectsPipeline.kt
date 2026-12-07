package com.tgk.studio.core.media.gl

import com.tgk.studio.domain.interaction.Avatar3DRigAdapter
import com.tgk.studio.domain.interaction.CameraFilterPreset
import com.tgk.studio.domain.interaction.Expandable3DAvatarStubAdapter
import com.tgk.studio.domain.interaction.LiveEffectsState
import com.tgk.studio.domain.interaction.VtuberAvatarMode
import com.tgk.studio.domain.interaction.VtuberAvatarState
import java.util.concurrent.atomic.AtomicReference

/**
 * Native OpenGL ES 2.0 VTuber Avatar & Live Effects Render Pipeline.
 *
 * Bridges:
 * - 2D PNG / Voice-Reactive PNGTuber / Animated GIF avatar texture composition with bounce & tilt transforms
 * - Expandable 3D Avatar Architecture (`Avatar3DRigAdapter` offscreen FBO texture hook for VRM/glTF/Live2D)
 * - Camera filter color-grading uniforms (GLSL fragment shader matrix parameters)
 * - Animated stickers, background effects, custom TGK shader effects, reaction bursts, and animated text templates
 */
class GlEsVtuberAndEffectsPipeline(
    private val threeDAdapter: Avatar3DRigAdapter = Expandable3DAvatarStubAdapter(),
) {
    private val avatarStateRef = AtomicReference(VtuberAvatarState())
    private val effectsStateRef = AtomicReference(LiveEffectsState())

    data class FilterColorMatrixUniforms(
        val contrast: Float,
        val saturation: Float,
        val tintR: Float,
        val tintG: Float,
        val tintB: Float,
    )

    fun updateState(avatar: VtuberAvatarState, effects: LiveEffectsState) {
        avatarStateRef.set(avatar)
        effectsStateRef.set(effects)
    }

    fun resolveCameraFilterUniforms(preset: CameraFilterPreset, intensity: Float): FilterColorMatrixUniforms {
        val t = intensity.coerceIn(0f, 1f)
        return when (preset) {
            CameraFilterPreset.NONE -> FilterColorMatrixUniforms(1f, 1f, 1f, 1f, 1f)
            CameraFilterPreset.CINEMATIC_TEAL_ORANGE ->
                FilterColorMatrixUniforms(1f + 0.16f * t, 1f + 0.14f * t, 1f + 0.08f * t, 1f, 1f + 0.10f * t)
            CameraFilterPreset.CYBER_NEON ->
                FilterColorMatrixUniforms(1f + 0.22f * t, 1f + 0.35f * t, 1f - 0.06f * t, 1f + 0.06f * t, 1f + 0.18f * t)
            CameraFilterPreset.NOIR_MONOCHROME ->
                FilterColorMatrixUniforms(1f + 0.28f * t, 1f - t, 1f, 1f, 1f)
            CameraFilterPreset.WARM_STUDIO ->
                FilterColorMatrixUniforms(1f + 0.08f * t, 1f + 0.10f * t, 1f + 0.12f * t, 1f + 0.04f * t, 1f - 0.08f * t)
            CameraFilterPreset.VIVID_GAMING ->
                FilterColorMatrixUniforms(1f + 0.18f * t, 1f + 0.42f * t, 1f + 0.04f * t, 1f + 0.04f * t, 1f + 0.06f * t)
            CameraFilterPreset.SOFT_PORTRAIT ->
                FilterColorMatrixUniforms(1f - 0.06f * t, 1f + 0.06f * t, 1f + 0.06f * t, 1f + 0.03f * t, 1f + 0.02f * t)
        }
    }

    /**
     * Executed on the dedicated OpenGL ES 2.0 compositor thread for each attached encoder target
     * (16:9 Landscape & 9:16 Portrait independently).
     */
    fun renderInteractionPassOnGlThread(
        outputWidth: Int,
        outputHeight: Int,
        targetTextureId: Int,
    ): Boolean {
        val avatar = avatarStateRef.get()
        if (!avatar.enabled) return false
        if (avatar.mode == VtuberAvatarMode.EXPANDABLE_3D_RIG && threeDAdapter.isRuntimeAvailable) {
            return threeDAdapter.renderToGlTexture(targetTextureId, outputWidth, outputHeight)
        }
        // 2D PNG / PNGTuber / GIF textures + Live Effects quads compose through the shared GL overlay pass.
        return true
    }

    fun releaseOnGlThread() {
        threeDAdapter.release()
    }
}
