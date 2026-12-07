package com.tgk.studio.domain.gaming

import com.tgk.studio.core.result.TgkResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GamingScreencastControllerTest {

    @Test
    fun `selected app capture requires Android 14 API 34 and rejects older APIs honestly`() {
        val android13Controller = GamingScreencastController(initialApiLevel = 33)
        assertFalse(android13Controller.state.value.compliance.selectedAppCaptureSupported)

        val rejected = android13Controller.selectCaptureMode(ScreencastCaptureMode.SELECTED_APP)
        assertTrue(rejected is TgkResult.Failure)
        assertEquals(ScreencastCaptureMode.FULL_SCREEN, android13Controller.state.value.captureMode)

        val android14Controller = GamingScreencastController(initialApiLevel = 34)
        assertTrue(android14Controller.state.value.compliance.selectedAppCaptureSupported)
        assertTrue(android14Controller.selectCaptureMode(ScreencastCaptureMode.SELECTED_APP) is TgkResult.Success)
        assertEquals(ScreencastCaptureMode.SELECTED_APP, android14Controller.state.value.captureMode)
    }

    @Test
    fun `independent 9x16 and 16x9 dual composition enforces hardware encoder quota`() {
        val controller = GamingScreencastController(initialApiLevel = 34)

        val singleEncoderAttempt = controller.selectCompositionLayout(
            layout = ScreencastCompositionLayout.DUAL_INDEPENDENT_9_16_AND_16_9,
            maxHardwareEncoders = 1,
        )
        assertTrue(singleEncoderAttempt is TgkResult.Failure)

        val dualEncoderAttempt = controller.selectCompositionLayout(
            layout = ScreencastCompositionLayout.DUAL_INDEPENDENT_9_16_AND_16_9,
            maxHardwareEncoders = 2,
        )
        assertTrue(dualEncoderAttempt is TgkResult.Success)
        assertEquals(
            ScreencastCompositionLayout.DUAL_INDEPENDENT_9_16_AND_16_9,
            controller.state.value.compositionLayout,
        )
    }

    @Test
    fun `privacy screen replaces captured frames immediately and applies audio mute policy`() {
        val controller = GamingScreencastController(initialApiLevel = 34)
        controller.updatePermissions(
            hasMediaProjectionConsent = true,
            hasOverlayPermission = true,
            hasMicrophonePermission = true,
        )
        assertTrue(controller.startScreencast() is TgkResult.Success)
        assertEquals(ScreencastFrameOutputMode.LIVE_GAMEPLAY, controller.state.value.frameOutputMode)
        assertFalse(controller.state.value.isMicEffectivelyMuted)
        assertFalse(controller.state.value.isInternalAudioEffectivelyMuted)

        controller.setPrivacyScreenEnabled(true)
        assertEquals(ScreencastFrameOutputMode.PRIVACY_SCENE, controller.state.value.frameOutputMode)
        // Default privacy policy mutes internal audio while leaving mic selectable
        assertTrue(controller.state.value.isInternalAudioEffectivelyMuted)
        assertFalse(controller.state.value.isMicEffectivelyMuted)

        controller.updatePrivacyScreenConfig(muteMicDuringPrivacy = true)
        assertTrue(controller.state.value.isMicEffectivelyMuted)

        controller.setPrivacyScreenEnabled(false)
        assertEquals(ScreencastFrameOutputMode.LIVE_GAMEPLAY, controller.state.value.frameOutputMode)
    }

    @Test
    fun `protected content FLAG_SECURE switches compositor to protected slate without bypassing OS`() {
        val controller = GamingScreencastController(initialApiLevel = 34)
        controller.updatePermissions(hasMediaProjectionConsent = true, hasMicrophonePermission = true)
        controller.startScreencast()

        controller.onCapturedContentVisibilityChanged(isVisible = false, protectedContentFlag = true)
        assertEquals(ScreencastFrameOutputMode.PROTECTED_CONTENT_SLATE, controller.state.value.frameOutputMode)
        assertTrue(controller.state.value.compliance.isProtectedContentDetected)
        assertNotNull(controller.state.value.compliance.lastSystemNotice)

        controller.onCapturedContentVisibilityChanged(isVisible = true, protectedContentFlag = false)
        assertEquals(ScreencastFrameOutputMode.LIVE_GAMEPLAY, controller.state.value.frameOutputMode)
    }

    @Test
    fun `media projection and overlay permission revocation safely stop capture and close overlay`() {
        val controller = GamingScreencastController(initialApiLevel = 34)
        assertTrue(controller.startScreencast() is TgkResult.Failure)

        controller.updatePermissions(
            hasMediaProjectionConsent = true,
            hasOverlayPermission = true,
            hasMicrophonePermission = true,
        )
        assertTrue(controller.startScreencast() is TgkResult.Success)
        assertTrue(controller.setRecordingActive(true) is TgkResult.Success)
        assertTrue(controller.state.value.floatingPanel.visible)

        // Revoke overlay permission -> floating panel closes while screencast continues
        controller.updatePermissions(hasOverlayPermission = false)
        assertFalse(controller.state.value.floatingPanel.visible)
        assertTrue(controller.state.value.isScreencastActive)

        // Revoke MediaProjection -> screencast and recording stop immediately
        controller.onMediaProjectionRevoked()
        assertFalse(controller.state.value.isScreencastActive)
        assertFalse(controller.state.value.isRecording)
        assertEquals(StreamHealthGrade.STANDBY, controller.state.value.telemetry.streamHealth)
    }

    @Test
    fun `floating panel position clamps and snaps to nearest screen edge`() {
        val controller = GamingScreencastController(initialApiLevel = 34)
        controller.updateFloatingPanelPosition(normalizedX = 0.22f, normalizedY = 0.45f, snapToEdge = true)
        assertEquals(FloatingPanelSnapEdge.LEFT, controller.state.value.floatingPanel.snappedEdge)
        assertEquals(0.04f, controller.state.value.floatingPanel.normalizedX, 0.001f)

        controller.updateFloatingPanelPosition(normalizedX = 0.79f, normalizedY = 1.40f, snapToEdge = true)
        assertEquals(FloatingPanelSnapEdge.RIGHT, controller.state.value.floatingPanel.snappedEdge)
        assertEquals(0.96f, controller.state.value.floatingPanel.normalizedX, 0.001f)
        assertEquals(0.88f, controller.state.value.floatingPanel.normalizedY, 0.001f)
    }

    @Test
    fun `stream health grades reflect dropped frames latency thermal and battery telemetry`() {
        assertEquals(
            StreamHealthGrade.EXCELLENT,
            GamingScreencastController.evaluateStreamHealth(
                isActive = true,
                targetFps = 60,
                streamFps = 60f,
                droppedFrames = 2,
                totalFrames = 3600,
                networkLatencyMs = 34,
                thermalStatus = GamingThermalStatus.NOMINAL,
                batteryPercent = 82,
                isCharging = false,
            ),
        )

        assertEquals(
            StreamHealthGrade.DEGRADED,
            GamingScreencastController.evaluateStreamHealth(
                isActive = true,
                targetFps = 60,
                streamFps = 55f,
                droppedFrames = 140,
                totalFrames = 3600,
                networkLatencyMs = 155,
                thermalStatus = GamingThermalStatus.MODERATE,
                batteryPercent = 40,
                isCharging = false,
            ),
        )

        assertEquals(
            StreamHealthGrade.CRITICAL,
            GamingScreencastController.evaluateStreamHealth(
                isActive = true,
                targetFps = 60,
                streamFps = 35f,
                droppedFrames = 350,
                totalFrames = 3600,
                networkLatencyMs = 280,
                thermalStatus = GamingThermalStatus.CRITICAL,
                batteryPercent = 18,
                isCharging = false,
            ),
        )
    }

    @Test
    fun `performance presets configure bitrate fps and reject dual preset on 1 encoder devices`() {
        val controller = GamingScreencastController(initialApiLevel = 34)
        assertTrue(
            controller.applyPerformancePreset(
                GamingPerformancePreset.COMPETITIVE_ESPORTS,
                maxHardwareEncoders = 1,
            ) is TgkResult.Success,
        )
        assertEquals(8500, controller.state.value.preset.targetBitrateKbps)
        assertTrue(controller.state.value.preset.lowLatencyMode)

        val dualFailed = controller.applyPerformancePreset(
            GamingPerformancePreset.DUAL_ORIENTATION_PRO,
            maxHardwareEncoders = 1,
        )
        assertTrue(dualFailed is TgkResult.Failure)

        assertTrue(
            controller.applyPerformancePreset(
                GamingPerformancePreset.DUAL_ORIENTATION_PRO,
                maxHardwareEncoders = 2,
            ) is TgkResult.Success,
        )
        assertEquals(
            ScreencastCompositionLayout.DUAL_INDEPENDENT_9_16_AND_16_9,
            controller.state.value.compositionLayout,
        )
    }
}
