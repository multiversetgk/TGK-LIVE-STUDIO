package com.tgk.studio.domain.onboarding

import com.tgk.studio.domain.compatibility.CompatibilityProfileTier
import com.tgk.studio.domain.ux.StudioExperienceMode

/**
 * 10-step Smart First-Time Experience designed so beginners can go live confidently
 * without ever facing overwhelming technical settings, while Pro Mode remains available at all times.
 */
enum class FirstTimeStep(
    val stepNumber: Int,
    val title: String,
    val shortLabel: String,
    val simpleExplanation: String,
    val tooltipHint: String,
) {
    WELCOME(
        1,
        "Welcome to TGK STUDIO",
        "Welcome",
        "Let's get your first live stream ready in under a minute with simple automatic settings.",
        "You can skip this guide anytime or switch to Pro Mode in the top bar whenever you want full manual controls.",
    ),
    CAMERA_LIVE(
        2,
        "Camera Live Explained",
        "Camera",
        "Use your phone's front or back camera to talk with viewers, vlog, teach, or host shows.",
        "You can flip between front and back cameras smoothly at any time during your stream.",
    ),
    SCREEN_LIVE(
        3,
        "Screen Live Explained",
        "Screen",
        "Share mobile games or apps directly from your screen with a movable floating control bar and 1-tap Privacy Screen.",
        "Android asks for screen-share permission before starting so you always stay in control of what viewers see.",
    ),
    CONNECT_ACCOUNTS(
        4,
        "Connect Streaming Accounts",
        "Accounts",
        "Choose where you want to go live: YouTube, Facebook Page, or a Custom RTMP channel.",
        "Your sign-in tokens and stream keys stay encrypted inside Android Keystore and are never exposed in logs.",
    ),
    SELECT_MICROPHONE(
        5,
        "Select Your Microphone",
        "Mic",
        "Pick the microphone you want viewers to hear — phone mic, wired headset, USB-C mic, or Bluetooth.",
        "For the clearest voice with zero echo, a wired headset or USB-C microphone works best.",
    ),
    TEST_MICROPHONE(
        6,
        "Test Your Microphone",
        "Mic Test",
        "Say a quick hello and watch the voice meter move to make sure viewers can hear you clearly.",
        "If the bar stays flat, check microphone permission or switch to another microphone input.",
    ),
    AUTO_VIDEO_QUALITY(
        7,
        "Choose Automatic Video Quality",
        "Quality",
        "TGK STUDIO automatically picks safe resolution, frame rate, and bitrate for your phone.",
        "Balanced is the recommended default for most phones. Performance keeps older phones cool and smooth.",
    ),
    SHOW_PREVIEW(
        8,
        "Check Your Stream Preview",
        "Preview",
        "See how your camera or screen, voice meter, and title look before going live to anyone.",
        "Nothing is broadcast publicly on this screen — it is only your private rehearsal preview.",
    ),
    PRIVATE_TEST_STREAM(
        9,
        "Try a Private / Unlisted Test Stream",
        "Test Stream",
        "Run a safe rehearsal stream where the platform permits so you can check audio and video before going public.",
        "YouTube supports Unlisted and Private broadcasts natively. Facebook Pages and Custom RTMP depend on account/server permissions.",
    ),
    START_AND_END_GUIDE(
        10,
        "How to Start & End Live",
        "Start & End",
        "Tap Start Live when ready. When finished, tap End Stream once — TGK STUDIO stops cleanly and saves your recording.",
        "Your choices are remembered so next time you can launch in one tap with Quick Setup.",
    ),
}

enum class PreferredStreamMode {
    CAMERA,
    SCREEN_GAME,
}

enum class TestStreamPrivacyOption(val displayLabel: String) {
    UNLISTED("Unlisted Test Stream"),
    PRIVATE("Private Test Stream"),
    PUBLIC("Public Live Stream"),
}

