package com.tgk.studio.domain.reliability

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ReliabilityAndRecoveryTest {

    @Test
    fun `thermal protection escalates from bitrate step-down to resolution reduction and critical shutdown`() {
        val coordinator = BroadcastReliabilityCoordinator()

        val moderate = coordinator.onThermalStatusChanged(ThermalProtectionLevel.MODERATE)
        assertThat(moderate.action).isEqualTo(ReliabilityActionKind.STEP_DOWN_BITRATE_25_PERCENT)

        val severe = coordinator.onThermalStatusChanged(ThermalProtectionLevel.SEVERE)
        assertThat(severe.action).isEqualTo(ReliabilityActionKind.STEP_DOWN_RESOLUTION_AND_FPS)

        // CRITICAL keeps the live running at a lower bitrate; only an emergency stops it.
        val critical = coordinator.onThermalStatusChanged(ThermalProtectionLevel.CRITICAL)
        assertThat(critical.action).isEqualTo(ReliabilityActionKind.STEP_DOWN_RESOLUTION_AND_FPS)
        assertThat(coordinator.bitrateCapPercent()).isEqualTo(50)

        val emergency = coordinator.onThermalStatusChanged(ThermalProtectionLevel.EMERGENCY)
        assertThat(emergency.action).isEqualTo(ReliabilityActionKind.GRACEFUL_BROADCAST_SHUTDOWN)

        coordinator.onThermalStatusChanged(ThermalProtectionLevel.NOMINAL)
        assertThat(coordinator.bitrateCapPercent()).isEqualTo(100)
    }

    @Test
    fun `battery monitor warns at 10 percent unplugged and triggers graceful shutdown at 5 percent or 55C and only lowers bitrate from 45C`() {
        val coordinator = BroadcastReliabilityCoordinator()

        val low = coordinator.onBatteryUpdated(
            BatteryHealthSnapshot(levelPercent = 9, isCharging = false, temperatureCelsius = 36f),
        )
        assertThat(low.action).isEqualTo(ReliabilityActionKind.STEP_DOWN_BITRATE_25_PERCENT)

        val criticalBattery = coordinator.onBatteryUpdated(
            BatteryHealthSnapshot(levelPercent = 4, isCharging = false, temperatureCelsius = 36f),
        )
        assertThat(criticalBattery.action).isEqualTo(ReliabilityActionKind.GRACEFUL_BROADCAST_SHUTDOWN)

        val overheatingBattery = coordinator.onBatteryUpdated(
            BatteryHealthSnapshot(levelPercent = 80, isCharging = true, temperatureCelsius = 48.5f),
        )
        assertThat(overheatingBattery.action).isEqualTo(ReliabilityActionKind.STEP_DOWN_BITRATE_25_PERCENT)
        assertThat(coordinator.bitrateCapPercent()).isEqualTo(50)

        val dangerousBattery = coordinator.onBatteryUpdated(
            BatteryHealthSnapshot(levelPercent = 80, isCharging = true, temperatureCelsius = 56f),
        )
        assertThat(dangerousBattery.action).isEqualTo(ReliabilityActionKind.GRACEFUL_BROADCAST_SHUTDOWN)
    }

    @Test
    fun `low memory, network outage recovery, and audio disconnect recovery emit exact actions`() {
        val coordinator = BroadcastReliabilityCoordinator()

        val mem = coordinator.onMemoryPressure(MemoryPressureLevel.CRITICAL)
        assertThat(mem.action).isEqualTo(ReliabilityActionKind.TRIM_OVERLAY_AND_PREVIEW_CACHES)

        val lost = coordinator.onNetworkStateChanged(NetworkLinkState.LOST)
        assertThat(lost.action).isEqualTo(ReliabilityActionKind.PAUSE_AND_AWAIT_NETWORK_RECOVERY)

        val restored = coordinator.onNetworkStateChanged(NetworkLinkState.CONNECTED_UNMETERED)
        assertThat(restored.action).isEqualTo(ReliabilityActionKind.TRIGGER_OUTPUT_RECONNECT)

        val audioDrop = coordinator.onAudioDeviceDisconnected(
            wasActiveMicrophone = true,
            wasHeadphoneMonitoringRoute = true,
        )
        assertThat(audioDrop.action)
            .isEqualTo(ReliabilityActionKind.FALLBACK_TO_INTERNAL_MICROPHONE_AND_DISABLE_MONITORING)
    }

    @Test
    fun `encoder failure recovery steps down transient faults and halts cleanly after max consecutive faults`() {
        val coordinator = BroadcastReliabilityCoordinator(maxConsecutiveEncoderFailures = 2)

        val first = coordinator.evaluateEncoderFailure(
            isTransient = true,
            orientation = OutputOrientation.LANDSCAPE_16_9,
            currentResolution = OutputResolution.FHD_1080P_LANDSCAPE,
            currentFps = 60,
            currentBitrateKbps = 6000,
        )
        assertThat(first.shouldRestartEncoder).isTrue()
        assertThat(first.fallbackResolution).isEqualTo(OutputResolution.HD_720P_LANDSCAPE)
        assertThat(first.fallbackFps).isEqualTo(30)

        val second = coordinator.evaluateEncoderFailure(
            isTransient = true,
            orientation = OutputOrientation.LANDSCAPE_16_9,
            currentResolution = OutputResolution.HD_720P_LANDSCAPE,
            currentFps = 30,
            currentBitrateKbps = 4200,
        )
        assertThat(second.shouldRestartEncoder).isTrue()
        assertThat(second.fallbackResolution).isEqualTo(OutputResolution.SD_540P_LANDSCAPE)

        val exhausted = coordinator.evaluateEncoderFailure(
            isTransient = true,
            orientation = OutputOrientation.LANDSCAPE_16_9,
            currentResolution = OutputResolution.SD_540P_LANDSCAPE,
            currentFps = 30,
            currentBitrateKbps = 2900,
        )
        assertThat(exhausted.shouldRestartEncoder).isFalse()
    }

    @Test
    fun `executeGracefulShutdown runs all stages in deterministic order even if one stage fails`() = runTest {
        val coordinator = BroadcastReliabilityCoordinator()
        val executed = mutableListOf<GracefulShutdownStage>()

        val completed = coordinator.executeGracefulShutdown("thermal_critical") { stage ->
            executed += stage
            if (stage == GracefulShutdownStage.STOP_HARDWARE_ENCODERS) {
                error("Simulated MediaCodec release failure")
            }
        }

        assertThat(completed).containsExactlyElementsIn(GracefulShutdownStage.entries).inOrder()
        assertThat(executed).containsExactlyElementsIn(GracefulShutdownStage.entries).inOrder()
    }
}
