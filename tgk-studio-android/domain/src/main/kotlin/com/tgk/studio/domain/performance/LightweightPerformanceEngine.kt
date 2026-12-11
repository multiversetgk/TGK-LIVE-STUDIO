package com.tgk.studio.domain.performance

import com.tgk.studio.domain.multioutput.OutputDestinationConfig
import com.tgk.studio.domain.multioutput.OutputOrientation
import com.tgk.studio.domain.multioutput.OutputResolution
import com.tgk.studio.domain.studio.BroadcastEncoderChoice
import java.util.ArrayDeque

enum class DeviceHardwareTier(val displayName: String) {
    ENTRY("Entry-Level Android"),
    MID_RANGE("Mid-Range Android"),
    FLAGSHIP("Flagship Android"),
}

enum class ThermalSeverity(val displayName: String) {
    NOMINAL("Nominal"),
    MODERATE("Warm"),
    SEVERE("High Heat"),
    CRITICAL("Critical Overload"),
}

data class DeviceHardwareProfile(
    val totalRamMb: Int,
    val cpuCores: Int,
    val maxHardwareH264Encoders: Int,
    val supportsHardwareHevc: Boolean,
    val supportsGlEs3: Boolean,
    val isLowRamDevice: Boolean,
)

data class RecommendedQualityProfile(
    val tier: DeviceHardwareTier,
    val resolution: OutputResolution,
    val fps: Int,
    val videoBitrateKbps: Int,
    val encoder: BroadcastEncoderChoice,
    val maxSimultaneousOutputs: Int,
    val allowDualOrientation: Boolean,
    val rationale: String,
)

/**
 * Result of grouping destinations so compatible streams share a single hardware encoder.
 * Never silently promises unlimited outputs — rejects overflow explicitly.
 */
data class SharedEncoderPlan(
    val totalDestinations: Int,
    val uniqueEncodersRequired: Int,
    val maxHardwareEncoders: Int,
    val duplicateEncodersAvoided: Int,
    val estimatedEncoderCpuReductionPercent: Int,
    val withinHardwareLimit: Boolean,
    val sharedGroups: Map<String, List<String>>,
    val rejectionReason: String?,
)

data class LiveResourceTelemetry(
    val cpuUsagePercent: Double,
    val ramUsagePercent: Double,
    val gpuFrameTimeMs: Double,
    val batteryTempCelsius: Double,
    val batteryLevelPercent: Int,
    val thermalSeverity: ThermalSeverity,
    val droppedFramePercent: Double,
    val activeVideoEncoders: Int,
    val activeAudioBuses: Int,
    val estimatedUploadKbps: Int,
)

enum class PerformanceProtectionStage {
    OPTIMAL,
    WARNING_BEFORE_REDUCTION,
    QUALITY_REDUCED,
    EMERGENCY_THERMAL_PROTECTION,
}

data class PerformanceGovernorDecision(
    val stage: PerformanceProtectionStage,
    val warningMessage: String?,
    val warningCountdownSeconds: Int,
    val currentResolution: OutputResolution,
    val currentFps: Int,
    val currentBitrateKbps: Int,
    val proposedResolution: OutputResolution,
    val proposedFps: Int,
    val proposedBitrateKbps: Int,
    val shouldDisableSecondaryPreview: Boolean,
    val shouldDisableUiAnimations: Boolean,
    val shouldReleaseIdleCaches: Boolean,
)

/**
 * Fixed-capacity reusable media buffer pool to prevent GC pauses and RAM spikes
 * during 30/60 FPS video/audio packet fan-out.
 */