data class PlatformTestStreamSupport(
    val platformKey: String,
    val platformName: String,
    val supportsPrivateOrUnlistedTest: Boolean,
    val recommendedPrivacy: TestStreamPrivacyOption,
    val honestExplanation: String,
)

/**
 * Persisted user preferences remembered for one-tap Quick Setup next time.
 */
data class RememberedOnboardingPreferences(
    val hasCompletedOnboarding: Boolean = false,
    val wasSkipped: Boolean = false,
    val preferredMode: PreferredStreamMode = PreferredStreamMode.CAMERA,
    val preferredMicrophoneLabel: String = "Built-in Phone Microphone",
    val preferredQualityTier: CompatibilityProfileTier = CompatibilityProfileTier.BALANCED,
    val preferredPrivacy: TestStreamPrivacyOption = TestStreamPrivacyOption.UNLISTED,
    val experienceMode: StudioExperienceMode = StudioExperienceMode.EASY,
    val selectedDestinationIds: List<String> = listOf("yt-main"),
    val micTestPassed: Boolean = false,
)

data class QuickSetupSummary(
    val isAvailable: Boolean,
    val headline: String,
    val detailsLine: String,
)

object SmartFirstTimeExperienceEngine {

    fun nextStep(current: FirstTimeStep): FirstTimeStep {
        val entries = FirstTimeStep.entries
        val idx = entries.indexOf(current)
        return if (idx + 1 < entries.size) entries[idx + 1] else current
    }

    fun previousStep(current: FirstTimeStep): FirstTimeStep {
        val entries = FirstTimeStep.entries
        val idx = entries.indexOf(current)
        return if (idx > 0) entries[idx - 1] else current
    }

    fun evaluatePlatformTestStreamSupport(platformKey: String): PlatformTestStreamSupport =
        when (platformKey.uppercase()) {
            "YOUTUBE" -> PlatformTestStreamSupport(
                platformKey = "YOUTUBE",
                platformName = "YouTube",
                supportsPrivateOrUnlistedTest = true,
                recommendedPrivacy = TestStreamPrivacyOption.UNLISTED,
                honestExplanation = "YouTube supports Unlisted (link-only) and Private test broadcasts natively via YouTube Live API.",
            )
            "FACEBOOK_LIVE" -> PlatformTestStreamSupport(
                platformKey = "FACEBOOK_LIVE",
                platformName = "Facebook Page",
                supportsPrivateOrUnlistedTest = false,
                recommendedPrivacy = TestStreamPrivacyOption.PUBLIC,
                honestExplanation = "Facebook Pages publish live streams publicly by default; private test broadcasts require Page Test Broadcast permission.",
            )
            else -> PlatformTestStreamSupport(
                platformKey = "CUSTOM_RTMP",
                platformName = "Custom RTMP",
                supportsPrivateOrUnlistedTest = false,
                recommendedPrivacy = TestStreamPrivacyOption.PUBLIC,
                honestExplanation = "RTMP servers do not have a universal privacy switch. Set visibility inside your streaming server dashboard.",
            )
        }

    fun shouldShowOnboardingOnLaunch(
        prefs: RememberedOnboardingPreferences,
        autoStartBypass: Boolean = false,
    ): Boolean = !autoStartBypass && !prefs.hasCompletedOnboarding && !prefs.wasSkipped

    fun buildQuickSetupSummary(prefs: RememberedOnboardingPreferences): QuickSetupSummary {
        val available = prefs.hasCompletedOnboarding || prefs.wasSkipped
        val modeLabel = if (prefs.preferredMode == PreferredStreamMode.SCREEN_GAME) "Screen Live" else "Camera Live"
        val tierLabel = prefs.preferredQualityTier.displayLabel
        val privacyLabel = prefs.preferredPrivacy.displayLabel
        return QuickSetupSummary(
            isAvailable = available,
            headline = "Quick Setup Ready ($modeLabel)",
            detailsLine = "$modeLabel · Auto $tierLabel · ${prefs.preferredMicrophoneLabel} · $privacyLabel",
        )
    }
}
