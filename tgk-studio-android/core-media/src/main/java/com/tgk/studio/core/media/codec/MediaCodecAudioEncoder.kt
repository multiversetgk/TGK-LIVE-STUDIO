package com.tgk.studio.core.media.codec

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import com.tgk.studio.core.result.TgkError
import com.tgk.studio.core.result.TgkResult
import java.util.concurrent.atomic.AtomicBoolean

data class EncodedAudioPacket(
    val data: ByteArray,
    val presentationTimeUs: Long,
    val isCodecConfig: Boolean,
)

/**
 * Independent AAC-LC audio encoding layer built on Android MediaCodec (audio/mp4a-latm).
 * Consumes 16-bit PCM frames from :core-audio and outputs AAC frames for RTMP muxing.
 */
class MediaCodecAudioEncoder {
    private val running = AtomicBoolean(false)
    private var codec: MediaCodec? = null
    private var activeCodecName: String? = null

    val encoderName: String?
        get() = activeCodecName

    fun start(
        sampleRateHz: Int = 48_000,
        channelCount: Int = 2,
        bitrateBps: Int = 128_000,
    ): TgkResult<Unit> {
        stopAndRelease()
        return try {
            val mediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            val format = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                sampleRateHz,
                channelCount,
            ).apply {
                setInteger(
                    MediaFormat.KEY_AAC_PROFILE,
                    MediaCodecInfo.CodecProfileLevel.AACObjectLC,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitrateBps)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
            }
            mediaCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            mediaCodec.start()
            codec = mediaCodec
            activeCodecName = mediaCodec.name
            running.set(true)
            TgkResult.Success(Unit)
        } catch (_: Exception) {
            stopAndRelease()
            TgkResult.Failure(
                TgkError.Hardware(
                    code = "AUDIO_ENCODER_INIT_FAILED",
                    userMessage = "Unable to configure AAC MediaCodec audio encoder.",
                ),
            )
        }
    }

    fun encodePcmFrame(
        pcmBytes: ByteArray,
        presentationTimeUs: Long,
        onPacket: (EncodedAudioPacket) -> Unit,
    ) {
        if (!running.get()) return
        val mediaCodec = codec ?: return
        runCatching {
            val inputIndex = mediaCodec.dequeueInputBuffer(TIMEOUT_US)
            if (inputIndex >= 0) {
                val inputBuffer = mediaCodec.getInputBuffer(inputIndex)
                if (inputBuffer != null) {
                    inputBuffer.clear()
                    val length = minOf(pcmBytes.size, inputBuffer.remaining())
                    inputBuffer.put(pcmBytes, 0, length)
                    mediaCodec.queueInputBuffer(inputIndex, 0, length, presentationTimeUs, 0)
                }
            }

            val info = MediaCodec.BufferInfo()
            var outputIndex = mediaCodec.dequeueOutputBuffer(info, 0L)
            while (outputIndex >= 0) {
                val outputBuffer = mediaCodec.getOutputBuffer(outputIndex)
                if (outputBuffer != null && info.size > 0) {
                    outputBuffer.position(info.offset)
                    outputBuffer.limit(info.offset + info.size)
                    val encoded = ByteArray(info.size)
                    outputBuffer.get(encoded)
                    onPacket(
                        EncodedAudioPacket(
                            data = encoded,
                            presentationTimeUs = info.presentationTimeUs,
                            isCodecConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0,
                        ),
                    )
                }
                mediaCodec.releaseOutputBuffer(outputIndex, false)
                outputIndex = mediaCodec.dequeueOutputBuffer(info, 0L)
            }
        }
    }

    fun stopAndRelease() {
        running.set(false)
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        codec = null
        activeCodecName = null
    }

    private companion object {
        const val TIMEOUT_US = 10_000L
    }
}
