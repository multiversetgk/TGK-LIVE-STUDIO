package com.tgk.studio.domain.multioutput

import java.util.UUID

/**
 * Represents a deduplicated encoding pipeline shared by all destinations that have
 * identical OutputEncodingProfile signatures.
 */
data class SharedEncoderPipelinePlan(
    val pipelineId: String,
    val signature: String,
    val profile: OutputEncodingProfile,
    val assignedOutputIds: Set<String>,
)

data class PipelineResolution(
    val pipelineId: String,
    val signature: String,
    val profile: OutputEncodingProfile,
    val reusesExistingPipeline: Boolean,
)

/**
 * Deterministic encoder profile deduplication manager.
 *
 * Core rule: NEVER duplicate video encoding for compatible destinations.
 * Destinations with matching orientation, resolution, FPS, video bitrate, audio bitrate,
 * and keyframe interval are bound to a single shared hardware MediaCodec pipeline and
 * receive fanned-out encoded packets over independent RTMP/RTMPS transports.
 */
class EncoderProfileManager {

    /**
     * Groups a batch of destinations into the minimum required number of encoding pipelines.
     */
    fun planSharedPipelines(
        destinations: List<OutputDestinationConfig>,
        existingPipelinesBySignature: Map<String, String> = emptyMap(),
    ): List<SharedEncoderPipelinePlan> {
        val grouped = LinkedHashMap<String, MutableList<OutputDestinationConfig>>()
        for (dest in destinations) {
            val sig = dest.profile.compatibilitySignature()
            grouped.getOrPut(sig) { mutableListOf() }.add(dest)
        }

        return grouped.entries.map { (signature, group) ->
            val pipelineId = existingPipelinesBySignature[signature]
                ?: createPipelineId(group.first().profile)
            SharedEncoderPipelinePlan(
                pipelineId = pipelineId,
                signature = signature,
                profile = group.first().profile,
                assignedOutputIds = group.map { it.id }.toSet(),
            )
        }
    }

    /**
     * Resolves whether a destination can subscribe to an already-running shared encoder
     * pipeline (zero additional hardware encoders) or requires allocating a new pipeline.
     */
    fun resolvePipelineForDestination(
        destination: OutputDestinationConfig,
        activePipelines: Collection<SharedEncoderPipelineInfo>,
    ): PipelineResolution {
        val signature = destination.profile.compatibilitySignature()
        val existing = activePipelines.firstOrNull {
            it.profile.compatibilitySignature() == signature
        }
        return if (existing != null) {
            PipelineResolution(
                pipelineId = existing.pipelineId,
                signature = signature,
                profile = existing.profile,
                reusesExistingPipeline = true,
            )
        } else {
            PipelineResolution(
                pipelineId = createPipelineId(destination.profile),
                signature = signature,
                profile = destination.profile,
                reusesExistingPipeline = false,
            )
        }
    }

    /**
     * Finds an existing active pipeline with the same orientation that this destination
     * could merge into to eliminate a redundant hardware video encoder.
     */
    fun findMergeablePipelineCandidate(
        destination: OutputDestinationConfig,
        activePipelines: Collection<SharedEncoderPipelineInfo>,
    ): SharedEncoderPipelineInfo? {
        val targetSig = destination.profile.compatibilitySignature()
        return activePipelines
            .filter { it.profile.compatibilitySignature() != targetSig }
            .filter { it.profile.orientation == destination.profile.orientation }
            .minByOrNull { pipeline ->
                kotlin.math.abs(pipeline.profile.videoBitrateBps - destination.profile.videoBitrateBps) +
                    kotlin.math.abs(pipeline.profile.resolution.pixelCount - destination.profile.resolution.pixelCount).toInt()
            }
    }

    fun areCompatible(first: OutputEncodingProfile, second: OutputEncodingProfile): Boolean =
        first.compatibilitySignature() == second.compatibilitySignature()

    private fun createPipelineId(profile: OutputEncodingProfile): String {
        val orientTag = when (profile.orientation) {
            OutputOrientation.LANDSCAPE_16_9 -> "16x9"
            OutputOrientation.PORTRAIT_9_16 -> "9x16"
            OutputOrientation.CUSTOM -> "custom"
        }
        val shortId = UUID.randomUUID().toString().substring(0, 6)
        return "enc-${orientTag}-${profile.resolution.width}x${profile.resolution.height}-${profile.fps}p-$shortId"
    }
}
