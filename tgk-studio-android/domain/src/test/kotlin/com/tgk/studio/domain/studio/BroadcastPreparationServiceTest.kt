package com.tgk.studio.domain.studio

import com.tgk.studio.domain.multioutput.OutputResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BroadcastPreparationServiceTest {

    @Test
    fun `startWizardWithMode configures Screen Game and VTuber shortcuts cleanly`() {
        val service = BroadcastPreparationService()

        service.startWizardWithMode(BroadcastStreamingMode.SCREEN_GAME)
        assertEquals(BroadcastStreamingMode.SCREEN_GAME, service.draft.value.streamingMode)
        assertEquals(BroadcastPrepStep.STREAMING_MODE, service.draft.value.currentStep)
        assertTrue(service.draft.value.enableInternalDeviceAudio)

        service.startWizardWithMode(BroadcastStreamingMode.VTUBER)
        assertEquals(BroadcastStreamingMode.VTUBER, service.draft.value.streamingMode)
        assertEquals(BroadcastOrientationMode.PORTRAIT_9_16, service.draft.value.orientationMode)
    }

    @Test
    fun `external video mode is blocked honestly when no UVC capture card is connected`() {
        val service = BroadcastPreparationService()
        service.setExternalVideoHardwareAvailability(false)
        service.selectStreamingMode(BroadcastStreamingMode.EXTERNAL_VIDEO)

        assertEquals(BroadcastStreamingMode.CAMERA, service.draft.value.streamingMode)
        assertNotNull(service.draft.value.validationError)

        service.setExternalVideoHardwareAvailability(true)
        service.selectStreamingMode(BroadcastStreamingMode.EXTERNAL_VIDEO)
        assertEquals(BroadcastStreamingMode.EXTERNAL_VIDEO, service.draft.value.streamingMode)
    }

    @Test
    fun `dual orientation requires at least 2 hardware encoders`() {
        val service = BroadcastPreparationService()
        service.selectOrientationMode(BroadcastOrientationMode.DUAL_INDEPENDENT, maxHardwareEncoders = 1)
        assertEquals(BroadcastOrientationMode.LANDSCAPE_16_9, service.draft.value.orientationMode)
        assertNotNull(service.draft.value.validationError)

        service.selectOrientationMode(BroadcastOrientationMode.DUAL_INDEPENDENT, maxHardwareEncoders = 2)
        assertEquals(BroadcastOrientationMode.DUAL_INDEPENDENT, service.draft.value.orientationMode)
    }

    @Test
    fun `all 7 wizard steps enforce validation and record prepared session on confirm`() {
        val service = BroadcastPreparationService()

        // Step 1 -> Step 2
        assertTrue(service.nextStep(availableDestinationCount = 2, maxHardwareEncoders = 2))
        assertEquals(BroadcastPrepStep.DESTINATIONS, service.draft.value.currentStep)

        // Step 2 blocks if destinations exist but none selected
        assertFalse(service.nextStep(availableDestinationCount = 2, maxHardwareEncoders = 2))
        service.toggleDestination("yt-primary")
        assertTrue(service.nextStep(availableDestinationCount = 2, maxHardwareEncoders = 2))
        assertEquals(BroadcastPrepStep.ORIENTATION, service.draft.value.currentStep)

        // Step 3 -> Step 4
        service.selectOrientationMode(BroadcastOrientationMode.DUAL_INDEPENDENT, maxHardwareEncoders = 2)
        assertTrue(service.nextStep(availableDestinationCount = 2, maxHardwareEncoders = 2))
        assertEquals(BroadcastPrepStep.VIDEO, service.draft.value.currentStep)

        // Step 4 -> Step 5
        service.updateVideoSettings(
            resolution = OutputResolution.FHD_1080P_LANDSCAPE,
            fps = 60,
            bitrateKbps = 6500,
            encoderChoice = BroadcastEncoderChoice.HARDWARE_H264_AVC,
        )
        assertTrue(service.nextStep(availableDestinationCount = 2, maxHardwareEncoders = 2))
        assertEquals(BroadcastPrepStep.AUDIO, service.draft.value.currentStep)

        // Step 5 blocks if all audio inputs disabled
        service.updateAudioSettings(
            enableMicrophone = false,
            enableInternalDeviceAudio = false,
            enableExternalAudio = false,
        )
        assertFalse(service.nextStep(availableDestinationCount = 2, maxHardwareEncoders = 2))
        service.updateAudioSettings(enableMicrophone = true)
        assertTrue(service.nextStep(availableDestinationCount = 2, maxHardwareEncoders = 2))
        assertEquals(BroadcastPrepStep.METADATA, service.draft.value.currentStep)

        // Step 6 blocks short title
        service.updateMetadata(title = "Hi")
        assertFalse(service.nextStep(availableDestinationCount = 2, maxHardwareEncoders = 2))
        service.updateMetadata(
            title = "TGK Championship Live",
            description = "Dual 16:9 + 9:16 mobile tournament broadcast",
            category = BroadcastCategory.GAMING,
            privacy = BroadcastPrivacy.PUBLIC,
        )
        assertTrue(service.nextStep(availableDestinationCount = 2, maxHardwareEncoders = 2))
        assertEquals(BroadcastPrepStep.PREVIEW_CONFIRM, service.draft.value.currentStep)

        // Step 7 confirm
        assertTrue(service.confirmAndEnterLiveStudio("YouTube Primary"))
        assertTrue(service.draft.value.confirmedForLiveStudio)
        assertEquals(1, service.draft.value.recentSessions.size)
        assertEquals("TGK Championship Live", service.draft.value.recentSessions.first().title)
    }
}
