package com.tgk.studio.domain.testing

/**
 * Strict 6-state feature maturity lifecycle required by TGK STUDIO Continuous Testing.
 *
 * CRITICAL HONESTY RULE:
 * [VERIFIED_ON_DEVICE] can NEVER be assigned unless genuine physical Android hardware
 * verification evidence ([HardwareVerificationEvidence]) is attached and validated.
 */
enum class FeatureStatus(val displayLabel: String) {
    NOT_STARTED("NOT STARTED"),
    IN_DEVELOPMENT("IN DEVELOPMENT"),
    BUILT("BUILT"),
    TESTED("TESTED"),
    VERIFIED_ON_DEVICE("VERIFIED ON DEVICE"),
    FAILED("FAILED"),
}

/**
 * Mandatory 10-step verification gate executed after EVERY feature change.
 */
enum class PostFeatureGate(val stepNumber: Int, val title: String) {
    COMPILE_CHANGED_MODULE(1, "Compile the changed module"),
    RUN_UNIT_TESTS(2, "Run relevant unit tests"),
    RUN_INTEGRATION_TESTS(3, "Run integration tests"),
    CHECK_FEATURE_REGRESSIONS(4, "Check existing feature regressions"),
    VERIFY_NAVIGATION(5, "Verify navigation"),
    VERIFY_PERMISSION_HANDLING(6, "Verify permission handling"),
    VERIFY_LIFECYCLE_HANDLING(7, "Verify lifecycle handling"),
    VERIFY_RESOURCE_CLEANUP(8, "Verify resource cleanup"),
    VERIFY_ERROR_HANDLING(9, "Verify error handling"),
    UPDATE_BUILD_REPORT(10, "Update the build report"),
}

/**
 * Required multi-environment validation matrix.
 */
enum class TestEnvironmentType(val label: String) {
    ANDROID_EMULATOR("Android Emulator (where supported)"),
    PHYSICAL_ANDROID_DEVICES("Physical Android Devices"),
    ANDROID_VERSIONS("Different Android Versions (API 26–35)"),
    SCREEN_SIZES("Different Screen Sizes (Compact, Large, Foldable, Tablet)"),
    HARDWARE_ENCODERS("Different Hardware Encoders (1 / 2 / 3+ MediaCodec)"),
    WIFI_AND_MOBILE_NETWORKS("Wi-Fi and Mobile Networks (5G/LTE/Handoff)"),
    USB_AND_BLUETOOTH_MICS("USB and Bluetooth Microphones"),
}

enum class GateOutcome {
    PASSED,
    FAILED,
    PENDING_HARDWARE,
}

data class GateExecutionRecord(
    val gate: PostFeatureGate,
    val outcome: GateOutcome,
    val evidence: String,
)

/**
 * Real physical Android device attestation required before any feature can be promoted
 * to [FeatureStatus.VERIFIED_ON_DEVICE].
 */
data class HardwareVerificationEvidence(
    val deviceModel: String,
    val androidApiLevel: Int,
    val buildFingerprint: String,
    val testedEnvironments: Set<TestEnvironmentType>,
    val verifiedAtIsoUtc: String,
    val testLogReference: String,
) {
    fun isValidPhysicalHardwareProof(): Boolean {
        val model = deviceModel.trim()
        val fp = buildFingerprint.trim()
        if (model.isEmpty() || fp.isEmpty() || testLogReference.isBlank() || verifiedAtIsoUtc.isBlank()) {
            return false
        }
        if (androidApiLevel < 26) return false
        val lower = "$model $fp".lowercase()
        val looksLikeEmulator =
            lower.contains("generic") ||
                lower.contains("sdk_gphone") ||
                lower.contains("emulator") ||
                lower.contains("goldfish") ||
                lower.contains("ranchu")
        return !looksLikeEmulator && testedEnvironments.contains(TestEnvironmentType.PHYSICAL_ANDROID_DEVICES)
    }
}

data class FeatureStatusRecord(
    val featureId: String,
    val featureName: String,
    val androidModules: List<String>,
    val status: FeatureStatus,
    val gateResults: List<GateExecutionRecord>,
    val hardwareEvidence: HardwareVerificationEvidence? = null,
    val regressionNotes: String? = null,
)

enum class BuildStabilityVerdict {
    STABLE_READY_FOR_NEXT_PHASE,
    BLOCKED_REGRESSION_MUST_FIX_FIRST,
    BLOCKED_INCOMPLETE_GATES,
}

data class ContinuousTestingSummary(
    val verdict: BuildStabilityVerdict,
    val totalFeatures: Int,
    val failedFeatures: List<String>,
    val missingOrFailedGates: List<PostFeatureGate>,
    val verifiedOnDeviceCount: Int,
    val testedCount: Int,
    val blockingReason: String?,
)

sealed class StatusPromotionResult {
    data class Accepted(val updated: FeatureStatusRecord) : StatusPromotionResult()
    data class Rejected(val code: String, val reason: String) : StatusPromotionResult()
}

/**
 * Deterministic Continuous Testing Gate Engine.
 * - Enforces all 10 post-feature verification gates before marking a feature [FeatureStatus.TESTED].
 * - Rejects [FeatureStatus.VERIFIED_ON_DEVICE] unless valid physical hardware evidence is supplied.
 * - Blocks advancing to new work whenever an existing feature regresses to [FeatureStatus.FAILED].
 */
object ContinuousTestingGateEngine {

