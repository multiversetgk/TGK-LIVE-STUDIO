package com.tgk.studio.domain.performance

import com.tgk.studio.domain.multioutput.DestinationPlatform
import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.multioutput.StreamOutputProfile
import com.tgk.studio.domain.multioutput.VideoCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LightweightPerformanceEngineTest {

    @Test
    fun `detects entry mid-range and flagship tiers and selects safe default quality profiles`() {
        val entry = LightweightPerformanceEngine.selectSuitableQualityProfile(
            DeviceHardwareProfile(
                totalRamMb = 4096,
                cpuCores = 8,
                maxHardwareH264Encoders = 1,
                supportsHardwareHevc = false,
                supportsGlEs3 = true,
                isLowRamDevice = true,
            ),
        )
        assertEquals(DeviceHardwareTier.ENTRY, entry.tier)
        assertEquals(OutputResolution.HD_720P, entry.resolution)
        assertEquals(30, entry.fps)
        assertFalse(entry.allowDualOrientation)

        val flagship = LightweightPerformanceEngine.selectSuitableQualityProfile(
            DeviceHardwareProfile(
                totalRamMb = 12288,
                cpuCores = 8,
                maxHardwareH264Encoders = 3,
                supportsHardwareHevc = true,
                supportsGlEs3 = true,
                isLowRamDevice = false,
            ),
        )
        assertEquals(DeviceHardwareTier.FLAGSHIP, flagship.tier)
        assertEquals(OutputResolution.HD_1080P, flagship.resolution)
        assertEquals(60, flagship.fps)
        assertTrue(flagship.allowDualOrientation)
    }

    @Test
    fun `shares one hardware encoder across compatible destinations and rejects encoder overflow`() {
        val sharedProfile = StreamOutputProfile(
            orientation = OutputOrientation.LANDSCAPE_16_9,
            resolution = OutputResolution.HD_1080P,
            fps = 60,
            videoBitrateKbps = 6000,
            audioBitrateKbps = 128,
            codec = VideoCodec.H264_HARDWARE,
        )
        val portraitProfile = sharedProfile.copy(
            orientation = OutputOrientation.PORTRAIT_9_16,
            videoBitrateKbps = 4000,
        )

        val fourDestinations = listOf(
            OutputDestinationConfig("yt-a", DestinationPlatform.YOUTUBE, "YouTube A", "rtmp://a", sharedProfile),
            OutputDestinationConfig("fb-a", DestinationPlatform.FACEBOOK_LIVE, "Facebook A", "rtmps://b", sharedProfile),
            OutputDestinationConfig("yt-b", DestinationPlatform.YOUTUBE, "YouTube B", "rtmp://c", portraitProfile),
            OutputDestinationConfig("rtmp-b", DestinationPlatform.CUSTOM_RTMP, "RTMP B", "rtmp://d", portraitProfile),
        )

        val planOn2Enc = LightweightPerformanceEngine.planSharedEncoding(fourDestinations, maxHardwareEncoders = 2)
        assertTrue(planOn2Enc.withinHardwareLimit)
        assertEquals(2, planOn2Enc.uniqueEncodersRequired)
        assertEquals(2, planOn2Enc.duplicateEncodersAvoided)
        assertEquals(50, planOn2Enc.estimatedEncoderCpuReductionPercent)
        assertNull(planOn2Enc.rejectionReason)

        // Never silently promises unlimited outputs when device only has 1 encoder
        val planOn1Enc = LightweightPerformanceEngine.planSharedEncoding(fourDestinations, maxHardwareEncoders = 1)
        assertFalse(planOn1Enc.withinHardwareLimit)
        assertNotNull(planOn1Enc.rejectionReason)
    }

    @Test
    fun `shows clear warning BEFORE reducing quality and protects immediately on critical heat`() {
        val warmTelemetry = LiveResourceTelemetry(
            cpuUsagePercent = 82.0,
            ramUsagePercent = 70.0,
            gpuFrameTimeMs = 19.0,
            batteryTempCelsius = 41.8,
            batteryLevelPercent = 54,
            thermalSeverity = ThermalSeverity.SEVERE,
            droppedFramePercent = 4.5,
            activeVideoEncoders = 1,
            activeAudioBuses = 2,
            estimatedUploadKbps = 7000,
        )

        // Stage 1: Warn first (countdown active, quality not reduced yet)
        val warningDecision = LightweightPerformanceEngine.evaluateAutomaticProtection(
            telemetry = warmTelemetry,
            currentResolution = OutputResolution.HD_1080P,
            currentFps = 60,
            currentBitrateKbps = 6000,
            warningElapsedSeconds = 2,
            warningWindowSeconds = 10,
        )
        assertEquals(PerformanceProtectionStage.WARNING_BEFORE_REDUCTION, warningDecision.stage)
        assertEquals(8, warningDecision.warningCountdownSeconds)
        assertNotNull(warningDecision.warningMessage)
        assertEquals(30, warningDecision.proposedFps)

        // Stage 2: After warning countdown elapses, apply reduction cleanly
        val reducedDecision = LightweightPerformanceEngine.evaluateAutomaticProtection(
            telemetry = warmTelemetry,
            currentResolution = OutputResolution.HD_1080P,
            currentFps = 60,
            currentBitrateKbps = 6000,
            warningElapsedSeconds = 10,
            warningWindowSeconds = 10,
        )
        assertEquals(PerformanceProtectionStage.QUALITY_REDUCED, reducedDecision.stage)
        assertEquals(30, reducedDecision.proposedFps)

        // Critical thermal overload protects device immediately
        val criticalDecision = LightweightPerformanceEngine.evaluateAutomaticProtection(
            telemetry = warmTelemetry.copy(
                batteryTempCelsius = 46.2,
                thermalSeverity = ThermalSeverity.CRITICAL,
            ),
            currentResolution = OutputResolution.HD_1080P,
            currentFps = 60,
            currentBitrateKbps = 6000,
            warningElapsedSeconds = 0,
        )
        assertEquals(PerformanceProtectionStage.EMERGENCY_THERMAL_PROTECTION, criticalDecision.stage)
        assertEquals(OutputResolution.SD_540P, criticalDecision.proposedResolution)
        assertTrue(criticalDecision.shouldReleaseIdleCaches)
    }

    @Test
    fun `bounded media buffer pool eliminates allocation churn and releases unused buffers`() {
        val pool = BoundedMediaBufferPool(bufferSizeBytes = 65536, maxPooledBuffers = 8)
        repeat(500) {
            val buf = pool.acquire()
            pool.release(buf)
        }
        assertEquals(1L, pool.totalAllocations)
        assertEquals(499L, pool.totalPoolHits)
        assertTrue(pool.reuseHitRatePercent() >= 99.5)

        pool.clearUnused()
        assertEquals(0, pool.pooledCount())
    }
}
