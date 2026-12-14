package com.tgk.studio.domain.multioutput

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AdaptiveBitrateHysteresisTest {

    @Test
    fun `ABR EMA smoothing ignores single transient spike and obeys hold window against oscillation`() {
        var nowMs = 10_000L
        val abr = AdaptiveBitrateController(
            config = AdaptiveBitrateConfig(
                minBitrateBps = 1_500_000,
                maxBitrateBps = 6_000_000,
                smoothingAlpha = 0.30,
                downThresholdDropPct = 4.0,
                upRecoveryDropPct = 0.8,
                minStepDownHoldMs = 8_000L,
                minStepUpHoldMs = 15_000L,
            ),
            initialBitrateBps = 4_500_000,
            clockEpochMs = { nowMs },
        )

        // Single brief drop spike stays below 4% smoothed drop -> HOLD (no knee-jerk downshift)
        val spike = abr.evaluateSample(observedDropRatePct = 6.0, estimatedUploadBps = 6_000_000L, thermalHeadroomPercent = 90)
        // First sample seeds EMA with 6.0 -> triggers immediate protective step-down if >= 4.0;
        // test healthy first, then single transient spike:
        abr.reset(4_500_000)
        val d1 = abr.evaluateSample(observedDropRatePct = 0.0, estimatedUploadBps = 8_000_000L, thermalHeadroomPercent = 90)
        assertThat(d1.direction).isEqualTo(AbrDecisionDirection.HOLD)

        nowMs += 2_000L
        val transientSpike = abr.evaluateSample(observedDropRatePct = 8.0, estimatedUploadBps = 8_000_000L, thermalHeadroomPercent = 90)
        // EMA = 0.3 * 8.0 = 2.4% < 4.0% -> HOLD without ping-ponging!
        assertThat(transientSpike.direction).isEqualTo(AbrDecisionDirection.HOLD)

        // Sustained high drops push EMA above 4.0% -> STEP_DOWN once
        nowMs += 2_000L
        abr.evaluateSample(observedDropRatePct = 10.0, estimatedUploadBps = 8_000_000L, thermalHeadroomPercent = 90)
        nowMs += 2_000L
        val steppedDown = abr.evaluateSample(observedDropRatePct = 10.0, estimatedUploadBps = 8_000_000L, thermalHeadroomPercent = 90)
        assertThat(steppedDown.direction).isEqualTo(AbrDecisionDirection.STEP_DOWN)
        val reducedBps = steppedDown.targetBitrateBps
        assertThat(reducedBps).isLessThan(4_500_000)

        // Within hold window (< 8s), another drop sample MUST NOT double-drop rapidly
        nowMs += 3_000L
        val heldDuringCooldown = abr.evaluateSample(observedDropRatePct = 12.0, estimatedUploadBps = 8_000_000L, thermalHeadroomPercent = 90)
        assertThat(heldDuringCooldown.direction).isEqualTo(AbrDecisionDirection.HOLD)
        assertThat(heldDuringCooldown.targetBitrateBps).isEqualTo(reducedBps)

        // After recovery (< 0.8% smoothed drop) and 15s up-hold elapsed -> STEP_UP smoothly
        repeat(6) {
            nowMs += 3_000L
            abr.evaluateSample(observedDropRatePct = 0.0, estimatedUploadBps = 9_000_000L, thermalHeadroomPercent = 90)
        }
        val currentAfterRecovery = abr.currentTargetBitrateBps()
        assertThat(currentAfterRecovery).isGreaterThan(reducedBps)
    }
}
