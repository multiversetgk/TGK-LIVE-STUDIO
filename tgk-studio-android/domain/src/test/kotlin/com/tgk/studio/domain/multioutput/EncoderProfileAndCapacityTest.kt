package com.tgk.studio.domain.multioutput

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkResult
import org.junit.Test

class EncoderProfileAndCapacityTest {

    private val profileManager = EncoderProfileManager()

    private fun destination(
        id: String,
        platform: DestinationPlatform = DestinationPlatform.YOUTUBE,
        profile: OutputEncodingProfile = OutputEncodingProfile(),
    ) = OutputDestinationConfig(
        id = id,
        displayName = "Output-$id",
        platform = platform,
        adapterKey = when (platform) {
            DestinationPlatform.YOUTUBE -> "youtube_live"
            DestinationPlatform.FACEBOOK_LIVE -> "facebook_live"
            else -> "custom_rtmp"
        },
        accountOrPageId = "acct-$id",
        ingestUrl = "rtmps://a.rtmps.youtube.com:443/live2",
        keystoreSecretAlias = "alias-$id",
        encryptedStreamKey = "enc-$id",
        profile = profile,
    )

    @Test
    fun `compatible destinations across platforms deduplicate into a single shared encoder pipeline`() {
        val sharedProfile = OutputEncodingProfile(
            orientation = OutputOrientation.LANDSCAPE_16_9,
            resolution = OutputResolution.HD_720P_LANDSCAPE,
            fps = 30,
            videoBitrateBps = 4_500_000,
        )
        val destinations = listOf(
            destination("yt-main", DestinationPlatform.YOUTUBE, sharedProfile),
            destination("yt-gaming", DestinationPlatform.YOUTUBE, sharedProfile),
            destination("fb-page", DestinationPlatform.FACEBOOK_LIVE, sharedProfile),
            destination("rtmp-custom", DestinationPlatform.CUSTOM_RTMP, sharedProfile),
        )

        val plans = profileManager.planSharedPipelines(destinations)

        assertThat(plans).hasSize(1)
        assertThat(plans.first().assignedOutputIds)
            .containsExactly("yt-main", "yt-gaming", "fb-page", "rtmp-custom")
    }

    @Test
    fun `landscape, portrait, and custom resolutions allocate independent encoding pipelines`() {
        val landscape = OutputEncodingProfile(
            orientation = OutputOrientation.LANDSCAPE_16_9,
            resolution = OutputResolution.FHD_1080P_LANDSCAPE,
            fps = 60,
            videoBitrateBps = 6_000_000,
        )
        val portrait = OutputEncodingProfile(
            orientation = OutputOrientation.PORTRAIT_9_16,
            resolution = OutputResolution.HD_720P_PORTRAIT,
            fps = 30,
            videoBitrateBps = 3_500_000,
        )
        val customSquare = OutputEncodingProfile(
            orientation = OutputOrientation.CUSTOM,
            resolution = OutputResolution(1080, 1080),
            fps = 30,
            videoBitrateBps = 4_000_000,
        )

        val plans = profileManager.planSharedPipelines(
            listOf(
                destination("yt-16x9", profile = landscape),
                destination("yt-9x16", profile = portrait),
                destination("rtmp-square", DestinationPlatform.CUSTOM_RTMP, customSquare),
            ),
        )

        assertThat(plans).hasSize(3)
    }

