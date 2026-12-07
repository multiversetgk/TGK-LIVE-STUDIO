package com.tgk.studio.core.media.codec

import com.google.common.truth.Truth.assertThat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import org.junit.Test

class HardwareEncoderQuotaManagerTest {

    private val singleInstanceHwCodec = VideoEncoderCapability(
        codecName = "c2.qti.avc.encoder",
        mimeType = "video/avc",
        isHardwareAccelerated = true,
        maxSupportedInstances = 1,
        maxWidth = 1920,
        maxHeight = 1080,
        maxBitrateBps = 20_000_000,
        supportsSurfaceInput = true,
    )

    private val softwareFallbackCodec = VideoEncoderCapability(
        codecName = "c2.android.avc.encoder",
        mimeType = "video/avc",
        isHardwareAccelerated = false,
        maxSupportedInstances = 8,
        maxWidth = 1920,
        maxHeight = 1080,
        maxBitrateBps = 12_000_000,
        supportsSurfaceInput = true,
    )

    private val provider = object : EncoderCapabilityProvider {
        override fun discoverVideoEncoders(mimeType: String): List<VideoEncoderCapability> =
            listOf(singleInstanceHwCodec, softwareFallbackCodec)
    }

    @Test
    fun `handles single hardware encoder device and returns ENCODER_EXHAUSTED on second acquire`() {
        val manager = HardwareEncoderQuotaManager(provider)

        val first = manager.acquireEncoder(
            reservationId = "stream-1",
            requestedWidth = 1280,
            requestedHeight = 720,
            requestedBitrateBps = 4_500_000,
            allowSoftwareFallback = false,
        )
        assertThat(first).isInstanceOf(TgkResult.Success::class.java)
        assertThat((first as TgkResult.Success).data.capability.codecName).isEqualTo("c2.qti.avc.encoder")

        // Second concurrent acquire must NEVER assume multi-hardware support
        val second = manager.acquireEncoder(
            reservationId = "stream-2",
            requestedWidth = 1280,
            requestedHeight = 720,
            requestedBitrateBps = 4_500_000,
            allowSoftwareFallback = false,
        )
        assertThat(second).isInstanceOf(TgkResult.Failure::class.java)
        val err = (second as TgkResult.Failure).error
        assertThat(err).isInstanceOf(TgkError.Hardware::class.java)
        assertThat(err.code).isEqualTo("ENCODER_EXHAUSTED")

        // Releasing first slot makes hardware encoder immediately reusable
        manager.releaseEncoder("stream-1")
        val retry = manager.acquireEncoder(
            reservationId = "stream-2",
            requestedWidth = 1280,
            requestedHeight = 720,
            requestedBitrateBps = 4_500_000,
            allowSoftwareFallback = false,
        )
        assertThat(retry).isInstanceOf(TgkResult.Success::class.java)
    }

    @Test
    fun `allows software fallback only when explicitly enabled`() {
        val manager = HardwareEncoderQuotaManager(provider)
        manager.acquireEncoder("stream-1", 1280, 720, 4_500_000, allowSoftwareFallback = false)

        val fallback = manager.acquireEncoder(
            reservationId = "record-2",
            requestedWidth = 1280,
            requestedHeight = 720,
            requestedBitrateBps = 4_500_000,
            allowSoftwareFallback = true,
        )
        assertThat(fallback).isInstanceOf(TgkResult.Success::class.java)
        val cap = (fallback as TgkResult.Success).data.capability
        assertThat(cap.isHardwareAccelerated).isFalse()
        assertThat(cap.codecName).isEqualTo("c2.android.avc.encoder")
    }
}
