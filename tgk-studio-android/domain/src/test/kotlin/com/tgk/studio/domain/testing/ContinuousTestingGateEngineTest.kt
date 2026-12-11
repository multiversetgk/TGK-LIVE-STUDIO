package com.tgk.studio.domain.testing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinuousTestingGateEngineTest {

    private fun allPassingGates(): List<GateExecutionRecord> =
        PostFeatureGate.entries.map {
            GateExecutionRecord(it, GateOutcome.PASSED, "Verified in automated suite")
        }

    private fun sampleBuiltFeature(
        id: String = "gaming-screencast",
        name: String = "Advanced Gaming Screencast",
        gates: List<GateExecutionRecord> = allPassingGates(),
        status: FeatureStatus = FeatureStatus.BUILT,
    ) = FeatureStatusRecord(
        featureId = id,
        featureName = name,
        androidModules = listOf(":core-media", ":feature-live-studio"),
        status = status,
        gateResults = gates,
    )

    @Test
    fun `rejects VERIFIED_ON_DEVICE when hardware evidence is missing or from an emulator`() {
        val built = sampleBuiltFeature()

        val noHardware = ContinuousTestingGateEngine.attemptStatusPromotion(
            record = built,
            targetStatus = FeatureStatus.VERIFIED_ON_DEVICE,
            hardwareEvidence = null,
        )
        assertTrue(noHardware is StatusPromotionResult.Rejected)
        assertEquals("HARDWARE_EVIDENCE_REQUIRED", (noHardware as StatusPromotionResult.Rejected).code)

        val emulatorEvidence = HardwareVerificationEvidence(
            deviceModel = "sdk_gphone64_arm64",
            androidApiLevel = 35,
            buildFingerprint = "google/sdk_gphone64_arm64/emu64a:15/AP31/userdebug",
            testedEnvironments = setOf(TestEnvironmentType.ANDROID_EMULATOR),
            verifiedAtIsoUtc = "2026-12-04T11:00:00Z",
            testLogReference = "logs/emu.log",
        )
        val emulatorRejected = ContinuousTestingGateEngine.attemptStatusPromotion(
            record = built,
            targetStatus = FeatureStatus.VERIFIED_ON_DEVICE,
            hardwareEvidence = emulatorEvidence,
        )
        assertTrue(emulatorRejected is StatusPromotionResult.Rejected)
        assertEquals("HARDWARE_EVIDENCE_REQUIRED", (emulatorRejected as StatusPromotionResult.Rejected).code)
    }

    @Test
    fun `accepts VERIFIED_ON_DEVICE only when genuine physical Android device proof and all 10 gates pass`() {
        val built = sampleBuiltFeature()
        val realDeviceEvidence = HardwareVerificationEvidence(
            deviceModel = "Pixel 8 Pro",
            androidApiLevel = 35,
            buildFingerprint = "google/husky/husky:15/AP3A.241005.015/12366759:user/release-keys",
            testedEnvironments = setOf(
                TestEnvironmentType.PHYSICAL_ANDROID_DEVICES,
                TestEnvironmentType.WIFI_AND_MOBILE_NETWORKS,
                TestEnvironmentType.USB_AND_BLUETOOTH_MICS,
            ),
            verifiedAtIsoUtc = "2026-12-04T11:05:00Z",
            testLogReference = "benchmarks/pixel8pro-20261204.csv",
        )

        val promoted = ContinuousTestingGateEngine.attemptStatusPromotion(
            record = built,
            targetStatus = FeatureStatus.VERIFIED_ON_DEVICE,
            hardwareEvidence = realDeviceEvidence,
        )
        assertTrue(promoted is StatusPromotionResult.Accepted)
        assertEquals(
            FeatureStatus.VERIFIED_ON_DEVICE,
            (promoted as StatusPromotionResult.Accepted).updated.status,
        )
    }

    @Test
    fun `blocks TESTED promotion if any of the 10 mandatory post-feature gates failed`() {
        val partialGates = allPassingGates().map {
            if (it.gate == PostFeatureGate.VERIFY_RESOURCE_CLEANUP) {
                it.copy(outcome = GateOutcome.FAILED, evidence = "Leaked MediaCodec surface detected")
            } else {
                it
            }
        }
        val result = ContinuousTestingGateEngine.attemptStatusPromotion(
            record = sampleBuiltFeature(gates = partialGates),
            targetStatus = FeatureStatus.TESTED,
        )
        assertTrue(result is StatusPromotionResult.Rejected)
        assertEquals("MANDATORY_GATES_INCOMPLETE", (result as StatusPromotionResult.Rejected).code)
    }

    @Test
    fun `blocks build progression immediately whenever any existing feature regresses to FAILED`() {
        val features = listOf(
            sampleBuiltFeature("home", "Home Dashboard", status = FeatureStatus.TESTED),
            sampleBuiltFeature("audio", "Professional Audio Console", status = FeatureStatus.FAILED),
        )
        val summary = ContinuousTestingGateEngine.evaluateBuildStability(features, allPassingGates())
        assertEquals(BuildStabilityVerdict.BLOCKED_REGRESSION_MUST_FIX_FIRST, summary.verdict)
        assertEquals(listOf("Professional Audio Console"), summary.failedFeatures)
    }

    @Test
    fun `generates accurate feature status markdown with zero fabricated device claims`() {
        val features = listOf(
            sampleBuiltFeature("perf", "Lightweight Performance Engine", status = FeatureStatus.TESTED),
        )
        val md = ContinuousTestingGateEngine.generateFeatureStatusMarkdown(features, allPassingGates())
        assertTrue(md.contains("STABLE_READY_FOR_NEXT_PHASE"))
        assertTrue(md.contains("Verified On Physical Android Device**: `0 / 1`"))
        assertTrue(md.contains("Pending physical Android device run"))
    }
}