    @Test
    fun `capacity manager blocks exceeding hardware encoder limit and suggests sharing existing pipeline`() {
        val singleEncoderProvider = object : EncoderHardwareLimitsProvider {
            override fun queryLimits() = DeviceHardwareEncoderLimits(
                maxHardwareVideoEncoders = 1,
                maxSupportedWidth = 1920,
                maxSupportedHeight = 1080,
                maxSupportedBitrateBps = 12_000_000,
                supportsSoftwareFallback = false,
            )

            override fun estimateAvailableUploadBandwidthBps(): Long = 20_000_000L
        }
        val capacityManager = OutputCapacityManager(singleEncoderProvider, profileManager)

        val activeProfile = OutputEncodingProfile(
            orientation = OutputOrientation.LANDSCAPE_16_9,
            resolution = OutputResolution.HD_720P_LANDSCAPE,
            fps = 30,
            videoBitrateBps = 4_500_000,
        )
        val activePipeline = SharedEncoderPipelineInfo(
            pipelineId = "enc-16x9-active",
            profile = activeProfile,
            encoderName = "c2.qti.avc.encoder",
            isHardwareAccelerated = true,
            subscriberOutputIds = setOf("yt-1"),
        )

        // Compatible destination requires 0 additional hardware encoders -> ADMITTED
        val compatibleSecond = destination("yt-2", profile = activeProfile)
        val compatibleDecision = capacityManager.evaluateAdmission(
            destination = compatibleSecond,
            activePipelines = listOf(activePipeline),
            activeDestinations = listOf(destination("yt-1", profile = activeProfile)),
        )
        assertThat(compatibleDecision.admitted).isTrue()
        assertThat(compatibleDecision.requiresNewEncoder).isFalse()
        assertThat(compatibleDecision.targetPipelineId).isEqualTo("enc-16x9-active")

        // Incompatible destination requires a 2nd encoder -> REJECTED with merge suggestion
        val incompatibleSecond = destination(
            "yt-3",
            profile = activeProfile.copy(videoBitrateBps = 6_000_000),
        )
        val rejectedDecision = capacityManager.evaluateAdmission(
            destination = incompatibleSecond,
            activePipelines = listOf(activePipeline),
            activeDestinations = listOf(destination("yt-1", profile = activeProfile)),
        )
        assertThat(rejectedDecision.admitted).isFalse()
        assertThat(rejectedDecision.rejectionError?.code).isEqualTo("HARDWARE_ENCODER_LIMIT_REACHED")
        assertThat(rejectedDecision.warnings).isNotEmpty()
        assertThat(rejectedDecision.warnings.first().mergeIntoPipelineId).isEqualTo("enc-16x9-active")
    }

    @Test
    fun `capacity manager emits critical adaptive suggestion on high dropped frame ratio`() {
        val limitsProvider = object : EncoderHardwareLimitsProvider {
            override fun queryLimits() = DeviceHardwareEncoderLimits(
                maxHardwareVideoEncoders = 2,
                maxSupportedWidth = 1920,
                maxSupportedHeight = 1080,
                maxSupportedBitrateBps = 20_000_000,
            )

            override fun estimateAvailableUploadBandwidthBps(): Long = 10_000_000L
        }
        val capacityManager = OutputCapacityManager(limitsProvider, profileManager)
        val dest = destination(
            "yt-1080p",
            profile = OutputEncodingProfile(
                orientation = OutputOrientation.LANDSCAPE_16_9,
                resolution = OutputResolution.FHD_1080P_LANDSCAPE,
                fps = 60,
                videoBitrateBps = 6_000_000,
            ),
        )
        val telemetry = mapOf(
            dest.id to OutputTelemetrySnapshot(
                outputId = dest.id,
                sharedPipelineId = "enc-1",
                framesSent = 85,
                droppedFrames = 15, // 15% drop rate -> CRITICAL
                currentBandwidthBps = 4_000_000,
                targetBitrateBps = 6_128_000,
            ),
        )

        val suggestions = capacityManager.generateAdaptiveSuggestions(
            destinations = listOf(dest),
            activePipelines = emptyList(),
            telemetry = telemetry,
        )

        assertThat(suggestions).isNotEmpty()
        val top = suggestions.first()
        assertThat(top.severity).isEqualTo(SuggestionSeverity.CRITICAL)
        assertThat(top.reasonCode).isEqualTo("HIGH_DROPPED_FRAMES")
        assertThat(top.recommendedProfile?.resolution).isEqualTo(OutputResolution.HD_720P_LANDSCAPE)
        assertThat(top.recommendedProfile?.fps).isEqualTo(30)
        assertThat(top.recommendedProfile?.videoBitrateBps).isLessThan(dest.profile.videoBitrateBps)
    }

    @Test
    fun `odd dimensions and mismatched orientations fail profile validation`() {
        val oddRes = OutputResolution(1281, 720).validate()
        assertThat(oddRes).isInstanceOf(TgkResult.Failure::class.java)

        val portraitWithLandscapeDims = OutputEncodingProfile(
            orientation = OutputOrientation.PORTRAIT_9_16,
            resolution = OutputResolution.HD_720P_LANDSCAPE,
        ).validate()
        assertThat(portraitWithLandscapeDims).isInstanceOf(TgkResult.Failure::class.java)
    }
}