class BoundedMediaBufferPool(
    val bufferSizeBytes: Int,
    val maxPooledBuffers: Int,
) {
    private val freeBuffers = ArrayDeque<ByteArray>(maxPooledBuffers)
    var totalAllocations: Long = 0L
        private set
    var totalPoolHits: Long = 0L
        private set
    var totalReleasesDiscarded: Long = 0L
        private set

    @Synchronized
    fun acquire(): ByteArray {
        val reused = freeBuffers.pollFirst()
        if (reused != null) {
            totalPoolHits++
            return reused
        }
        totalAllocations++
        return ByteArray(bufferSizeBytes)
    }

    @Synchronized
    fun release(buffer: ByteArray) {
        if (buffer.size != bufferSizeBytes) {
            totalReleasesDiscarded++
            return
        }
        if (freeBuffers.size < maxPooledBuffers) {
            freeBuffers.addFirst(buffer)
        } else {
            totalReleasesDiscarded++
        }
    }

    @Synchronized
    fun clearUnused() {
        freeBuffers.clear()
    }

    @Synchronized
    fun pooledCount(): Int = freeBuffers.size

    @Synchronized
    fun reuseHitRatePercent(): Double {
        val total = totalAllocations + totalPoolHits
        if (total == 0L) return 0.0
        return (totalPoolHits.toDouble() / total.toDouble()) * 100.0
    }
}

/**
 * Pure deterministic performance engine enforcing TGK STUDIO's 10 lightweight principles:
 * 1. Avoid duplicate video encoding
 * 2. Share compatible encoded streams
 * 3. Prefer hardware encoding
 * 4. Efficient single-pass GPU composition
 * 5. Release unused resources
 * 6. No unnecessary background services
 * 7. Event-driven telemetry (avoid continuous unnecessary polling)
 * 8. Bounded reusable media buffers
 * 9. Reduced UI rendering overhead
 * 10. Zero decorative animations during live broadcast
 */
object LightweightPerformanceEngine {

    fun classifyDevice(profile: DeviceHardwareProfile): DeviceHardwareTier {
        if (profile.isLowRamDevice || profile.totalRamMb <= 4096 || profile.maxHardwareH264Encoders <= 1) {
            return DeviceHardwareTier.ENTRY
        }
        if (profile.totalRamMb >= 8192 && profile.cpuCores >= 8 && profile.maxHardwareH264Encoders >= 3) {
            return DeviceHardwareTier.FLAGSHIP
        }
        return DeviceHardwareTier.MID_RANGE
    }

    fun selectSuitableQualityProfile(profile: DeviceHardwareProfile): RecommendedQualityProfile {
        val tier = classifyDevice(profile)
        return when (tier) {
            DeviceHardwareTier.ENTRY -> RecommendedQualityProfile(
                tier = tier,
                resolution = OutputResolution.HD_720P_LANDSCAPE,
                fps = 30,
                videoBitrateKbps = 2500,
                encoder = BroadcastEncoderChoice.HARDWARE_H264_AVC,
                maxSimultaneousOutputs = 1,
                allowDualOrientation = false,
                rationale = "720p 30 FPS hardware H.264 keeps CPU, RAM, and heat low on entry devices.",
            )
            DeviceHardwareTier.MID_RANGE -> RecommendedQualityProfile(
                tier = tier,
                resolution = OutputResolution.FHD_1080P_LANDSCAPE,
                fps = 30,
                videoBitrateKbps = 4500,
                encoder = BroadcastEncoderChoice.HARDWARE_H264_AVC,
                maxSimultaneousOutputs = profile.maxHardwareH264Encoders.coerceAtMost(2),
                allowDualOrientation = profile.maxHardwareH264Encoders >= 2,
                rationale = "1080p 30 FPS with shared hardware encoding balances clarity and thermals.",
            )
            DeviceHardwareTier.FLAGSHIP -> RecommendedQualityProfile(
                tier = tier,
                resolution = OutputResolution.FHD_1080P_LANDSCAPE,
                fps = 60,
                videoBitrateKbps = 6000,
                encoder = BroadcastEncoderChoice.HARDWARE_H264_AVC,
                maxSimultaneousOutputs = profile.maxHardwareH264Encoders.coerceAtMost(4),
                allowDualOrientation = profile.maxHardwareH264Encoders >= 2,
                rationale = "1080p 60 FPS hardware encoding with multi-output stream sharing when profiles match.",
            )
        }
    }

