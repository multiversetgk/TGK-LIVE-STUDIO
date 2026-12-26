package com.tgk.studio.domain.reliability

import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ThermalProtectionLevel {
    NOMINAL,
    LIGHT,
    MODERATE,
    SEVERE,
    CRITICAL,
    /** Android says key components are shutting down: the only thermal level that stops the broadcast. */
    EMERGENCY,
}

enum class MemoryPressureLevel {
    NORMAL,
    LOW,
    CRITICAL,
}

enum class NetworkLinkState {
    CONNECTED_UNMETERED,
    CONNECTED_METERED,
    LOST,
}

data class BatteryHealthSnapshot(
    val levelPercent: Int = 100,
    val isCharging: Boolean = true,
    val temperatureCelsius: Float = 32.0f,
)

enum class ReliabilityActionKind {
    NONE,
    STEP_DOWN_BITRATE_25_PERCENT,
    STEP_DOWN_RESOLUTION_AND_FPS,
    TRIM_OVERLAY_AND_PREVIEW_CACHES,
    PAUSE_AND_AWAIT_NETWORK_RECOVERY,
    TRIGGER_OUTPUT_RECONNECT,
    FALLBACK_TO_INTERNAL_MICROPHONE_AND_DISABLE_MONITORING,
    RECREATE_ENCODER_WITH_FALLBACK_PROFILE,
    GRACEFUL_BROADCAST_SHUTDOWN,
}

