package com.tgk.studio.core.media.codec

import android.content.Context
import android.media.MediaFormat
import android.net.ConnectivityManager
import android.os.Build
import android.os.PowerManager
import com.tgk.studio.domain.multioutput.DeviceHardwareEncoderLimits
import com.tgk.studio.domain.multioutput.EncoderHardwareLimitsProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Queries real Android hardware video encoder ceilings (MediaCodecList), active network
 * upstream link bandwidth (ConnectivityManager), and device thermal headroom (PowerManager)
 * so OutputCapacityManager never overloads the device silently.
 */
@Singleton
class AndroidEncoderHardwareLimitsProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val capabilityProvider: EncoderCapabilityProvider,
) : EncoderHardwareLimitsProvider {

    override fun queryLimits(): DeviceHardwareEncoderLimits {
        val encoders = capabilityProvider.discoverVideoEncoders(MediaFormat.MIMETYPE_VIDEO_AVC)
        val hardwareEncoders = encoders.filter { it.isHardwareAccelerated }
        val softwareEncoders = encoders.filter { !it.isHardwareAccelerated }

        if (hardwareEncoders.isEmpty()) {
            val fallback = softwareEncoders.firstOrNull()
            return DeviceHardwareEncoderLimits(
                maxHardwareVideoEncoders = 0,
                maxSupportedWidth = fallback?.maxWidth ?: 1280,
                maxSupportedHeight = fallback?.maxHeight ?: 720,
                maxSupportedBitrateBps = fallback?.maxBitrateBps ?: 6_000_000,
                supportsSoftwareFallback = fallback != null,
            )
        }

        val primary = hardwareEncoders.first()
        // Conservatively cap concurrent hardware encoders at the primary codec's reported
        // maxSupportedInstances (and never exceed SAFE_MAX_CONCURRENT_ENCODERS on mobile SoCs).
        val safeConcurrentLimit = primary.maxSupportedInstances
            .coerceIn(1, SAFE_MAX_CONCURRENT_ENCODERS)

        return DeviceHardwareEncoderLimits(
            maxHardwareVideoEncoders = safeConcurrentLimit,
            maxSupportedWidth = primary.maxWidth,
            maxSupportedHeight = primary.maxHeight,
            maxSupportedBitrateBps = primary.maxBitrateBps,
            supportsSoftwareFallback = softwareEncoders.isNotEmpty(),
        )
    }

    override fun estimateAvailableUploadBandwidthBps(): Long {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return DEFAULT_UPLOAD_ESTIMATE_BPS
        val activeNetwork = cm.activeNetwork ?: return 0L
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return 0L
        val upstreamKbps = caps.linkUpstreamBandwidthKbps
        if (upstreamKbps <= 0) return DEFAULT_UPLOAD_ESTIMATE_BPS
        // Apply 80% real-world TCP/RTMP usable throughput factor
        return (upstreamKbps.toLong() * 1_000L * 80L) / 100L
    }

    override fun queryThermalHeadroomPercent(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 100
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            ?: return 100
        val headroom = runCatching { powerManager.getThermalHeadroom(10) }.getOrDefault(0f)
        if (headroom.isNaN() || headroom <= 0f) return 100
        // Android getThermalHeadroom returns 0.0 (cool) -> 1.0+ (throttling threshold)
        val remaining = ((1.0f - headroom.coerceIn(0f, 1f)) * 100f).toInt()
        return remaining.coerceIn(0, 100)
    }

    private companion object {
        const val SAFE_MAX_CONCURRENT_ENCODERS = 3
        const val DEFAULT_UPLOAD_ESTIMATE_BPS = 15_000_000L
    }
}