    /**
     * Deduplicates compatible destination profiles onto shared hardware encoder instances.
     * Refuses to silently exceed hardware encoder limits.
     */
    fun planSharedEncoding(
        destinations: List<OutputDestinationConfig>,
        maxHardwareEncoders: Int,
    ): SharedEncoderPlan {
        val safeQuota = maxHardwareEncoders.coerceAtLeast(1)
        if (destinations.isEmpty()) {
            return SharedEncoderPlan(
                totalDestinations = 0,
                uniqueEncodersRequired = 0,
                maxHardwareEncoders = safeQuota,
                duplicateEncodersAvoided = 0,
                estimatedEncoderCpuReductionPercent = 0,
                withinHardwareLimit = true,
                sharedGroups = emptyMap(),
                rejectionReason = null,
            )
        }

        val groups = linkedMapOf<String, MutableList<String>>()
        for (dest in destinations) {
            val p = dest.profile
            val signature = p.compatibilitySignature()
            groups.getOrPut(signature) { mutableListOf() }.add(dest.id)
        }

        val uniqueCount = groups.size
        val avoided = (destinations.size - uniqueCount).coerceAtLeast(0)
        val reductionPct = if (destinations.isNotEmpty()) {
            ((avoided.toDouble() / destinations.size.toDouble()) * 100.0).toInt()
        } else {
            0
        }
        val withinLimit = uniqueCount <= safeQuota
        val rejection = if (!withinLimit) {
            "Hardware encoder limit reached ($uniqueCount unique profiles needed, device supports $safeQuota). Match destination quality to share an encoder or reduce outputs."
        } else {
            null
        }

        return SharedEncoderPlan(
            totalDestinations = destinations.size,
            uniqueEncodersRequired = uniqueCount,
            maxHardwareEncoders = safeQuota,
            duplicateEncodersAvoided = avoided,
            estimatedEncoderCpuReductionPercent = reductionPct,
            withinHardwareLimit = withinLimit,
            sharedGroups = groups,
            rejectionReason = rejection,
        )
    }

    /**
     * Automatic performance & thermal protection with explicit warning BEFORE quality reduction.
     */
    fun evaluateAutomaticProtection(
        telemetry: LiveResourceTelemetry,
        currentResolution: OutputResolution,
        currentFps: Int,
        currentBitrateKbps: Int,
        warningElapsedSeconds: Int,
        warningWindowSeconds: Int = 10,
    ): PerformanceGovernorDecision {
        val criticalThermal = telemetry.thermalSeverity == ThermalSeverity.CRITICAL ||
            telemetry.batteryTempCelsius >= 45.0
        val highThermalOrLoad = telemetry.thermalSeverity == ThermalSeverity.SEVERE ||
            telemetry.batteryTempCelsius >= 41.0 ||
            telemetry.cpuUsagePercent >= 85.0 ||
            telemetry.ramUsagePercent >= 88.0 ||
            telemetry.droppedFramePercent >= 6.0 ||
            telemetry.gpuFrameTimeMs >= 26.0
        val moderatePressure = telemetry.thermalSeverity == ThermalSeverity.MODERATE ||
            telemetry.batteryTempCelsius >= 38.5 ||
            telemetry.cpuUsagePercent >= 75.0 ||
            telemetry.droppedFramePercent >= 3.0 ||
            telemetry.batteryLevelPercent <= 15

        val steppedDown = computeNextSaferStep(
            resolution = currentResolution,
            fps = currentFps,
            bitrateKbps = currentBitrateKbps,
        )

        // Critical thermal overload acts immediately to prevent OS kill or hardware overheating
        if (criticalThermal) {
            return PerformanceGovernorDecision(
                stage = PerformanceProtectionStage.EMERGENCY_THERMAL_PROTECTION,
                warningMessage = "Device temperature is critical (${"%.1f".format(telemetry.batteryTempCelsius)}°C). Reduced quality immediately to protect your phone and keep the stream online.",
                warningCountdownSeconds = 0,
                currentResolution = currentResolution,
                currentFps = currentFps,
                currentBitrateKbps = currentBitrateKbps,
                proposedResolution = OutputResolution.SD_540P_LANDSCAPE,
                proposedFps = 30,
                proposedBitrateKbps = minOf(currentBitrateKbps, 1800),
                shouldDisableSecondaryPreview = true,
                shouldDisableUiAnimations = true,
                shouldReleaseIdleCaches = true,
            )
        }

        // High load or heat: ALWAYS warn clearly BEFORE reducing quality
        if (highThermalOrLoad || moderatePressure) {
            val remaining = (warningWindowSeconds - warningElapsedSeconds).coerceAtLeast(0)
            if (remaining > 0) {
                val reason = buildPressureReason(telemetry)
                return PerformanceGovernorDecision(
                    stage = PerformanceProtectionStage.WARNING_BEFORE_REDUCTION,
                    warningMessage = "$reason. Quality will step down to ${steppedDown.first.height}p ${steppedDown.second} FPS (${steppedDown.third} kbps) in ${remaining}s to keep your stream stable.",
                    warningCountdownSeconds = remaining,
                    currentResolution = currentResolution,
                    currentFps = currentFps,
                    currentBitrateKbps = currentBitrateKbps,
                    proposedResolution = steppedDown.first,
                    proposedFps = steppedDown.second,
                    proposedBitrateKbps = steppedDown.third,
                    shouldDisableSecondaryPreview = highThermalOrLoad,
                    shouldDisableUiAnimations = true,
                    shouldReleaseIdleCaches = true,
                )
            }

            return PerformanceGovernorDecision(
                stage = PerformanceProtectionStage.QUALITY_REDUCED,
                warningMessage = "Reduced video quality to ${steppedDown.first.height}p ${steppedDown.second} FPS (${steppedDown.third} kbps) to prevent dropped frames and overheating.",
                warningCountdownSeconds = 0,
                currentResolution = currentResolution,
                currentFps = currentFps,
                currentBitrateKbps = currentBitrateKbps,
                proposedResolution = steppedDown.first,
                proposedFps = steppedDown.second,
                proposedBitrateKbps = steppedDown.third,
                shouldDisableSecondaryPreview = true,
                shouldDisableUiAnimations = true,
                shouldReleaseIdleCaches = true,
            )
        }

        return PerformanceGovernorDecision(
            stage = PerformanceProtectionStage.OPTIMAL,
            warningMessage = null,
            warningCountdownSeconds = 0,
            currentResolution = currentResolution,
            currentFps = currentFps,
            currentBitrateKbps = currentBitrateKbps,
            proposedResolution = currentResolution,
            proposedFps = currentFps,
            proposedBitrateKbps = currentBitrateKbps,
            shouldDisableSecondaryPreview = false,
            shouldDisableUiAnimations = true,
            shouldReleaseIdleCaches = false,
        )
    }

