package com.tgk.studio.domain.multioutput

import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult

/**
 * Pure domain abstraction over device hardware encoder capabilities and uplink estimation.
 * Production implementation in :core-media queries MediaCodecList(REGULAR_CODECS).
 */
data class DeviceHardwareEncoderLimits(
    val maxHardwareVideoEncoders: Int,
    val maxSupportedWidth: Int,
    val maxSupportedHeight: Int,
    val maxSupportedBitrateBps: Int,
    val supportsSoftwareFallback: Boolean = false,
)

interface EncoderHardwareLimitsProvider {
    fun queryLimits(): DeviceHardwareEncoderLimits
    fun estimateAvailableUploadBandwidthBps(): Long
    fun queryThermalHeadroomPercent(): Int = 100
}

data class CapacityAdmissionDecision(
    val admitted: Boolean,
    val requiresNewEncoder: Boolean,
    val targetPipelineId: String,
    val rejectionError: TgkError? = null,
    val warnings: List<AdaptiveQualitySuggestion> = emptyList(),
)

/**
 * Enforces hardware encoder ceilings, prevents silent device overload,
 * and computes adaptive quality suggestions based on dropped frames,
 * aggregate uplink bandwidth, thermal headroom, and encoder consolidation opportunities.
 */
class OutputCapacityManager(
    private val limitsProvider: EncoderHardwareLimitsProvider,
    private val profileManager: EncoderProfileManager,
) {
    /**
     * Evaluates whether [destination] can safely be started alongside [activePipelines]
     * and currently active outputs without exceeding device hardware encoder limits
     * or overloading uplink bandwidth silently.
     */
    fun evaluateAdmission(
        destination: OutputDestinationConfig,
        activePipelines: Collection<SharedEncoderPipelineInfo>,
        activeDestinations: Collection<OutputDestinationConfig>,
    ): CapacityAdmissionDecision {
        val limits = limitsProvider.queryLimits()
        val profileValidation = destination.profile.validate()
        if (profileValidation is TgkResult.Failure) {
            return CapacityAdmissionDecision(
                admitted = false,
                requiresNewEncoder = false,
                targetPipelineId = "",
                rejectionError = profileValidation.error,
            )
        }

        // Verify resolution and bitrate fit hardware codec ceiling
        val res = destination.profile.resolution
        val maxDim = maxOf(limits.maxSupportedWidth, limits.maxSupportedHeight)
        val minDim = minOf(limits.maxSupportedWidth, limits.maxSupportedHeight)
        val reqLong = maxOf(res.width, res.height)
        val reqShort = minOf(res.width, res.height)
        if (reqLong > maxDim || reqShort > minDim) {
            return CapacityAdmissionDecision(
                admitted = false,
                requiresNewEncoder = false,
                targetPipelineId = "",
                rejectionError = TgkError.Hardware(
                    code = "RESOLUTION_EXCEEDS_HARDWARE_LIMIT",
                    userMessage = "Device hardware encoder max is ${limits.maxSupportedWidth}x${limits.maxSupportedHeight}; requested ${res.width}x${res.height}.",
                ),
            )
        }

        if (destination.profile.videoBitrateBps > limits.maxSupportedBitrateBps) {
            return CapacityAdmissionDecision(
                admitted = false,
                requiresNewEncoder = false,
                targetPipelineId = "",
                rejectionError = TgkError.Hardware(
                    code = "BITRATE_EXCEEDS_HARDWARE_LIMIT",
                    userMessage = "Requested ${destination.profile.videoBitrateBps / 1000} kbps exceeds hardware ceiling (${limits.maxSupportedBitrateBps / 1000} kbps).",
                ),
            )
        }

        val resolution = profileManager.resolvePipelineForDestination(destination, activePipelines)
        val activeHwEncoders = activePipelines.count { it.isHardwareAccelerated }

        // NEVER create unlimited encoders. If a new encoder is needed and hardware slots are exhausted, reject cleanly.
        if (!resolution.reusesExistingPipeline && activeHwEncoders >= limits.maxHardwareVideoEncoders) {
            val allowSoftware = destination.profile.allowSoftwareFallback && limits.supportsSoftwareFallback
            if (!allowSoftware) {
                val mergeCandidate = profileManager.findMergeablePipelineCandidate(destination, activePipelines)
                val mergeHint = if (mergeCandidate != null) {
                    " Match '${mergeCandidate.profile.resolution.width}x${mergeCandidate.profile.resolution.height} @ ${mergeCandidate.profile.fps}fps (${mergeCandidate.profile.videoBitrateBps / 1000} kbps)' to share an active hardware encoder."
                } else {
                    " Stop an incompatible output or align resolution/orientation to share an encoder."
                }

                val suggestion = mergeCandidate?.let {
                    AdaptiveQualitySuggestion(
                        id = "merge-${destination.id}-${it.pipelineId}",
                        severity = SuggestionSeverity.CRITICAL,
                        reasonCode = "HARDWARE_ENCODER_LIMIT_MERGE",
                        message = "Share active encoder (${it.profile.resolution.width}x${it.profile.resolution.height} @ ${it.profile.fps}fps) for ${destination.displayName} to stay within the ${limits.maxHardwareVideoEncoders} hardware encoder limit.",
                        targetOutputId = destination.id,
                        recommendedProfile = it.profile,
                        mergeIntoPipelineId = it.pipelineId,
                    )
                }

                return CapacityAdmissionDecision(
                    admitted = false,
                    requiresNewEncoder = true,
                    targetPipelineId = resolution.pipelineId,
                    rejectionError = TgkError.Hardware(
                        code = "HARDWARE_ENCODER_LIMIT_REACHED",
                        userMessage = "Device supports at most ${limits.maxHardwareVideoEncoders} concurrent hardware video encoder(s); all slots are active.$mergeHint",
                    ),
                    warnings = listOfNotNull(suggestion),
                )
            }
        }

        // Check aggregate uplink bandwidth to warn or block extreme silent overload
        val uploadCapacityBps = limitsProvider.estimateAvailableUploadBandwidthBps()
        val projectedTotalBitrateBps = activeDestinations
            .filter { it.id != destination.id }
            .sumOf { it.profile.totalBitrateBps } + destination.profile.totalBitrateBps

        val warnings = mutableListOf<AdaptiveQualitySuggestion>()
        if (uploadCapacityBps > 0L && projectedTotalBitrateBps > uploadCapacityBps) {
            val recommendedVideoBps = ((uploadCapacityBps * 0.75) / (activeDestinations.size + 1))
                .toInt()
                .coerceIn(1_200_000, destination.profile.videoBitrateBps)
            warnings += AdaptiveQualitySuggestion(
                id = "bw-overload-${destination.id}",
                severity = SuggestionSeverity.WARNING,
                reasonCode = "UPLOAD_BANDWIDTH_EXCEEDED",
                message = "Combined target bitrate (${projectedTotalBitrateBps / 1000} kbps) exceeds estimated upload capacity (${uploadCapacityBps / 1000} kbps). Reduce bitrate to ~${recommendedVideoBps / 1000} kbps.",
                targetOutputId = destination.id,
                recommendedProfile = destination.profile.copy(videoBitrateBps = recommendedVideoBps),
            )
        }

        // Check thermal headroom
        val thermalPercent = limitsProvider.queryThermalHeadroomPercent()
        if (thermalPercent < THERMAL_CRITICAL_PERCENT && !resolution.reusesExistingPipeline) {
            return CapacityAdmissionDecision(
                admitted = false,
                requiresNewEncoder = true,
                targetPipelineId = resolution.pipelineId,
                rejectionError = TgkError.Hardware(
                    code = "THERMAL_OVERLOAD_PROTECTION",
                    userMessage = "Device thermal headroom is critically low ($thermalPercent%). Cannot start an additional encoder pipeline.",
                ),
            )
        }

        return CapacityAdmissionDecision(
            admitted = true,
            requiresNewEncoder = !resolution.reusesExistingPipeline,
            targetPipelineId = resolution.pipelineId,
            warnings = warnings,
        )
    }

    fun buildCapacitySnapshot(
        activePipelines: Collection<SharedEncoderPipelineInfo>,
        activeDestinations: Collection<OutputDestinationConfig>,
        telemetry: Map<String, OutputTelemetrySnapshot>,
    ): HardwareCapacitySnapshot {
        val limits = limitsProvider.queryLimits()
        val uploadBps = limitsProvider.estimateAvailableUploadBandwidthBps()
        val thermal = limitsProvider.queryThermalHeadroomPercent()
        val activeHw = activePipelines.count { it.isHardwareAccelerated }
        val aggregateTarget = activeDestinations.sumOf { it.profile.totalBitrateBps }
        val aggregateMeasured = telemetry.values.sumOf { it.currentBandwidthBps }
        val totalDroppedFrames = telemetry.values.sumOf { it.droppedFrames }
        val totalFrames = telemetry.values.sumOf { it.framesSent + it.droppedFrames }
        val overallDropRate = if (totalFrames >= MIN_FRAMES_FOR_DROP_ANALYSIS) {
            (totalDroppedFrames.toDouble() / totalFrames.toDouble()) * 100.0
        } else {
            0.0
        }

        val encoderUtilPct = if (limits.maxHardwareVideoEncoders > 0) {
            ((activeHw * 100) / limits.maxHardwareVideoEncoders).coerceIn(0, 100)
        } else {
            100
        }
        val bandwidthUtilPct = if (uploadBps > 0L) {
            ((aggregateTarget * 100L) / uploadBps).toInt().coerceAtLeast(0)
        } else {
            0
        }

        val capacityLevel = when {
            thermal < THERMAL_CRITICAL_PERCENT ||
                (uploadBps > 0L && aggregateTarget > uploadBps) ||
                overallDropRate >= DROP_RATE_CRITICAL_PERCENT -> DynamicCapacityLevel.OVERLOADED
            thermal < THERMAL_WARNING_PERCENT ||
                bandwidthUtilPct >= 85 ||
                (activeHw >= limits.maxHardwareVideoEncoders && activePipelines.isNotEmpty()) ||
                overallDropRate >= DROP_RATE_WARNING_PERCENT -> DynamicCapacityLevel.HIGH_LOAD
            encoderUtilPct >= 50 || bandwidthUtilPct >= 50 -> DynamicCapacityLevel.MODERATE
            else -> DynamicCapacityLevel.OPTIMAL
        }

        val warning = when {
            thermal < THERMAL_CRITICAL_PERCENT ->
                "CRITICAL thermal pressure (headroom $thermal%) — new hardware encoders blocked."
            thermal < THERMAL_WARNING_PERCENT ->
                "Thermal headroom at $thermal% — consider reducing FPS or consolidating output profiles."
            uploadBps > 0L && aggregateTarget > uploadBps ->
                "Combined output bitrate (${aggregateTarget / 1000} kbps) exceeds upload ceiling (${uploadBps / 1000} kbps)."
            uploadBps > 0L && aggregateTarget > (uploadBps * BANDWIDTH_WARN_RATIO).toLong() ->
                "Combined output bitrate (${aggregateTarget / 1000} kbps) is nearing upload ceiling (${uploadBps / 1000} kbps)."
            overallDropRate >= DROP_RATE_WARNING_PERCENT ->
                "Aggregate dropped frames at ${"%.1f".format(overallDropRate)}% ($totalDroppedFrames frames)."
            activeHw >= limits.maxHardwareVideoEncoders && activePipelines.isNotEmpty() ->
                "All ${limits.maxHardwareVideoEncoders} hardware video encoder slot(s) active; additional outputs must share an existing profile."
            else -> null
        }

        return HardwareCapacitySnapshot(
            maxHardwareVideoEncoders = limits.maxHardwareVideoEncoders,
            activeHardwareVideoEncoders = activeHw,
            maxSupportedWidth = limits.maxSupportedWidth,
            maxSupportedHeight = limits.maxSupportedHeight,
            maxSupportedBitrateBps = limits.maxSupportedBitrateBps,
            estimatedUploadBandwidthBps = uploadBps,
            aggregateTargetBitrateBps = aggregateTarget,
            aggregateMeasuredBandwidthBps = aggregateMeasured,
            thermalHeadroomPercent = thermal,
            totalDroppedFrames = totalDroppedFrames,
            encoderUtilizationPercent = encoderUtilPct,
            bandwidthUtilizationPercent = bandwidthUtilPct,
            capacityLevel = capacityLevel,
            overloadWarning = warning,
        )
    }

    /**
     * Inspects live per-output telemetry, dropped frames, bandwidth pressure, and
     * near-duplicate encoding profiles to emit actionable adaptive quality suggestions.
     */
    fun generateAdaptiveSuggestions(
        destinations: Collection<OutputDestinationConfig>,
        activePipelines: Collection<SharedEncoderPipelineInfo>,
        telemetry: Map<String, OutputTelemetrySnapshot>,
        extraWarnings: Collection<AdaptiveQualitySuggestion> = emptyList(),
    ): List<AdaptiveQualitySuggestion> {
        val suggestions = LinkedHashMap<String, AdaptiveQualitySuggestion>()
        extraWarnings.forEach { suggestions[it.id] = it }

        val destById = destinations.associateBy { it.id }

        // 1. Per-output dropped frame monitoring
        for ((outputId, stats) in telemetry) {
            val dest = destById[outputId] ?: continue
            val totalFrames = stats.framesSent + stats.droppedFrames
            if (totalFrames < MIN_FRAMES_FOR_DROP_ANALYSIS) continue

            val dropPct = stats.dropRatePercent
            if (dropPct >= DROP_RATE_CRITICAL_PERCENT) {
                val steppedProfile = stepDownProfile(dest.profile, aggressive = true)
                val id = "drop-critical-$outputId"
                suggestions[id] = AdaptiveQualitySuggestion(
                    id = id,
                    severity = SuggestionSeverity.CRITICAL,
                    reasonCode = "HIGH_DROPPED_FRAMES",
                    message = "${dest.displayName} is dropping ${"%.1f".format(dropPct)}% of frames. Step down to ${steppedProfile.resolution.width}x${steppedProfile.resolution.height} @ ${steppedProfile.fps}fps (${steppedProfile.videoBitrateBps / 1000} kbps).",
                    targetOutputId = outputId,
                    targetPipelineId = stats.sharedPipelineId,
                    recommendedProfile = steppedProfile,
                )
            } else if (dropPct >= DROP_RATE_WARNING_PERCENT) {
                val steppedProfile = stepDownProfile(dest.profile, aggressive = false)
                val id = "drop-warn-$outputId"
                suggestions[id] = AdaptiveQualitySuggestion(
                    id = id,
                    severity = SuggestionSeverity.WARNING,
                    reasonCode = "MODERATE_DROPPED_FRAMES",
                    message = "${dest.displayName} dropped ${"%.1f".format(dropPct)}% of frames. Lower video bitrate to ${steppedProfile.videoBitrateBps / 1000} kbps.",
                    targetOutputId = outputId,
                    targetPipelineId = stats.sharedPipelineId,
                    recommendedProfile = steppedProfile,
                )
            }
        }

        // 2. Encoder consolidation suggestions for idle/configured outputs with near-duplicate profiles
        if (activePipelines.isNotEmpty()) {
            val activeOutputIds = activePipelines.flatMap { it.subscriberOutputIds }.toSet()
            for (dest in destinations) {
                if (dest.id in activeOutputIds) continue
                val res = profileManager.resolvePipelineForDestination(dest, activePipelines)
                if (!res.reusesExistingPipeline) {
                    val mergeCandidate = profileManager.findMergeablePipelineCandidate(dest, activePipelines)
                    if (mergeCandidate != null) {
                        val id = "consolidate-${dest.id}"
                        suggestions.putIfAbsent(
                            id,
                            AdaptiveQualitySuggestion(
                                id = id,
                                severity = SuggestionSeverity.INFO,
                                reasonCode = "ENCODER_CONSOLIDATION_OPPORTUNITY",
                                message = "Align ${dest.displayName} to ${mergeCandidate.profile.resolution.width}x${mergeCandidate.profile.resolution.height} @ ${mergeCandidate.profile.fps}fps (${mergeCandidate.profile.videoBitrateBps / 1000} kbps) to share an active encoder with zero extra GPU/codec load.",
                                targetOutputId = dest.id,
                                recommendedProfile = mergeCandidate.profile,
                                mergeIntoPipelineId = mergeCandidate.pipelineId,
                            ),
                        )
                    }
                }
            }
        }

        // 3. Aggregate bandwidth saturation check
        val uploadBps = limitsProvider.estimateAvailableUploadBandwidthBps()
        val activeOutputs = destinations.filter { d ->
            activePipelines.any { d.id in it.subscriberOutputIds }
        }
        val aggregateTarget = activeOutputs.sumOf { it.profile.totalBitrateBps }
        if (uploadBps > 0L && activeOutputs.isNotEmpty() && aggregateTarget > (uploadBps * BANDWIDTH_WARN_RATIO).toLong()) {
            val perOutputTargetVideo = ((uploadBps * 0.78) / activeOutputs.size)
                .toInt()
                .coerceAtLeast(1_000_000)
            val heaviest = activeOutputs.maxByOrNull { it.profile.videoBitrateBps }
            if (heaviest != null && heaviest.profile.videoBitrateBps > perOutputTargetVideo) {
                val id = "aggregate-bw-cap"
                suggestions[id] = AdaptiveQualitySuggestion(
                    id = id,
                    severity = SuggestionSeverity.WARNING,
                    reasonCode = "AGGREGATE_BANDWIDTH_HIGH",
                    message = "Total active bitrate (${aggregateTarget / 1000} kbps) exceeds 85% of upload headroom (${uploadBps / 1000} kbps). Cap ${heaviest.displayName} to ${perOutputTargetVideo / 1000} kbps.",
                    targetOutputId = heaviest.id,
                    recommendedProfile = heaviest.profile.copy(videoBitrateBps = perOutputTargetVideo),
                )
            }
        }

        return suggestions.values.sortedByDescending { it.severity.ordinal }
    }

    private fun stepDownProfile(
        profile: OutputEncodingProfile,
        aggressive: Boolean,
    ): OutputEncodingProfile {
        val nextBitrate = (profile.videoBitrateBps * if (aggressive) 0.65 else 0.80)
            .toInt()
            .coerceAtLeast(1_200_000)

        val nextFps = if (aggressive && profile.fps > 30) 30 else profile.fps

        val nextResolution = if (aggressive) {
            when (profile.orientation) {
                OutputOrientation.LANDSCAPE_16_9 -> when {
                    profile.resolution.width >= 1920 -> OutputResolution.HD_720P_LANDSCAPE
                    profile.resolution.width >= 1280 -> OutputResolution.SD_540P_LANDSCAPE
                    else -> profile.resolution
                }

                OutputOrientation.PORTRAIT_9_16 -> when {
                    profile.resolution.height >= 1920 -> OutputResolution.HD_720P_PORTRAIT
                    profile.resolution.height >= 1280 -> OutputResolution.SD_540P_PORTRAIT
                    else -> profile.resolution
                }

                OutputOrientation.CUSTOM -> OutputResolution(
                    width = ((profile.resolution.width * 3) / 4).let { it - (it % 2) }.coerceAtLeast(OutputResolution.MIN_DIMENSION),
                    height = ((profile.resolution.height * 3) / 4).let { it - (it % 2) }.coerceAtLeast(OutputResolution.MIN_DIMENSION),
                )
            }
        } else {
            profile.resolution
        }

        return profile.copy(
            resolution = nextResolution,
            fps = nextFps,
            videoBitrateBps = nextBitrate,
        )
    }

    private companion object {
        const val THERMAL_CRITICAL_PERCENT = 15
        const val THERMAL_WARNING_PERCENT = 35
        const val BANDWIDTH_WARN_RATIO = 0.85
        const val MIN_FRAMES_FOR_DROP_ANALYSIS = 10L
        const val DROP_RATE_WARNING_PERCENT = 3.0
        const val DROP_RATE_CRITICAL_PERCENT = 8.0
    }
}
