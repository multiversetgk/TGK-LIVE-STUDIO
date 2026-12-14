package com.tgk.studio.core.media.codec

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import com.tgk.studio.domain.multioutput.ConcurrentEncoderPreflightProbe
import com.tgk.studio.domain.multioutput.ConcurrentEncoderPreflightReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runtime hardware MediaCodec concurrent initialization probe (Spec v2.0 §24.1).
 *
 * Many OEM chipsets declare `maxSupportedInstances >= 2` in `MediaCodecInfo` yet fail when two
 * real H.264 surface encoders are allocated simultaneously. TGK STUDIO tests real parallel
 * initialization cleanly (always releasing every test codec) before enabling Dual-Orientation
 * or Live + Local Recording modes.
 */
@Singleton
class AndroidConcurrentEncoderPreflightProbe @Inject constructor(
    private val capabilityProvider: EncoderCapabilityProvider,
) : ConcurrentEncoderPreflightProbe {

    override suspend fun testConcurrentHardwareEncoders(
        requestedParallelEncoders: Int,
    ): ConcurrentEncoderPreflightReport = withContext(Dispatchers.Default) {
        val hwEncoders = capabilityProvider.discoverVideoEncoders(MediaFormat.MIMETYPE_VIDEO_AVC)
            .filter { it.isHardwareAccelerated }
        val declaredMax = hwEncoders.maxOfOrNull { it.maxSupportedInstances } ?: 0

        if (hwEncoders.isEmpty()) {
            return@withContext ConcurrentEncoderPreflightReport(
                declaredMaxInstances = 0,
                verifiedConcurrentEncoders = 0,
                supportsDualOrientation = false,
                supportsLivePlusRecording = false,
                note = "No hardware H.264 surface encoder found on this device.",
            )
        }

        val targetCount = requestedParallelEncoders.coerceIn(1, 3)
        val allocated = mutableListOf<MediaCodec>()
        var verified = 0
        try {
            val primaryCodecName = hwEncoders.first().codecName
            for (index in 0 until targetCount) {
                val width = if (index % 2 == 0) 1280 else 720
                val height = if (index % 2 == 0) 720 else 1280
                val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                    setInteger(
                        MediaFormat.KEY_COLOR_FORMAT,
                        MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                    )
                    setInteger(MediaFormat.KEY_BIT_RATE, 3_500_000)
                    setInteger(MediaFormat.KEY_FRAME_RATE, 30)
                    setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                }
                val codec = MediaCodec.createByCodecName(primaryCodecName)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec.createInputSurface().release()
                allocated += codec
                verified++
            }
        } catch (_: Throwable) {
            // OEM hardware codec ceiling reached cleanly at [verified] parallel instances.
        } finally {
            allocated.forEach { codec ->
                runCatching { codec.release() }
            }
        }

        val dualSupported = verified >= 2
        val note = if (dualSupported) {
            "Verified $verified concurrent H.264 hardware encoder instance(s) (declared max=$declaredMax). Dual-Orientation and Live+Recording ready."
        } else {
            "Device verified $verified concurrent hardware H.264 encoder instance(s). Simultaneous 16:9 + 9:16 is disabled to avoid encoder crashes; use Shared Pipeline for Live + Recording or single orientation."
        }
        ConcurrentEncoderPreflightReport(
            declaredMaxInstances = declaredMax,
            verifiedConcurrentEncoders = verified,
            supportsDualOrientation = dualSupported,
            supportsLivePlusRecording = verified >= 1, // Identical orientation/profile shares ONE encoder pipeline cleanly
            note = note,
        )
    }
}
