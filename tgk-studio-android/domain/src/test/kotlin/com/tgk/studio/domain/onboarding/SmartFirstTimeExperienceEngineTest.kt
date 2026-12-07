package com.tgk.studio.domain.onboarding

import com.tgk.studio.domain.compatibility.CompatibilityProfileTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartFirstTimeExperienceEngineTest {

    @Test
    fun `contains all 10 required beginner onboarding steps in exact order`() {
        val steps = FirstTimeStep.entries
        assertEquals(10, steps.size)
        assertEquals(FirstTimeStep.WELCOME, steps[0])
        assertEquals(FirstTimeStep.CAMERA_LIVE, steps[1])
        assertEquals(FirstTimeStep.SCREEN_LIVE, steps[2])
        assertEquals(FirstTimeStep.CONNECT_ACCOUNTS, steps[3])
        assertEquals(FirstTimeStep.SELECT_MICROPHONE, steps[4])
        assertEquals(FirstTimeStep.TEST_MICROPHONE, steps[5])
        assertEquals(FirstTimeStep.AUTO_VIDEO_QUALITY, steps[6])
        assertEquals(FirstTimeStep.SHOW_PREVIEW, steps[7])
        assertEquals(FirstTimeStep.PRIVATE_TEST_STREAM, steps[8])
        assertEquals(FirstTimeStep.START_AND_END_GUIDE, steps[9])
    }

    @Test
    fun `honestly reports private or unlisted test stream support per platform`() {
        val yt = SmartFirstTimeExperienceEngine.evaluatePlatformTestStreamSupport("YOUTUBE")
        assertTrue(yt.supportsPrivateOrUnlistedTest)
        assertEquals(TestStreamPrivacyOption.UNLISTED, yt.recommendedPrivacy)

        val fb = SmartFirstTimeExperienceEngine.evaluatePlatformTestStreamSupport("FACEBOOK_LIVE")
        assertFalse(fb.supportsPrivateOrUnlistedTest)

        val rtmp = SmartFirstTimeExperienceEngine.evaluatePlatformTestStreamSupport("CUSTOM_RTMP")
        assertFalse(rtmp.supportsPrivateOrUnlistedTest)
    }

    @Test
    fun `remembers preferences for Quick Setup next time and respects Skip and autostart bypass`() {
        val fresh = RememberedOnboardingPreferences()
        assertTrue(SmartFirstTimeExperienceEngine.shouldShowOnboardingOnLaunch(fresh, autoStartBypass = false))
        assertFalse(SmartFirstTimeExperienceEngine.shouldShowOnboardingOnLaunch(fresh, autoStartBypass = true))

        val completed = fresh.copy(
            hasCompletedOnboarding = true,
            preferredMode = PreferredStreamMode.SCREEN_GAME,
            preferredQualityTier = CompatibilityProfileTier.BALANCED,
            preferredMicrophoneLabel = "USB-C Studio Mic",
            preferredPrivacy = TestStreamPrivacyOption.UNLISTED,
        )
        assertFalse(SmartFirstTimeExperienceEngine.shouldShowOnboardingOnLaunch(completed))

        val quick = SmartFirstTimeExperienceEngine.buildQuickSetupSummary(completed)
        assertTrue(quick.isAvailable)
        assertTrue(quick.detailsLine.contains("Screen Live"))
        assertTrue(quick.detailsLine.contains("USB-C Studio Mic"))
        assertTrue(quick.detailsLine.contains("Unlisted Test Stream"))
    }
}
