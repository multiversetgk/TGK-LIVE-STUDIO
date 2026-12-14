package com.tgk.studio.domain.multioutput

/**
 * Smooth Adaptive Bitrate (ABR) controller with EMA signal smoothing, hysteresis bands,
 * and minimum hold durations to prevent rapid bitrate oscillation (Spec v2.0 §24.1).
 */
data class AdaptiveBitrateConfig(
    val minBitrateBps: Int = 1_200_000,
    val maxBitrateBps: Int = 9_000_000,
    val smoothingAlpha: Double = 0.30,
    val downThresholdDropPct: Double = 4.0,
    val upRecoveryDropPct: Double = 0.8,
    val upUplinkHeadroomFactor: Double = 1.25,
    val downStepFactor: Double = 0.80,
    val upStepFactor: Double = 1.12,
    val minStepDownHoldMs: Long = 8_000L,
    val minStepUpHoldMs: Long = 15_000L,
)

enum class AbrDecisionDirection {
    HOLD,
    STEP_DOWN,
    STEP_UP,
}

data class AbrEvaluationDecision(
    val direction: AbrDecisionDirection,
    val targetBitrateBps: Int,
    val smoothedDropRatePct: Double,
    val smoothedUploadBps: Long,
    val reason: String,
)

class AdaptiveBitrateController(
    private val config: AdaptiveBitrateConfig = AdaptiveBitrateConfig(),
    initialBitrateBps: Int = 4_500_000,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {
    private var currentBitrateBps: Int = initialBitrateBps.coerceIn(config.minBitrateBps, config.maxBitrateBps)
    private var smoothedDropRatePct: Double = 0.0
    private var smoothedUploadBps: Double = 0.0
    private var lastAdjustmentAtMs: Long = 0L
    private var initialized: Boolean = false

    fun currentTargetBitrateBps(): Int = currentBitrateBps

    fun evaluateSample(
        observedDropRatePct: Double,
        estimatedUploadBps: Long,
        thermalHeadroomPercent: Int = 100,
    ): AbrEvaluationDecision {
        val now = clockEpochMs()
        val safeDrop = observedDropRatePct.coerceAtLeast(0.0)
        val safeUpload = estimatedUploadBps.coerceAtLeast(0L).toDouble()

        if (!initialized) {
            smoothedDropRatePct = safeDrop
            smoothedUploadBps = safeUpload
            initialized = true
        } else {
            val a = config.smoothingAlpha
            smoothedDropRatePct = a * safeDrop + (1.0 - a) * smoothedDropRatePct
            smoothedUploadBps = if (safeUpload > 0.0) {
                a * safeUpload + (1.0 - a) * smoothedUploadBps
            } else {
                smoothedUploadBps
            }
        }

        val elapsedSinceAdjust = if (lastAdjustmentAtMs == 0L) Long.MAX_VALUE else (now - lastAdjustmentAtMs)
        val bandwidthDeficit = smoothedUploadBps > 0.0 && currentBitrateBps > smoothedUploadBps * 0.90
        val thermalPressure = thermalHeadroomPercent < 40

        if (smoothedDropRatePct >= config.downThresholdDropPct || bandwidthDeficit || thermalPressure) {
            if (elapsedSinceAdjust >= config.minStepDownHoldMs && currentBitrateBps > config.minBitrateBps) {
                val ceilingByNet = if (smoothedUploadBps > 0.0) (smoothedUploadBps * 0.80).toInt() else currentBitrateBps
                val next = minOf((currentBitrateBps * config.downStepFactor).toInt(), ceilingByNet)
                    .coerceIn(config.minBitrateBps, config.maxBitrateBps)
                if (next < currentBitrateBps) {
                    currentBitrateBps = next
                    lastAdjustmentAtMs = now
                    return AbrEvaluationDecision(
                        direction = AbrDecisionDirection.STEP_DOWN,
                        targetBitrateBps = currentBitrateBps,
                        smoothedDropRatePct = smoothedDropRatePct,
                        smoothedUploadBps = smoothedUploadBps.toLong(),
                        reason = "Smooth ABR reduced bitrate to ${currentBitrateBps / 1000} kbps (drop=${"%.1f".format(smoothedDropRatePct)}%).",
                    )
                }
            }
            return AbrEvaluationDecision(
                direction = AbrDecisionDirection.HOLD,
                targetBitrateBps = currentBitrateBps,
                smoothedDropRatePct = smoothedDropRatePct,
                smoothedUploadBps = smoothedUploadBps.toLong(),
                reason = "Holding bitrate during down-hysteresis window.",
            )
        }

        val hasBandwidthHeadroom = smoothedUploadBps <= 0.0 ||
            smoothedUploadBps >= currentBitrateBps * config.upUplinkHeadroomFactor
        if (
            smoothedDropRatePct <= config.upRecoveryDropPct &&
            hasBandwidthHeadroom &&
            thermalHeadroomPercent >= 70 &&
            elapsedSinceAdjust >= config.minStepUpHoldMs &&
            currentBitrateBps < config.maxBitrateBps
        ) {
            val next = (currentBitrateBps * config.upStepFactor).toInt()
                .coerceIn(config.minBitrateBps, config.maxBitrateBps)
            if (next > currentBitrateBps) {
                currentBitrateBps = next
                lastAdjustmentAtMs = now
                return AbrEvaluationDecision(
                    direction = AbrDecisionDirection.STEP_UP,
                    targetBitrateBps = currentBitrateBps,
                    smoothedDropRatePct = smoothedDropRatePct,
                    smoothedUploadBps = smoothedUploadBps.toLong(),
                    reason = "Smooth ABR stepped up bitrate to ${currentBitrateBps / 1000} kbps.",
                )
            }
        }

        return AbrEvaluationDecision(
            direction = AbrDecisionDirection.HOLD,
            targetBitrateBps = currentBitrateBps,
            smoothedDropRatePct = smoothedDropRatePct,
            smoothedUploadBps = smoothedUploadBps.toLong(),
            reason = "Within ABR hysteresis comfort band.",
        )
    }

    fun reset(bitrateBps: Int) {
        currentBitrateBps = bitrateBps.coerceIn(config.minBitrateBps, config.maxBitrateBps)
        lastAdjustmentAtMs = 0L
        initialized = false
    }
}

/**
 * Runtime concurrent MediaCodec initialization test report (Spec v2.0 §24.1).
 * MediaCodecInfo.maxSupportedInstances is not always truthful on OEM chipsets; TGK tests real
 * concurrent initialization before permitting Dual-Orientation or Live+Recording.
 */
data class ConcurrentEncoderPreflightReport(
    val declaredMaxInstances: Int,
    val verifiedConcurrentEncoders: Int,
    val supportsDualOrientation: Boolean,
    val supportsLivePlusRecording: Boolean,
    val note: String,
)

interface ConcurrentEncoderPreflightProbe {
    suspend fun testConcurrentHardwareEncoders(requestedParallelEncoders: Int = 2): ConcurrentEncoderPreflightReport
}