    fun attemptStatusPromotion(
        record: FeatureStatusRecord,
        targetStatus: FeatureStatus,
        hardwareEvidence: HardwareVerificationEvidence? = record.hardwareEvidence,
    ): StatusPromotionResult {
        if (targetStatus == FeatureStatus.VERIFIED_ON_DEVICE) {
            if (hardwareEvidence == null || !hardwareEvidence.isValidPhysicalHardwareProof()) {
                return StatusPromotionResult.Rejected(
                    code = "HARDWARE_EVIDENCE_REQUIRED",
                    reason = "Feature '${record.featureName}' cannot be marked VERIFIED ON DEVICE without valid non-emulator physical Android hardware verification evidence.",
                )
            }
            val failedOrMissing = missingOrFailedGates(record.gateResults)
            if (failedOrMissing.isNotEmpty()) {
                return StatusPromotionResult.Rejected(
                    code = "MANDATORY_GATES_INCOMPLETE",
                    reason = "Cannot verify on device while post-feature gates are incomplete: ${failedOrMissing.joinToString { it.title }}",
                )
            }
            return StatusPromotionResult.Accepted(
                record.copy(
                    status = FeatureStatus.VERIFIED_ON_DEVICE,
                    hardwareEvidence = hardwareEvidence,
                ),
            )
        }

        if (targetStatus == FeatureStatus.TESTED) {
            val failedOrMissing = missingOrFailedGates(record.gateResults)
            if (failedOrMissing.isNotEmpty()) {
                return StatusPromotionResult.Rejected(
                    code = "MANDATORY_GATES_INCOMPLETE",
                    reason = "All 10 post-feature gates must pass before marking '${record.featureName}' as TESTED. Missing/failed: ${failedOrMissing.joinToString { it.title }}",
                )
            }
        }

        return StatusPromotionResult.Accepted(record.copy(status = targetStatus))
    }

    fun missingOrFailedGates(gateResults: List<GateExecutionRecord>): List<PostFeatureGate> {
        val byGate = gateResults.associateBy { it.gate }
        return PostFeatureGate.entries.filter { gate ->
            byGate[gate]?.outcome != GateOutcome.PASSED
        }
    }

    fun evaluateBuildStability(
        features: List<FeatureStatusRecord>,
        latestGates: List<GateExecutionRecord>,
    ): ContinuousTestingSummary {
        val failedFeatures = features.filter { it.status == FeatureStatus.FAILED }.map { it.featureName }
        val incompleteGates = missingOrFailedGates(latestGates)

        // Audit safeguard: ensure no feature snuck into VERIFIED_ON_DEVICE without valid hardware evidence.
        val invalidHardwareClaims = features.filter {
            it.status == FeatureStatus.VERIFIED_ON_DEVICE &&
                (it.hardwareEvidence == null || !it.hardwareEvidence.isValidPhysicalHardwareProof())
        }.map { it.featureName }

        val allFailed = (failedFeatures + invalidHardwareClaims).distinct()

        val verdict = when {
            allFailed.isNotEmpty() -> BuildStabilityVerdict.BLOCKED_REGRESSION_MUST_FIX_FIRST
            incompleteGates.isNotEmpty() -> BuildStabilityVerdict.BLOCKED_INCOMPLETE_GATES
            else -> BuildStabilityVerdict.STABLE_READY_FOR_NEXT_PHASE
        }

        val blockingReason = when (verdict) {
            BuildStabilityVerdict.BLOCKED_REGRESSION_MUST_FIX_FIRST ->
                "Regression or invalid hardware verification detected in: ${allFailed.joinToString()}. Fix regressions before continuing."
            BuildStabilityVerdict.BLOCKED_INCOMPLETE_GATES ->
                "Complete all 10 post-feature gates before proceeding: ${incompleteGates.joinToString { "#${it.stepNumber} ${it.title}" }}"
            BuildStabilityVerdict.STABLE_READY_FOR_NEXT_PHASE -> null
        }

        return ContinuousTestingSummary(
            verdict = verdict,
            totalFeatures = features.size,
            failedFeatures = allFailed,
            missingOrFailedGates = incompleteGates,
            verifiedOnDeviceCount = features.count { it.status == FeatureStatus.VERIFIED_ON_DEVICE },
            testedCount = features.count {
                it.status == FeatureStatus.TESTED || it.status == FeatureStatus.VERIFIED_ON_DEVICE
            },
            blockingReason = blockingReason,
        )
    }

    fun generateFeatureStatusMarkdown(
        features: List<FeatureStatusRecord>,
        latestGates: List<GateExecutionRecord>,
    ): String {
        val summary = evaluateBuildStability(features, latestGates)
        val sb = StringBuilder()
        sb.appendLine("# TGK STUDIO — Feature Status & Continuous Testing Report")
        sb.appendLine()
        sb.appendLine("- **Build Stability Verdict**: `${summary.verdict.name}`")
        sb.appendLine("- **Features Tested**: `${summary.testedCount} / ${summary.totalFeatures}`")
        sb.appendLine("- **Verified On Physical Android Device**: `${summary.verifiedOnDeviceCount} / ${summary.totalFeatures}`")
        sb.appendLine()
        sb.appendLine("| Feature | Modules | Status | Hardware Proof |")
        sb.appendLine("| --- | --- | --- | --- |")
        for (f in features) {
            val hw = f.hardwareEvidence?.takeIf { it.isValidPhysicalHardwareProof() }
                ?.let { "${it.deviceModel} (API ${it.androidApiLevel})" }
                ?: "Pending physical Android device run"
            sb.appendLine("| ${f.featureName} | `${f.androidModules.joinToString(", ")}` | **${f.status.displayLabel}** | $hw |")
        }
        return sb.toString()
    }
}