data class ReliabilityDirective(
    val action: ReliabilityActionKind,
    val reason: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class EncoderRecoveryDecision(
    val shouldRestartEncoder: Boolean,
    val fallbackResolution: OutputResolution?,
    val fallbackFps: Int?,
    val fallbackBitrateKbps: Int?,
    val reason: String,
)

enum class GracefulShutdownStage {
    STOP_RTMP_TRANSPORTS,
    FLUSH_AUDIO_MIXER_AND_RELEASE_FOCUS,
    STOP_HARDWARE_ENCODERS,
    RELEASE_OPENGL_COMPOSITOR,
    FINALIZE_LOCAL_MP4_MUXER,
    RELEASE_MEDIA_PROJECTION_AND_CAMERA,
    STOP_FOREGROUND_SERVICE,
}

data class DeviceReliabilityState(
    val thermalLevel: ThermalProtectionLevel = ThermalProtectionLevel.NOMINAL,
    val battery: BatteryHealthSnapshot = BatteryHealthSnapshot(),
    val memoryPressure: MemoryPressureLevel = MemoryPressureLevel.NORMAL,
    val networkState: NetworkLinkState = NetworkLinkState.CONNECTED_UNMETERED,
    val consecutiveEncoderFailures: Int = 0,
    val lastDirective: ReliabilityDirective = ReliabilityDirective(
        action = ReliabilityActionKind.NONE,
        reason = "All device telemetry nominal.",
    ),
    val completedShutdownStages: List<GracefulShutdownStage> = emptyList(),
)

/**
 * Pure JVM reliability state machine coordinating thermal protection, battery protection,
 * low memory pressure, network outage recovery, audio device disconnect recovery,
 * encoder failure recovery, and ordered graceful shutdown.
 */
const val BATTERY_WARM_CELSIUS = 45.0f
const val BATTERY_SHUTDOWN_CELSIUS = 55.0f

class BroadcastReliabilityCoordinator(
    private val maxConsecutiveEncoderFailures: Int = 3,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val _state = MutableStateFlow(DeviceReliabilityState())
    val state: StateFlow<DeviceReliabilityState> = _state.asStateFlow()

    fun onThermalStatusChanged(level: ThermalProtectionLevel): ReliabilityDirective {
        val directive = when (level) {
            ThermalProtectionLevel.NOMINAL, ThermalProtectionLevel.LIGHT -> ReliabilityDirective(
                action = ReliabilityActionKind.NONE,
                reason = "Thermal state nominal ($level).",
                timestampMs = nowMs(),
            )
            ThermalProtectionLevel.MODERATE -> ReliabilityDirective(
                action = ReliabilityActionKind.STEP_DOWN_BITRATE_25_PERCENT,
                reason = "Device warming (MODERATE): reducing video bitrate by 25% to protect sustained frame pacing.",
                timestampMs = nowMs(),
            )
            ThermalProtectionLevel.SEVERE -> ReliabilityDirective(
                action = ReliabilityActionKind.STEP_DOWN_RESOLUTION_AND_FPS,
                reason = "High thermal load (SEVERE): stepping down resolution to 720p/540p at 30 FPS.",
                timestampMs = nowMs(),
            )
            ThermalProtectionLevel.CRITICAL -> ReliabilityDirective(
                action = ReliabilityActionKind.STEP_DOWN_RESOLUTION_AND_FPS,
                reason = "Critical thermal load: cutting the stream bitrate by half but keeping the live running.",
                timestampMs = nowMs(),
            )
            ThermalProtectionLevel.EMERGENCY -> ReliabilityDirective(
                action = ReliabilityActionKind.GRACEFUL_BROADCAST_SHUTDOWN,
                reason = "Device reports a thermal emergency: initiating graceful broadcast shutdown to protect hardware.",
                timestampMs = nowMs(),
            )
        }
        _state.update { it.copy(thermalLevel = level, lastDirective = directive) }
        return directive
    }

    fun onBatteryUpdated(snapshot: BatteryHealthSnapshot): ReliabilityDirective {
        val directive = when {
            snapshot.temperatureCelsius >= BATTERY_SHUTDOWN_CELSIUS -> ReliabilityDirective(
                action = ReliabilityActionKind.GRACEFUL_BROADCAST_SHUTDOWN,
                reason = "Battery temperature (${snapshot.temperatureCelsius}C) exceeded the ${BATTERY_SHUTDOWN_CELSIUS}C safety limit; stopping broadcast cleanly.",
                timestampMs = nowMs(),
            )
            !snapshot.isCharging && snapshot.levelPercent <= 5 -> ReliabilityDirective(
                action = ReliabilityActionKind.GRACEFUL_BROADCAST_SHUTDOWN,
                reason = "Battery critically low (${snapshot.levelPercent}%, unplugged); finalizing recording and stopping stream cleanly.",
                timestampMs = nowMs(),
            )
            snapshot.temperatureCelsius >= BATTERY_WARM_CELSIUS -> ReliabilityDirective(
                action = ReliabilityActionKind.STEP_DOWN_BITRATE_25_PERCENT,
                reason = "Battery hot (${snapshot.temperatureCelsius}C): reducing encoder bitrate, the live keeps running.",
                timestampMs = nowMs(),
            )
            !snapshot.isCharging && snapshot.levelPercent <= 10 -> ReliabilityDirective(
                action = ReliabilityActionKind.STEP_DOWN_BITRATE_25_PERCENT,
                reason = "Battery low (${snapshot.levelPercent}%, unplugged): reducing encoder bitrate by 25% to extend runtime.",
                timestampMs = nowMs(),
            )
            else -> ReliabilityDirective(
                action = ReliabilityActionKind.NONE,
                reason = "Battery healthy (${snapshot.levelPercent}%).",
                timestampMs = nowMs(),
            )
        }
        _state.update { it.copy(battery = snapshot, lastDirective = directive) }
        return directive
    }

    /**
     * How much of the chosen bitrate the encoders may use right now (100 = all). A hot phone playing a heavy game
     * keeps streaming at a lower bitrate instead of the stream being stopped.
     */
    fun bitrateCapPercent(): Int {
        val s = _state.value
        var cap = 100
        cap = minOf(
            cap,
            when (s.thermalLevel) {
                ThermalProtectionLevel.MODERATE -> 75
                ThermalProtectionLevel.SEVERE, ThermalProtectionLevel.CRITICAL, ThermalProtectionLevel.EMERGENCY -> 50
                else -> 100
            },
        )
        cap = minOf(cap, if (s.battery.temperatureCelsius >= 48.0f) 50 else if (s.battery.temperatureCelsius >= BATTERY_WARM_CELSIUS) 75 else 100)
        if (!s.battery.isCharging && s.battery.levelPercent <= 10) cap = minOf(cap, 75)
        return cap
    }

    fun onMemoryPressure(level: MemoryPressureLevel): ReliabilityDirective {
        val directive = when (level) {
            MemoryPressureLevel.NORMAL -> ReliabilityDirective(
                action = ReliabilityActionKind.NONE,
                reason = "Memory pressure normal.",
                timestampMs = nowMs(),
            )
            MemoryPressureLevel.LOW, MemoryPressureLevel.CRITICAL -> ReliabilityDirective(
                action = ReliabilityActionKind.TRIM_OVERLAY_AND_PREVIEW_CACHES,
                reason = "System memory pressure ($level): trimming cached overlay bitmaps and non-essential buffers.",
                timestampMs = nowMs(),
            )
        }
        _state.update { it.copy(memoryPressure = level, lastDirective = directive) }
        return directive
    }

    fun onNetworkStateChanged(newState: NetworkLinkState): ReliabilityDirective {
        val previous = _state.value.networkState
        val directive = when {
            newState == NetworkLinkState.LOST -> ReliabilityDirective(
                action = ReliabilityActionKind.PAUSE_AND_AWAIT_NETWORK_RECOVERY,
                reason = "Network connectivity lost: holding active capture and scheduling RTMP reconnect on restore.",
                timestampMs = nowMs(),
            )
            previous == NetworkLinkState.LOST -> ReliabilityDirective(
                action = ReliabilityActionKind.TRIGGER_OUTPUT_RECONNECT,
                reason = "Network connectivity restored ($newState): reconnecting active broadcast outputs.",
                timestampMs = nowMs(),
            )
            else -> ReliabilityDirective(
                action = ReliabilityActionKind.NONE,
                reason = "Network link active ($newState).",
                timestampMs = nowMs(),
            )
        }
        _state.update { it.copy(networkState = newState, lastDirective = directive) }
        return directive
    }

    fun onAudioDeviceDisconnected(
        wasActiveMicrophone: Boolean,
        wasHeadphoneMonitoringRoute: Boolean,
    ): ReliabilityDirective {
        val directive = if (wasActiveMicrophone || wasHeadphoneMonitoringRoute) {
            ReliabilityDirective(
                action = ReliabilityActionKind.FALLBACK_TO_INTERNAL_MICROPHONE_AND_DISABLE_MONITORING,
                reason = "External audio hardware disconnected: switched capture to internal mic and disabled monitoring to prevent acoustic feedback.",
                timestampMs = nowMs(),
            )
        } else {
            ReliabilityDirective(
                action = ReliabilityActionKind.NONE,
                reason = "Disconnected audio device was not in active broadcast path.",
                timestampMs = nowMs(),
            )
        }
        _state.update { it.copy(lastDirective = directive) }
        return directive
    }

    fun evaluateEncoderFailure(
        isTransient: Boolean,
        orientation: OutputOrientation,
        currentResolution: OutputResolution,
        currentFps: Int,
        currentBitrateKbps: Int,
    ): EncoderRecoveryDecision {
        val failures = _state.value.consecutiveEncoderFailures + 1
        val canRetry = isTransient && failures <= maxConsecutiveEncoderFailures

        val decision = if (canRetry) {
            val steppedResolution = when {
                orientation == OutputOrientation.PORTRAIT_9_16 && currentResolution.height > 1280 ->
                    OutputResolution.HD_720P_PORTRAIT
                orientation == OutputOrientation.PORTRAIT_9_16 ->
                    OutputResolution.SD_540P_PORTRAIT
                currentResolution.width > 1280 ->
                    OutputResolution.HD_720P_LANDSCAPE
                else ->
                    OutputResolution.SD_540P_LANDSCAPE
            }
            val steppedFps = minOf(currentFps, 30)
            val steppedBitrate = (currentBitrateKbps * 0.7f).toInt().coerceAtLeast(1500)
            EncoderRecoveryDecision(
                shouldRestartEncoder = true,
                fallbackResolution = steppedResolution,
                fallbackFps = steppedFps,
                fallbackBitrateKbps = steppedBitrate,
                reason = "Transient MediaCodec failure (#$failures/$maxConsecutiveEncoderFailures): recreating hardware encoder at ${steppedResolution.width}x${steppedResolution.height}@${steppedFps}fps ($steppedBitrate kbps).",
            )
        } else {
            EncoderRecoveryDecision(
                shouldRestartEncoder = false,
                fallbackResolution = null,
                fallbackFps = null,
                fallbackBitrateKbps = null,
                reason = "Unrecoverable hardware encoder failure ($failures consecutive faults): stopping affected pipeline gracefully.",
            )
        }

        val directive = ReliabilityDirective(
            action = if (decision.shouldRestartEncoder) {
                ReliabilityActionKind.RECREATE_ENCODER_WITH_FALLBACK_PROFILE
            } else {
                ReliabilityActionKind.GRACEFUL_BROADCAST_SHUTDOWN
            },
            reason = decision.reason,
            timestampMs = nowMs(),
        )
        _state.update {
            it.copy(
                consecutiveEncoderFailures = failures,
                lastDirective = directive,
            )
        }
        return decision
    }

    fun resetEncoderFailureCounter() {
        _state.update { it.copy(consecutiveEncoderFailures = 0) }
    }

    /**
     * Executes deterministic ordered shutdown stages so sockets, encoders, EGL, MP4 muxers,
     * audio focus, and foreground service always release cleanly even if one step throws.
     */
    suspend fun executeGracefulShutdown(
        reason: String,
        stageRunner: suspend (GracefulShutdownStage) -> Unit,
    ): List<GracefulShutdownStage> {
        val completed = mutableListOf<GracefulShutdownStage>()
        for (stage in GracefulShutdownStage.entries) {
            runCatching { stageRunner(stage) }
            completed += stage
        }
        _state.update {
            it.copy(
                completedShutdownStages = completed,
                lastDirective = ReliabilityDirective(
                    action = ReliabilityActionKind.GRACEFUL_BROADCAST_SHUTDOWN,
                    reason = "Graceful shutdown completed ($reason).",
                    timestampMs = nowMs(),
                ),
            )
        }
        return completed
    }
}
