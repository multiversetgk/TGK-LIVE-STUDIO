package com.tgk.studio.domain.audio

/**
 * Audio routing safety policies for Spec v2.0 §24.3:
 * 1. Sustained digital-silence detection during AudioPlaybackCapture so restricted games
 *    (`android:allowAudioPlaybackCapture="false"`) trigger a clear explanation rather than
 *    failing silently.
 * 2. Live Bluetooth HFP/SCO degradation detection & wired/USB-C recommendation.
 */
enum class InternalAudioCaptureStatus {
    HEALTHY,
    SILENT_OR_RESTRICTED_BY_APP,
    UNAVAILABLE_OS_VERSION,
}

enum class BluetoothVoiceDegradationLevel {
    NONE,
    HFP_SCO_LOW_QUALITY_WARNING,
}

data class AudioSafetyDiagnostics(
    val internalAudioStatus: InternalAudioCaptureStatus = InternalAudioCaptureStatus.HEALTHY,
    val internalAudioNotice: String? = null,
    val bluetoothDegradation: BluetoothVoiceDegradationLevel = BluetoothVoiceDegradationLevel.NONE,
    val bluetoothNotice: String? = null,
)

class InternalAudioSilenceMonitor(
    private val silenceThresholdDbfs: Float = -88f,
    private val minSustainedSilenceMs: Long = 4_000L,
) {
    private var silenceStartMs: Long? = null

    fun observeFrame(rmsDbfs: Float, nowEpochMs: Long): InternalAudioCaptureStatus {
        if (rmsDbfs > silenceThresholdDbfs) {
            silenceStartMs = null
            return InternalAudioCaptureStatus.HEALTHY
        }
        val start = silenceStartMs
        if (start == null) {
            silenceStartMs = nowEpochMs
            return InternalAudioCaptureStatus.HEALTHY
        }
        return if (nowEpochMs - start >= minSustainedSilenceMs) {
            InternalAudioCaptureStatus.SILENT_OR_RESTRICTED_BY_APP
        } else {
            InternalAudioCaptureStatus.HEALTHY
        }
    }

    fun reset() {
        silenceStartMs = null
    }

    companion object {
        const val RESTRICTED_GAME_AUDIO_MESSAGE =
            "No internal game sound detected. Some Android games/apps restrict AudioPlaybackCapture (`allowAudioPlaybackCapture=false`). Use your mic or wired audio loopback if needed."
    }
}

object BluetoothRoutingSafetyAdvisor {
    fun evaluate(
        routingMode: AudioRoutingMode,
        bluetoothScoConnected: Boolean,
        bluetoothA2dpConnected: Boolean,
    ): Pair<BluetoothVoiceDegradationLevel, String?> {
        return when {
            routingMode == AudioRoutingMode.BLUETOOTH_SCO_VOICE || bluetoothScoConnected ->
                BluetoothVoiceDegradationLevel.HFP_SCO_LOW_QUALITY_WARNING to
                    "Bluetooth HFP/SCO active: mic audio drops to 8-16 kHz mono and stereo A2DP game audio may pause. Connect wired 3.5mm or USB-C audio for full 48 kHz studio quality."
            bluetoothA2dpConnected && routingMode == AudioRoutingMode.GAME_AND_MIC_MIX ->
                BluetoothVoiceDegradationLevel.NONE to
                    "Bluetooth A2DP active — switch mic to built-in/wired to avoid triggering low-quality SCO mode."
            else ->
                BluetoothVoiceDegradationLevel.NONE to null
        }
    }
}
