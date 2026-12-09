package com.tgk.studio.domain.ux

import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.studio.BroadcastEncoderChoice
import com.tgk.studio.domain.studio.BroadcastOrientationMode
import com.tgk.studio.domain.studio.BroadcastStreamingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EasyProUxEngineTest {

    @Test
    fun `easy setup follows exact six step workflow`() {
        assertEquals(6, EasyStreamSetupStep.entries.size)
        assertEquals(EasyStreamSetupStep.CHOOSE_SOURCE, EasyStreamSetupStep.entries[0])
        assertEquals(EasyStreamSetupStep.CHOOSE_DESTINATION, EasyStreamSetupStep.entries[1])
        assertEquals(EasyStreamSetupStep.SELECT_MICROPHONE, EasyStreamSetupStep.entries[2])
        assertEquals(EasyStreamSetupStep.SELECT_QUALITY, EasyStreamSetupStep.entries[3])
        assertEquals(EasyStreamSetupStep.PREVIEW, EasyStreamSetupStep.entries[4])
        assertEquals(EasyStreamSetupStep.START_LIVE, EasyStreamSetupStep.entries[5])
    }

    @Test
    fun `auto recommendation adapts resolution fps and bitrate safely to network uplink`() {
        val fastGame = EasyAutoRecommendationEngine.recommendQuality(
            sourceMode = BroadcastStreamingMode.SCREEN_GAME,
            estimatedUploadMbps = 12.0,
        )
        assertEquals(OutputResolution.FHD_1080P_LANDSCAPE, fastGame.resolution)
        assertEquals(60, fastGame.fps)
        assertEquals(BroadcastEncoderChoice.HARDWARE_H264_AVC, fastGame.encoder)

        val moderateCam = EasyAutoRecommendationEngine.recommendQuality(
            sourceMode = BroadcastStreamingMode.CAMERA,
            estimatedUploadMbps = 5.0,
        )
        assertEquals(OutputResolution.HD_720P_LANDSCAPE, moderateCam.resolution)
        assertEquals(30, moderateCam.fps)
        assertEquals(3000, moderateCam.bitrateKbps)

        val weakNetwork = EasyAutoRecommendationEngine.recommendQuality(
            sourceMode = BroadcastStreamingMode.CAMERA,
            estimatedUploadMbps = 1.8,
        )
        assertEquals(OutputResolution.SD_540P_LANDSCAPE, weakNetwork.resolution)
        assertEquals(1800, weakNetwork.bitrateKbps)
    }

    @Test
    fun `one tap setup jumps straight to preview with mic and game audio configured`() {
        val screenPlan = EasyAutoRecommendationEngine.buildOneTapPlan(
            sourceMode = BroadcastStreamingMode.SCREEN_GAME,
            estimatedUploadMbps = 10.0,
            verticalTarget = false,
        )
        assertEquals(EasyStreamSetupStep.PREVIEW, screenPlan.targetStep)
        assertEquals(BroadcastOrientationMode.LANDSCAPE_16_9, screenPlan.orientationMode)
        assertTrue(screenPlan.enableMicrophone)
        assertTrue(screenPlan.enableInternalAudio)
        assertEquals("Screen & Gaming", screenPlan.readySceneName)

        val camPlan = EasyAutoRecommendationEngine.buildOneTapPlan(
            sourceMode = BroadcastStreamingMode.CAMERA,
            estimatedUploadMbps = 10.0,
            verticalTarget = true,
        )
        assertEquals(BroadcastOrientationMode.PORTRAIT_9_16, camPlan.orientationMode)
        assertFalse(camPlan.enableInternalAudio)
    }
}
