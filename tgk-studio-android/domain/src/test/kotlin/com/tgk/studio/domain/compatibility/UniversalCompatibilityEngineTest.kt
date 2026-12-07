package com.tgk.studio.domain.compatibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalCompatibilityEngineTest {

    private fun entryPhone() = AndroidDeviceCapabilitySnapshot(
        deviceLabel = "Budget Android Go (API 28)",
        androidApiLevel = 28,
        androidVersionLabel = "9",
        totalRamMb = 3072,
        availableRamMb = 900,
        isLowRamDevice = true,
        cpuCores = 4,
        is64BitCpu = false,
        cpuSocModel = "MT6739",
        gpuRenderer = "PowerVR GE8100",
        glEsMajorVersion = 3,
        videoEncoders = listOf(
            HardwareVideoEncoderCapability(
                codecName = "OMX.MTK.VIDEO.ENCODER.AVC",
                mimeType = "video/avc",
                isHardwareAccelerated = true,
                maxWidth = 1280,
                maxHeight = 720,
                maxFpsAtMaxRes = 30,
                maxConcurrentInstances = 1,
            ),
        ),
        camera = CameraHardwareCapability(
            hasBackCamera = true,
            hasFrontCamera = true,
            hardwareLevel = CameraHardwareSupportLevel.LEGACY,
            maxVideoWidth = 1280,
            maxVideoHeight = 720,
            supports60FpsVideo = false,
        ),
        audio = AudioHardwareCapability(
            hasBuiltInMic = true,
            hasUsbAudioInput = false,
            hasWiredHeadset = false,
            hasBluetoothAudioInput = true,
            supportsInternalPlaybackCapture = false,
        ),
        availableStorageMb = 1200,
        thermalState = ThermalState.NOMINAL,
    )

    private fun midRangePhone() = AndroidDeviceCapabilitySnapshot(
        deviceLabel = "Mid-Range 5G Phone (API 33)",
        androidApiLevel = 33,
        androidVersionLabel = "13",
        totalRamMb = 8192,
        availableRamMb = 3400,
        isLowRamDevice = false,
        cpuCores = 8,
        is64BitCpu = true,
        cpuSocModel = "Snapdragon 7 Gen 1",
        gpuRenderer = "Adreno 644",
        glEsMajorVersion = 3,
        videoEncoders = listOf(
            HardwareVideoEncoderCapability(
                codecName = "c2.qti.avc.encoder",
                mimeType = "video/avc",
                isHardwareAccelerated = true,
                maxWidth = 1920,
                maxHeight = 1080,
                maxFpsAtMaxRes = 30,
                maxConcurrentInstances = 2,
            ),
        ),
        camera = CameraHardwareCapability(
            hasBackCamera = true,
            hasFrontCamera = true,
            hardwareLevel = CameraHardwareSupportLevel.FULL,
            maxVideoWidth = 1920,
            maxVideoHeight = 1080,
            supports60FpsVideo = false,
        ),
        audio = AudioHardwareCapability(
            hasBuiltInMic = true,
            hasUsbAudioInput = true,
            hasWiredHeadset = false,
            hasBluetoothAudioInput = false,
            supportsInternalPlaybackCapture = true,
        ),
        availableStorageMb = 18000,
        thermalState = ThermalState.NOMINAL,
    )

    private fun flagshipPhone() = AndroidDeviceCapabilitySnapshot(
        deviceLabel = "Flagship Pro (API 35)",
        androidApiLevel = 35,
        androidVersionLabel = "15",
        totalRamMb = 12288,
        availableRamMb = 6200,
        isLowRamDevice = false,
        cpuCores = 8,
        is64BitCpu = true,
        cpuSocModel = "Snapdragon 8 Gen 3",
        gpuRenderer = "Adreno 750",
        glEsMajorVersion = 3,
        videoEncoders = listOf(
            HardwareVideoEncoderCapability(
                codecName = "c2.qti.avc.encoder",
                mimeType = "video/avc",
                isHardwareAccelerated = true,
                maxWidth = 3840,
                maxHeight = 2160,
                maxFpsAtMaxRes = 60,
                maxConcurrentInstances = 4,
            ),
            HardwareVideoEncoderCapability(
                codecName = "c2.qti.hevc.encoder",
                mimeType = "video/hevc",
                isHardwareAccelerated = true,
                maxWidth = 3840,
                maxHeight = 2160,
                maxFpsAtMaxRes = 60,
                maxConcurrentInstances = 3,
            ),
        ),
        camera = CameraHardwareCapability(
            hasBackCamera = true,
            hasFrontCamera = true,
            hardwareLevel = CameraHardwareSupportLevel.LEVEL_3,
            maxVideoWidth = 3840,
            maxVideoHeight = 2160,
            supports60FpsVideo = true,
        ),
        audio = AudioHardwareCapability(
            hasBuiltInMic = true,
            hasUsbAudioInput = true,
            hasWiredHeadset = true,
            hasBluetoothAudioInput = false,
            supportsInternalPlaybackCapture = true,
        ),
        availableStorageMb = 64000,
        thermalState = ThermalState.NOMINAL,
    )

    @Test
    fun `classifies entry, mid-range, and flagship Android devices into PERFORMANCE, BALANCED, and HIGH QUALITY`() {
        val perf = UniversalCompatibilityEngine.evaluate(entryPhone())
        assertEquals(CompatibilityProfileTier.PERFORMANCE, perf.recommendedProfile)
        assertEquals(VideoResolution.P540, perf.resolution)
        assertEquals(30, perf.fps)
        assertEquals(1, perf.maxPracticalOutputs)
        assertFalse(perf.supportsDualOrientation)
        assertTrue(perf.warnings.any { it.code == "INTERNAL_AUDIO_UNAVAILABLE" })
        assertTrue(perf.warnings.any { it.code == "SINGLE_ENCODER_LIMIT" })
        assertTrue(perf.warnings.any { it.code == "STORAGE_LOW" })

        val balanced = UniversalCompatibilityEngine.evaluate(midRangePhone())
        assertEquals(CompatibilityProfileTier.BALANCED, balanced.recommendedProfile)
        assertEquals(VideoResolution.P1080, balanced.resolution)
        assertEquals(30, balanced.fps)
        assertEquals(2, balanced.maxPracticalOutputs)
        assertTrue(balanced.supportsDualOrientation)

        val high = UniversalCompatibilityEngine.evaluate(flagshipPhone())
        assertEquals(CompatibilityProfileTier.HIGH_QUALITY, high.recommendedProfile)
        assertEquals(VideoResolution.P1080, high.resolution)
        assertEquals(60, high.fps)
        assertEquals(4, high.maxPracticalOutputs)
        assertTrue(high.supportsDualOrientation)
    }

    @Test
    fun `never forces unsupported 1080p60 or multiple encoders on an entry 720p30 single-encoder phone`() {
        val clamped = UniversalCompatibilityEngine.clampRequestedSettings(
            snapshot = entryPhone(),
            requested = RequestedStreamSettings(
                resolution = VideoResolution.P1080,
                fps = 60,
                bitrateKbps = 8000,
                preferHevc = true,
                requestedSimultaneousOutputs = 3,
                requireDualOrientation = true,
            ),
        )
        assertTrue(clamped.wasClamped)
        assertEquals(VideoResolution.P720, clamped.resolution)
        assertEquals(30, clamped.fps)
        assertEquals("video/avc", clamped.encoderMime)
        assertEquals(1, clamped.allowedOutputs)
        assertFalse(clamped.dualOrientationAllowed)
        assertTrue(clamped.warnings.any { it.code == "UNSUPPORTED_RESOLUTION_CLAMPED" })
        assertTrue(clamped.warnings.any { it.code == "UNSUPPORTED_FPS_CLAMPED" })
        assertTrue(clamped.warnings.any { it.code == "ENCODER_OUTPUT_CAP_ENFORCED" })
        assertTrue(clamped.warnings.any { it.code == "DUAL_ORIENTATION_UNSUPPORTED" })
    }

    @Test
    fun `downgrades flagship to PERFORMANCE when device thermal state is SEVERE`() {
        val hotFlagship = flagshipPhone().copy(thermalState = ThermalState.SEVERE)
        val rec = UniversalCompatibilityEngine.evaluate(hotFlagship)
        assertEquals(CompatibilityProfileTier.PERFORMANCE, rec.recommendedProfile)
        assertFalse(rec.supportsDualOrientation)
        assertTrue(rec.warnings.any { it.code == "THERMAL_ELEVATED" })
    }
}
