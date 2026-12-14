package com.tgk.studio.domain.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AudioRoutingSafetyTest {

    @Test
    fun `internal audio silence monitor detects sustained restricted silence and clears on real game audio`() {
        val monitor = InternalAudioSilenceMonitor(silenceThresholdDbfs = -88f, minSustainedSilenceMs = 4_000L)

        assertThat(monitor.observeFrame(-96f, 1_000L)).isEqualTo(InternalAudioCaptureStatus.HEALTHY)
        assertThat(monitor.observeFrame(-96f, 3_500L)).isEqualTo(InternalAudioCaptureStatus.HEALTHY)
        // Sustained silence >= 4s -> flag AudioPlaybackCapture restriction notice
        assertThat(monitor.observeFrame(-96f, 5_100L)).isEqualTo(InternalAudioCaptureStatus.SILENT_OR_RESTRICTED_BY_APP)

        // Real game audio restores healthy state immediately
        assertThat(monitor.observeFrame(-22f, 5_500L)).isEqualTo(InternalAudioCaptureStatus.HEALTHY)
    }

    @Test
    fun `bluetooth HFP SCO mode emits clear low quality degradation warning and wired recommendation`() {
        val (level, notice) = BluetoothRoutingSafetyAdvisor.evaluate(
            routingMode = AudioRoutingMode.BLUETOOTH_SCO_VOICE,
            bluetoothScoConnected = true,
            bluetoothA2dpConnected = false,
        )
        assertThat(level).isEqualTo(BluetoothVoiceDegradationLevel.HFP_SCO_LOW_QUALITY_WARNING)
        assertThat(notice).contains("8-16 kHz")
        assertThat(notice).contains("USB-C")
    }
}
