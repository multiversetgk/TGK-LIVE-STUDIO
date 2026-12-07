package com.tgk.studio.core.media.codec

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class VideoEncoderCapability(
    val codecName: String,
    val mimeType: String,
    val isHardwareAccelerated: Boolean,
    val maxSupportedInstances: Int,
    val maxWidth: Int,
    val maxHeight: Int,
    val maxBitrateBps: Int,
    val supportsSurfaceInput: Boolean,
)

data class EncoderReservation(
    val reservationId: String,
    val capability: VideoEncoderCapability,
)

interface EncoderCapabilityProvider {
    fun discoverVideoEncoders(mimeType: String = MediaFormat.MIMETYPE_VIDEO_AVC): List<VideoEncoderCapability>
}

@Singleton
class AndroidMediaCodecCapabilityProvider @Inject constructor() : EncoderCapabilityProvider {

    override fun discoverVideoEncoders(mimeType: String): List<VideoEncoderCapability> {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        return codecList.codecInfos
            .asSequence()
            .filter { it.isEncoder }
            .filter { info -> info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) } }
            .mapNotNull { info ->
                runCatching {
                    val caps = info.getCapabilitiesForType(mimeType)
                    val videoCaps = caps.videoCapabilities ?: return@mapNotNull null
                    val supportsSurface = caps.colorFormats.contains(
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                    )
                    VideoEncoderCapability(
                        codecName = info.name,
                        mimeType = mimeType,
                        isHardwareAccelerated = info.isHardwareAccelerated,
                        maxSupportedInstances = caps.maxSupportedInstances.coerceAtLeast(1),
                        maxWidth = videoCaps.supportedWidths.upper,
                        maxHeight = videoCaps.supportedHeights.upper,
                        maxBitrateBps = videoCaps.bitrateRange.upper,
                        supportsSurfaceInput = supportsSurface,
                    )
                }.getOrNull()
            }
            .filter { it.supportsSurfaceInput }
            .sortedWith(
                compareByDescending<VideoEncoderCapability> { it.isHardwareAccelerated }
                    .thenByDescending { it.maxSupportedInstances }
                    .thenByDescending { it.maxWidth * it.maxHeight },
            )
            .toList()
    }
}

/**
 * Tracks active hardware encoder reservations per codec name so TGK STUDIO NEVER assumes
 * a device supports multiple concurrent hardware encoders.
 *
 * When a hardware codec hits its maxSupportedInstances limit, allocation returns a structured
 * ENCODER_EXHAUSTED error (or elects a verified software encoder ONLY when explicitly permitted).
 */
@Singleton
class HardwareEncoderQuotaManager @Inject constructor(
    private val capabilityProvider: EncoderCapabilityProvider,
) {
    private val activeReservations = ConcurrentHashMap<String, EncoderReservation>()

    @Synchronized
    fun acquireEncoder(
        reservationId: String,
        requestedWidth: Int,
        requestedHeight: Int,
        requestedBitrateBps: Int,
        mimeType: String = MediaFormat.MIMETYPE_VIDEO_AVC,
        allowSoftwareFallback: Boolean = false,
    ): TgkResult<EncoderReservation> {
        val candidates = capabilityProvider.discoverVideoEncoders(mimeType)
        if (candidates.isEmpty()) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "NO_COMPATIBLE_ENCODER",
                    userMessage = "No surface-capable $mimeType video encoder was found on this device.",
                ),
            )
        }

        val matchingCandidates = candidates.filter { cap ->
            cap.maxWidth >= requestedWidth &&
                cap.maxHeight >= requestedHeight &&
                cap.maxBitrateBps >= requestedBitrateBps
        }
        if (matchingCandidates.isEmpty()) {
            return TgkResult.Failure(
                TgkError.Hardware(
                    code = "ENCODER_PROFILE_UNSUPPORTED",
                    userMessage = "Device encoders do not support ${requestedWidth}x${requestedHeight} at ${requestedBitrateBps / 1000} kbps.",
                ),
            )
        }

        // Prefer hardware-accelerated encoders with remaining instance headroom.
        val hardwareCandidates = matchingCandidates.filter { it.isHardwareAccelerated }
        for (cap in hardwareCandidates) {
            val activeForCodec = activeReservations.values.count { it.capability.codecName == cap.codecName }
            if (activeForCodec < cap.maxSupportedInstances) {
                val reservation = EncoderReservation(reservationId, cap)
                activeReservations[reservationId] = reservation
                return TgkResult.Success(reservation)
            }
        }

        // Hardware encoders are exhausted; only fall back to software if explicitly requested.
        if (allowSoftwareFallback) {
            val softwareCandidate = matchingCandidates.firstOrNull { !it.isHardwareAccelerated }
            if (softwareCandidate != null) {
                val activeForCodec = activeReservations.values.count {
                    it.capability.codecName == softwareCandidate.codecName
                }
                if (activeForCodec < softwareCandidate.maxSupportedInstances) {
                    val reservation = EncoderReservation(reservationId, softwareCandidate)
                    activeReservations[reservationId] = reservation
                    return TgkResult.Success(reservation)
                }
            }
        }

        return TgkResult.Failure(
            TgkError.Hardware(
                code = "ENCODER_EXHAUSTED",
                userMessage = "All available hardware video encoder instances on this device are currently in use.",
            ),
        )
    }

    @Synchronized
    fun releaseEncoder(reservationId: String) {
        activeReservations.remove(reservationId)
    }

    @Synchronized
    fun activeReservationCount(): Int = activeReservations.size
}