    private fun computeNextSaferStep(
        resolution: OutputResolution,
        fps: Int,
        bitrateKbps: Int,
    ): Triple<OutputResolution, Int, Int> {
        return when {
            resolution == OutputResolution.FHD_1080P_LANDSCAPE && fps > 30 ->
                Triple(OutputResolution.FHD_1080P_LANDSCAPE, 30, minOf(bitrateKbps, 4200))
            resolution == OutputResolution.FHD_1080P_LANDSCAPE ->
                Triple(OutputResolution.HD_720P_LANDSCAPE, 30, minOf(bitrateKbps, 2800))
            resolution == OutputResolution.HD_720P_LANDSCAPE && fps > 30 ->
                Triple(OutputResolution.HD_720P_LANDSCAPE, 30, minOf(bitrateKbps, 2500))
            else ->
                Triple(OutputResolution.SD_540P_LANDSCAPE, 30, minOf(bitrateKbps, 1800))
        }
    }

    private fun buildPressureReason(telemetry: LiveResourceTelemetry): String {
        return when {
            telemetry.batteryTempCelsius >= 41.0 || telemetry.thermalSeverity == ThermalSeverity.SEVERE ->
                "High device temperature (${"%.1f".format(telemetry.batteryTempCelsius)}°C)"
            telemetry.droppedFramePercent >= 3.0 ->
                "Dropped frames detected (${"%.1f".format(telemetry.droppedFramePercent)}%)"
            telemetry.cpuUsagePercent >= 75.0 ->
                "High CPU load (${telemetry.cpuUsagePercent.toInt()}%)"
            telemetry.ramUsagePercent >= 88.0 ->
                "Low available memory (${telemetry.ramUsagePercent.toInt()}% RAM used)"
            telemetry.batteryLevelPercent <= 15 ->
                "Low battery (${telemetry.batteryLevelPercent}%)"
            else ->
                "Device warming up (${"%.1f".format(telemetry.batteryTempCelsius)}°C)"
        }
    }
}
